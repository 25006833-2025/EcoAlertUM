# Sections 3 and 4 (draft): design and implementation

*Draft by Dhanya Don for the group report. Covers the overall architecture, the data layer, ingestion, freshness and offline design. Screenshots are marked where they go.*

---

## 3. Design

### 3.1 Overall architecture

EcoAlert UM has three parts: an Android app, a Firebase backend, and the official data sources it reads from.

- **Android app** (Kotlin, Jetpack Compose, Material 3). It shows the hazard dashboard, alerts, the report map, the AI assistant, lessons and quizzes, and emergency contacts. It reads data from Cloud Firestore and keeps a copy on the phone. It holds **no API keys or secrets**.
- **Cloud Firestore** is the shared database. The backend writes official readings and alerts. The app reads them, and students write their own reports and quiz results. Security rules only let verified `@siswa.um.edu.my` accounts read.
- **Cloud Functions** (TypeScript) do the work that must not run on phones:
  - `ingestOfficialData` runs every 5 minutes. It fetches the official sources, saves the readings and runs the alert rules.
  - `expireAlerts` runs every 15 minutes. It marks alerts as expired once their end time has passed.
  - `askAssistant` is called by the app. It explains an alert using Gemini.
  - `onReportCreated` suggests a category for a new student report.
- **External sources:**
  - **MET Malaysia**: weather warnings, via the data.gov.my open API.
  - **Public InfoBanjir** (JPS): river levels and rainfall, from its public web pages.
  - **DOE**: the Air Pollutant Index, from its map service.
- **Firebase Cloud Messaging (FCM)** sends push notifications for new or escalated alerts.
- **Gemini** (`gemini-3.5-flash-lite`) is only ever called from the `askAssistant` function. The key stays in Google Secret Manager.

```mermaid
flowchart LR
    subgraph Sources["Official sources"]
        MET["MET Malaysia<br/>(data.gov.my API)"]
        JPS["Public InfoBanjir<br/>(web pages)"]
        DOE["DOE APIMS<br/>(map service)"]
    end

    subgraph Firebase["Firebase (Blaze plan)"]
        ING["ingestOfficialData<br/>every 5 min"]
        EXP["expireAlerts<br/>every 15 min"]
        ASK["askAssistant<br/>(callable)"]
        FS[("Cloud Firestore<br/>hazardReadings · sourceStatus<br/>alerts · reports · users")]
        FCM["Cloud Messaging"]
        AUTH["Firebase Auth<br/>(UM email only)"]
    end

    GEM["Gemini API"]

    subgraph Phone["Android app"]
        UI["Compose screens"]
        REPO["Repositories<br/>(DataState)"]
        CACHE[("Firestore<br/>offline cache")]
    end

    MET --> ING
    JPS --> ING
    DOE --> ING
    ING -->|"readings, source status, alerts"| FS
    ING -->|"new or escalated alerts"| FCM
    EXP -->|"status = expired"| FS
    ASK -->|"reads alert + readings"| FS
    ASK <-->|"prompt / answer"| GEM

    FS <-->|"live listeners"| CACHE
    CACHE --> REPO --> UI
    UI -->|"Explain with AI"| ASK
    FCM -->|"push"| UI
    UI <-->|"sign in"| AUTH
```

[Screenshot: Firebase console showing the four deployed functions]

**Why this split.** Students only read from Firestore. The heavy work happens once in a scheduled function, not once per phone: fetching three government sites, normalising their data and running the alert rules. This keeps the load on the government sites small (about 580 requests a day in total) and lets Firestore scale reads for many students. It also means a phone never needs a secret.

### 3.2 Data model

All official data uses one shared severity scale, `Level`: `normal`, `alert` (shown as "Advisory"), `warning` and `danger`. The backend maps each source's own scale onto it, so the app only reads `level` and never needs to know a source's rules. For example, DOE's API 101–200 becomes `alert`, and an InfoBanjir river above its Amaran threshold becomes `warning`.

The main collections are:

