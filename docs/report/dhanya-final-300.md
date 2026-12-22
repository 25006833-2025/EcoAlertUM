# Data freshness, offline reliability and performance

*Dhanya Don. Short version for the final group report; full draft in `dhanya-sections-3-4.md`.*

**Ingestion.** Every 5 minutes, a scheduled Cloud Function fetches MET Malaysia, Public InfoBanjir and DOE. It rejects missing or stale values and saves only readings that changed. Unchanged readings just get a new "last confirmed" time (`fetchedAt`).

**Freshness policy.** The app decides for itself whether data is current. A reading is outdated once it hasn't been confirmed for 15 minutes (MET) or 45 minutes (InfoBanjir and DOE). That is three missed fetches for each source.

**Offline design (NFR1).** Two cache layers cover two kinds of failure. When a source is down, its last readings stay in Firestore. When the phone is offline, Firestore's on-device cache still opens Home, Alerts and alert details. Every repository returns the same result type, so saved data is always shown instead of an error:

```kotlin
data class Success<out T>(
    val data: T,
    val isOutdated: Boolean,
    val lastUpdated: Long?,
    val outdatedReason: OutdatedReason? = null, // Offline, or SourcesDown(source, since)
) : DataState<T>
```

Saved data has the same neutral label on every screen: "Outdated · last updated 10:42". The Home banner also says why: "You're offline" or "Public InfoBanjir not responding since 10:42". An active alert whose end time has passed is shown as expired even when the phone is offline and the backend's update can't arrive. Emergency contacts are bundled in the app and can be opened from the login screen, so they work with no signal and without signing in. Nine automated scenario tests and a manual checklist cover these cases.

[Screenshot: Home in airplane mode, with the "You're offline" banner and OUTDATED badges]

[Screenshot: login screen with the Emergency contacts link]

**Performance (NFR2).** A load-test tool simulates students opening the app. On the Firebase emulator with 50 concurrent users, Home and alerts loaded with a p95 of 53 ms, well under the 3-second target. With 100 users, all 17,589 reads succeeded. [Production: 50 users, p95 ___ ms; 100 users, ___% of reads succeeded.]