| Collection | Written by | What one document holds |
|---|---|---|
| `hazardReadings` | Backend | The **latest** reading for one station and hazard type. The ID is `{source}_{stationId}_{type}`, so each fetch overwrites the same document and the collection stays small. Fields include `value`, `level`, `summary` (English and Malay), `observedAt` (when the source measured it) and `fetchedAt` (when we last confirmed it). |
| `sourceStatus` | Backend | One document per source: `ok`, `lastSuccessAt`, `lastAttemptAt`, `error` and `stationsMissing`. It records whether the last fetch worked. |
| `alerts` | Backend | One alert raised by a rule: `level`, `title` and `message` (English and Malay), `ruleId`, `area`, `status` (`active`, `expired` or `cancelled`), `issuedAt` and `expiresAt`. |
| `reports`, `users`, `quizAttempts` | Students (checked by rules) | Student reports, profiles and quiz results. |

Emergency contacts are **bundled in the app** as a JSON file, not stored in Firestore. The numbers must open with no signal and before login (NFR1).

### 3.3 Ingestion pipeline

`ingestOfficialData` wakes every 5 minutes. Each source has its own adapter and its own interval, matched to how often the source really updates: MET warnings every 5 minutes, InfoBanjir and DOE every 15. On each run, every source that is due runs **in parallel and in isolation**:

1. **Fetch** the source with a timeout.
2. **Parse and check** each station. Missing values, the `-9999` "no data" marker and readings older than the source's limit are rejected. The DOE adapter, for example, tries a list of nearby stations in order and uses the first usable one.
3. **Normalise** the result to a `HazardReading` with the shared `Level`.
4. **Write only what changed.** A new or changed reading is written in full, with the old value kept as `previousValue` so the app can show a trend. An unchanged reading gets a partial update of `fetchedAt` only.
5. **Record the source's health** in `sourceStatus`.
6. **Run the alert rules** on the saved readings. A new or more severe alert is written to `alerts` and pushed through FCM to a topic for its hazard type and level. Rules never create two active alerts with the same `ruleId` and `area`.

If a source fails, only that source is marked `ok: false`, and its last readings stay in Firestore. The other sources are not affected.

### 3.4 Freshness policy

A reading can be old for two reasons: the phone is offline, or the source (or our ingestion) has stopped updating. The app needs to catch both, so it decides freshness itself instead of trusting the backend.

- **Last updated** for a reading is the later of its `fetchedAt` and its source's `lastSuccessAt`. Because the ingest writer refreshes `fetchedAt` on every successful fetch, this means "the last time we confirmed this value from the source".
- **Limits:** a reading is outdated when its last-updated time is more than 15 minutes old for MET, or 45 minutes old for InfoBanjir and DOE. That is three missed fetches for each source.
- **Alerts** have no age limit, because the backend expires them. But a phone that is offline never receives the backend's change. So the app also treats an `active` alert whose `expiresAt` has passed as expired.

### 3.5 Offline design

The app has two cache layers, one for each kind of failure:

1. **The server keeps the last good data.** When a source is down, its last readings stay in Firestore, and the app shows them as outdated.
2. **The phone keeps the last data it read.** Firestore's offline cache is turned on, so Home, Alerts and alert detail open even in airplane mode.

Every repository returns one shared result type, `DataState`:
- **`Loading`**: nothing to show yet.
- **`Success`**: data to show. It can still be marked `isOutdated`, with `lastUpdated` and a reason.
- **`Error`**: nothing to show at all. Its reason is one of three:
  - the read failed and nothing is saved
  - the phone is offline and nothing is saved yet
  - nobody is signed in.

The rule is simple: **if there is any data, show it**, and label it as outdated when needed. Only show an error when there is truly nothing to show.

Every screen that shows hazard data uses the same label, **"Outdated · last updated 10:42"**, with the date added when it isn't today. The label is neutral grey, because colour is reserved for the level, so "Outdated" is never mistaken for a severity. On Home, the banner also says why: **"You're offline"**, or **"Public InfoBanjir not responding since 10:42"**.

[Screenshot: Home online, with the "Updated 10:42" chip]
[Screenshot: Home in airplane mode, with the "Showing last saved data / You're offline" banner and OUTDATED badges]
[Screenshot: Home with InfoBanjir stale, showing "Public InfoBanjir not responding since …"]
[Screenshot: Alerts tab offline, with the outdated label above the list]
[Screenshot: "Sign in to see live data" prompt]

---

## 4. Implementation

### 4.1 DataState: one result type for every screen

```kotlin
sealed interface DataState<out T> {
    data object Loading : DataState<Nothing>

    data class Success<out T>(
        val data: T,
        val isOutdated: Boolean,
        val lastUpdated: Long?,
        val outdatedReason: OutdatedReason? = null,
    ) : DataState<T>

    data class Error<out T>(
        val message: String,
        val cachedData: T? = null,
        val lastUpdated: Long? = null,
        val reason: ErrorReason = ErrorReason.READ_FAILED,
    ) : DataState<T>
}

sealed interface OutdatedReason {
    data object Offline : OutdatedReason
    data class SourcesDown(val sources: List<SourceDown>) : OutdatedReason
    data class SourceDown(val source: Source, val since: Long?)
}
```

Saved data is a `Success` with `isOutdated = true`, not an error, so screens always show it. `Error` is kept for "nothing to show". Its `ErrorReason` tells the screen whether to offer Retry, say "No saved data yet", or show the sign-in prompt. `OutdatedReason` drives the Home banner's "You're offline" or "<Source> not responding" line.

### 4.2 Freshness rules

```kotlin
val DEFAULT_MAX_AGE_MILLIS: Map<Source, Long> = mapOf(
    Source.MET to 15 * MINUTE_MILLIS,
    Source.INFOBANJIR to 45 * MINUTE_MILLIS,
    Source.DOE to 45 * MINUTE_MILLIS,
)

fun lastUpdatedOf(reading: HazardReading, status: SourceStatus?): Long? =
    listOfNotNull(reading.fetchedAt.takeIf { it > 0 }, status?.lastSuccessAt).maxOrNull()
```

Each source may miss three fetches before its data counts as outdated. The last-updated time takes the later of the reading's own `fetchedAt` and the source's last success. The repository re-checks every minute, so data turns outdated on time even when nothing in Firestore changes.

### 4.3 Ingest writer: write only what changed, but refresh `fetchedAt`

```typescript
for (const reading of readings) {
  const old = existing.get(reading.id);
  if (old && sameContent(old, reading.data)) {
    touches.push({ id: reading.id, data: { fetchedAt: reading.data.fetchedAt } });
  } else {
    sets.push({ id: reading.id, data: { ...reading.data, previousValue: previousValueFor(old, reading.data) } });
  }
}
const deletes = deleteMissing ? [...existing.keys()].filter((id) => !ids.has(id)) : [];
if (sets.length + deletes.length + touches.length > 0) await store.commitReadings(sets, deletes, touches);
```

A changed reading is written in full and keeps the previous value for the trend arrow. An unchanged reading only gets its `fetchedAt` refreshed, which is a small partial update. That keeps writes low, and it lets the app tell "the value didn't change" apart from "we couldn't fetch it". Stations the adapter rejected are not in `readings`, so they aren't touched and go stale on their own.

### 4.4 A source adapter: DOE air quality

```typescript
export function airQualityReading(attrs: DoeAttributes, distanceKm: number, now: Date): Parsed<StoredDoc> {
  const api = attrs.API;
  if (api == null || isSentinel(api) || api <= 0) return { ok: false, reason: `no reading (API ${api})` };
  if (typeof attrs.DATETIME !== "number") return { ok: false, reason: "no DATETIME" };
  const observedAt = doeTime(attrs.DATETIME);
  if (isStale(observedAt, now, DOE_MAX_AGE_MS)) return { ok: false, reason: `stale (${observedAt.toISOString()})` };
  // ... builds the HazardReading with level: airQualityLevel(value)
}

export function chooseStation(rows: DoeAttributes[], now: Date) {
  for (const station of DOE_STATIONS) {          // nearest first: CA19B Petaling Jaya, then CA15W Batu Muda
    const attrs = rows.find((r) => r.STATION_ID === station.id);
    const parsed = attrs ? airQualityReading(attrs, station.distanceKm, now) : { ok: false, reason: "not in response" };
    if (parsed.ok) return { reading: parsed.reading, missing };
    missing.push(station.id);
  }
  return { reading: null, missing };
}
```

The adapter rejects empty, `-9999` and stale values, and never writes a guessed number. It then tries the nearest station first and falls back to the next one. Stations it skipped are recorded in `sourceStatus.stationsMissing`, so a partial outage is visible.

### 4.5 Firestore repository: from the offline cache to `DataState`

```kotlin
internal fun <T> Query.listen(map: (DocumentSnapshot) -> T?): Flow<Listened<T>> = callbackFlow {
    val registration = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
        when {
            error != null -> trySend(Listened(last, error.toListenError(), lastFromCache))
            snapshot != null -> {
                val items = snapshot.documents.mapNotNull(map)
                last = items
                lastFromCache = snapshot.metadata.isFromCache
                trySend(Listened(items, null, lastFromCache))
            }
        }
    }
    awaitClose { registration.remove() }
}
```

```kotlin
// HazardState.of: any readings -> Success; why it is outdated, if it is
val reason = when {
    fromCache || errorMessage != null -> OutdatedReason.Offline
    pastLimit.isNotEmpty() -> OutdatedReason.SourcesDown(/* each source past its limit, with its time */)
    else -> null
}
return DataState.Success(matching, isOutdated = reason != null, lastUpdated, reason)
```

The listener reports whether each snapshot came from the phone's cache (`isFromCache`). With `MetadataChanges.INCLUDE`, the app also learns when the same documents switch between cache and server, for example when the connection comes back. `HazardState.of` turns this into one `DataState`:
- data from the cache, or after a failed refresh, is **offline**
- data past its source's limit while online is **source down**
- an empty cache is "no data offline", not "no readings".

The alert repository applies the same rules. It also expires `active` alerts whose `expiresAt` has passed, so an offline phone doesn't keep showing a finished alert.

### 4.6 The outdated label and the banner reason

```kotlin
/** "Outdated · last updated 10:42" (or just "Outdated" when the time is unknown). */
@Composable
fun outdatedText(lastUpdated: Long?): String {
    val format = rememberLastUpdatedFormatter()   // "10:42" today, "23 Oct, 10:42" otherwise
    return lastUpdated?.let { stringResource(R.string.freshness_outdated_at, format(it)) }
        ?: stringResource(R.string.freshness_outdated)
}

@Composable
private fun reasonLines(reason: OutdatedReason?, formatTime: (Long) -> String): List<String> = when (reason) {
    null -> emptyList()
    OutdatedReason.Offline -> listOf(stringResource(R.string.home_banner_offline))
    is OutdatedReason.SourcesDown -> reason.sources.map { down ->
        val name = stringResource(down.source.nameRes)
        down.since?.let { stringResource(R.string.home_banner_source_down_since, name, formatTime(it)) }
            ?: stringResource(R.string.home_banner_source_down, name)
    }
}
```

Home, Alerts, Alert history and alert detail all use the same label, from one shared file, so the wording and style can't drift between screens. All text comes from string resources, with English and Malay versions. The time format follows the phone's 12- or 24-hour setting, and adds the date for anything not from today.

[Screenshot: alert detail offline, with "Outdated · last updated …" above the header card]
[Screenshot: login screen with the "Emergency contacts" link, and the contacts list opened while signed out]

---

*Testing evidence for these designs is in `docs/testing/nfr1-offline.md` (NFR1 failure test) and `docs/testing/nfr2-load-test.md` (NFR2 load test).*
