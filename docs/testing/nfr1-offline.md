# NFR1 failure test: offline cache, outdated data and fallbacks

**NFR1 (Reliability):** When the network or an official data source is unavailable, the app shall keep showing the last saved hazard data and alerts, clearly labelled as outdated with the time they were last updated, and shall never crash or show a raw error. Emergency contacts shall open with no signal and without login. (See [architecture.md](../architecture.md), section 8.)

This file has two parts:

- **Automated checks**, which run with the unit tests on every build.
- **A manual checklist** for the Week 9 failure test (Dhanya and Jee Heng). Run it on the Android emulator against the local Firebase emulators. Copy this file for each run, then fill in the **Actual**, **Pass/Fail** and **Screenshot** columns. Save screenshots in `docs/testing/screenshots/nfr1/` and name them by step, for example `1.2.png`.

| Run details | |
|---|---|
| Testers | |
| Date | |
| Commit (`git log -1 --oneline`) | |
| Android emulator (device, API level) | |

**What NFR1 looks like in the app.**
- When data can't be refreshed, every screen keeps the last saved data and shows the same label: **"Outdated · last updated 10:42"**. The date is added if the time isn't today ("23 Oct, 10:42").
- On Home, each card and the RIGHT NOW card get a short **OUTDATED** badge.
- The banner says why:
  - **"You're offline"** when the phone can't reach the server.
  - **"<Source> not responding since <time>"** when the phone is online but a source has stopped updating.
- Level words always keep their colour. The outdated label is always neutral grey.
- The app never crashes and never shows a raw Firebase error.

## Automated checks

Run them from the project root:

```powershell
.\gradlew.bat testDebugUnitTest      # app
npm --prefix functions test          # backend, including the AI fallback
```

| Case | What is checked automatically | Tests |
|---|---|---|
| 1. Airplane mode with cache | Cached data stays on Home, every card and the RIGHT NOW card are marked outdated, the banner says "You're offline" and the time is the last confirmed time. Going back online clears it. A saved alert moves to past when its `expiresAt` passes, even offline. | `home/Nfr1ScenariosTest` (`case1_…`), `FirestoreRepositoriesTest`, `AlertStateTest`, `HomeUiStateMapperTest` |
| 2. Fresh install, offline | No saved data gives Home's error screen, and Alerts gets `NO_DATA_OFFLINE` ("No saved data yet …"), never a false "No alerts yet". | `Nfr1ScenariosTest` (`case2_…`), `FirestoreRepositoriesTest`, `HazardStateTest`, `AlertStateTest` |
| 3. Ingestion stopped | Online with no new data: MET goes outdated after 15 min, InfoBanjir and DOE after 45. The banner names each source with its time. New data clears it. Active alerts past `expiresAt` leave the RIGHT NOW card even if `expireAlerts` stopped. | `Nfr1ScenariosTest` (`case3_…`), `HazardStateTest`, `FreshnessTest` |
| 4. AI unavailable | `askAssistant` returns the predefined fallback (`status: "fallback"`) in English and Malay when Gemini fails or there is no hazard data. | `functions/src/shared/fallback.test.ts` |
| 5. Signed out | Every read gives `NOT_SIGNED_IN`, and Home shows the sign-in prompt, not data. | `Nfr1ScenariosTest` (`case5_…`), `FirestoreRepositoriesTest`, `HomeUiStateMapperTest` |
| 6. Emergency contacts | The contacts are bundled in the app, not read from Firestore. The login screen's "Emergency contacts" link opens them with nobody signed in, and Back returns to login. | `EmergencyContactParserTest` (the bundled list loads). Instrumented: `androidTest/…/auth/SignedOutEmergencyContactsTest` (needs a device or emulator: `.\gradlew.bat connectedDebugAndroidTest`). |

`Nfr1ScenariosTest` plays each failure through the real Firestore repositories and `HomeViewModel`, with fake Firestore events and a virtual clock. It covers what the app does with the data, but not what is drawn on screen. That's what the manual checklist is for.

## Setup (once per run)

1. **Start the Firebase emulators** from the project root and leave them running:
   ```powershell
   firebase.cmd emulators:start
   ```
   The Emulator UI is at http://127.0.0.1:4000. Emulator data is lost when you stop them, so do every case in one session or repeat this setup.
   The emulators do **not** run scheduled functions. So `ingestOfficialData` and `expireAlerts` never run on their own here, which is exactly the "ingestion stopped" situation in Case 3.
2. **Create a test student:** Emulator UI → Authentication → Add user, for example `tester@siswa.um.edu.my` with password `test1234`. Then edit the user and turn on **Email verified**. Firestore only serves verified UM accounts.
3. **Load real readings** (this needs internet on the computer). In a second terminal from the project root:
   ```powershell
   $env:FIRESTORE_EMULATOR_HOST = "127.0.0.1:8080"; $env:GCLOUD_PROJECT = "ecoalertum"; npm --prefix functions run ingest:emulator
   ```
   Check in the Emulator UI that `hazardReadings` and `sourceStatus` now have documents.
4. **Add one alert:** Emulator UI → Firestore → `alerts` → Add document with ID `alert_001`:

   | Field | Type | Value |
   |---|---|---|
   | `hazardType` | string | `flood_level` |
   | `level` | string | `warning` |
   | `title` | map | `en`: `River level high near UM`, `ms`: (empty) |
   | `message` | map | `en`: `Avoid low-lying paths and underpasses.`, `ms`: (empty) |
   | `area` | string | `whole_campus` |
   | `ruleId` | string | `flood_level` |
   | `readingIds` | array | (empty) |
   | `status` | string | `active` |
   | `issuedAt` | timestamp | now |
   | `expiresAt` | timestamp | 3 hours from now |

5. **Install the debug app** with the Android emulator running:
   ```powershell
   .\gradlew.bat installDebug
   ```
   Check that `local.properties` does **not** contain `USE_LIVE_DATA=false` or `USE_MOCK_AI=true`.
6. Open the app and sign in as the test student.

**Airplane mode on the Android emulator:** swipe down twice and tap **Airplane mode**, or from a terminal:
```powershell
adb shell cmd connectivity airplane-mode enable    # off: ... disable
```
Airplane mode also cuts the app off from the Firebase emulators.

## Case 1: Airplane mode with cached data

| # | Step | Expected | Actual | Pass/Fail | Screenshot |
|---|---|---|---|---|---|
| 1.1 | Online: open Home, the Alerts tab and the `alert_001` detail. Note the time. | All three load with no outdated labels. The top-bar chip shows "Updated <time>". The RIGHT NOW card shows "River level high near UM". | | | |
| 1.2 | Turn on airplane mode. Wait up to 30 s on Home. | The banner reads "Showing last saved data", then **"You're offline"**, then "Outdated · last updated <time from 1.1>". Each card and the RIGHT NOW card has an OUTDATED badge. Each card shows "<source> · last updated <time>". The top-bar chip shows "Outdated". The level words keep their colours. | | | |
| 1.3 | Open the Alerts tab. | The alerts still show, with "Outdated · last updated <time>" above the list. | | | |
| 1.4 | Open `alert_001`. | The detail shows, with the same outdated label above the header card. | | | |
| 1.5 | Side menu → Alert history. | The same list and label as the Alerts tab. | | | |
| 1.6 | Swipe the app away (close it), then reopen it, still in airplane mode. | It opens signed in and shows the same saved data and labels, from the phone's cache. No crash, and no spinner that never ends. | | | |
| 1.7 | **Alert expires while offline.** Before step 1.2, set `alert_001` `expiresAt` to 3 minutes from now. Go into airplane mode and leave Home open until that time passes. | Within about a minute of `expiresAt`, the RIGHT NOW card no longer shows the alert ("No active alerts or weather warnings", still with its OUTDATED badge). On the Alerts tab, `alert_001` has moved from "Right now" to "Past alerts". | | | |
| 1.8 | Turn airplane mode off. Wait up to 30 s without restarting. | The labels, banner and badges go away. The chip goes back to "Updated <time>". | | | |

Note: on a normal online launch, "Outdated" may show for a second while the cache loads before the server answers. That's expected. It's only a failure if the label stays while online.

## Case 2: Airplane mode on a fresh install (no saved data)

| # | Step | Expected | Actual | Pass/Fail | Screenshot |
|---|---|---|---|---|---|
| 2.1 | Close the app. Delete only its saved Firestore data (you stay signed in):<br>`adb shell am force-stop com.ecoalertum.android`<br>`adb shell run-as com.ecoalertum.android sh -c "rm -f databases/firestore.*"` | The commands succeed. | | | |
| 2.2 | Turn on airplane mode, then open the app. | It opens signed in. Home shows "Can't load hazard data / Check your connection and try again." with Retry, possibly after up to about 10 s of loading. No crash and no raw error. | | | |
| 2.3 | Open the Alerts tab. | "No saved data yet. Connect to the internet to load it." It must **not** say "No alerts yet". | | | |
| 2.4 | Turn airplane mode off. Tap Retry on Home, then open Alerts. | Home loads fresh data, and Alerts loads without a restart. | | | |
| 2.5 | Fully fresh install: `adb uninstall com.ecoalertum.android`, turn on airplane mode, run `.\gradlew.bat installDebug`, open the app and try to sign in. | The login screen shows a network error message. No crash. (Signing in needs a connection.) | | | |

## Case 3: Ingestion stopped (data feed down, readings go stale)

The app stays online. The data itself gets too old: past 15 min for MET, or 45 min for InfoBanjir and DOE. On the emulators, ingestion only runs when you run the command from setup step 3.

| # | Step | Expected | Actual | Pass/Fail | Screenshot |
|---|---|---|---|---|---|
| 3.1 | Online, with Home open and fresh. In the Emulator UI, edit the InfoBanjir flood reading (`hazardReadings/infobanjir_0232121WL_flood_level`): set `fetchedAt` to 2 hours ago. Edit `sourceStatus/infobanjir`: set `ok` to `false` and `lastSuccessAt` to 2 hours ago. | Within about 1 minute, only the Flood level card gets the OUTDATED badge and "Public InfoBanjir · last updated <2 h ago>". The banner shows **"Public InfoBanjir not responding since <2 h ago>"** and "Outdated · last updated <2 h ago>". Weather and Air quality stay fresh. | | | |
| 3.2 | Alternative with no edits: run the setup ingestion once, don't run it again, and wait 46 minutes. | After 15 min: "MET Malaysia not responding since <time>", with only the Weather card outdated. After 45 min: one banner line each for MET Malaysia, DOE APIMS and Public InfoBanjir, and all three cards outdated. | | | |
| 3.3 | **Alerts expire with the expire job stopped.** Set `alert_001` `expiresAt` to 2 minutes from now and leave `status` as `active`. Stay online and wait. | Within about a minute of `expiresAt`, the alert leaves the RIGHT NOW card and moves to "Past alerts". In the Emulator UI its `status` is still `active`, because `expireAlerts` doesn't run on the emulators. That shows the app doesn't depend on the job. | | | |
| 3.4 | Run the ingestion command from setup step 3 again. | Within about 1 minute, the badges, the reason lines and the banner disappear. | | | |

## Case 4: AI unavailable (askAssistant fails → fallback text)

| # | Step | Expected | Actual | Pass/Fail | Screenshot |
|---|---|---|---|---|---|
| 4.1 | **Gemini fails.** Stop the emulators. If `functions/.secret.local` exists, keep a copy of it and set `GEMINI_API_KEY=invalid-key-for-test`. If the file doesn't exist, leave it: the emulator then can't get the key at all, which also makes Gemini fail. Start the emulators and repeat setup steps 2–4. | The emulators start. | | | |
| 4.2 | Open `alert_001` and tap **Explain with AI**. | An explanation appears with the notice "AI is temporarily unavailable. Showing predefined safety guidance." and safety steps. No crash or endless spinner. This can take about 20 s on the emulator (seen in the NFR2 run). | | | |
| 4.3 | **Function down.** Stop the emulators and start only Auth and Firestore: `firebase.cmd emulators:start --only auth,firestore`. Repeat setup steps 2–4, then tap **Explain with AI** again. | "Unable to retrieve the hazard explanation. Please try again later." with Try again. Home and Alerts still work. | | | |
| 4.4 | Put the real key back in `functions/.secret.local` (or delete the test file) and restart the emulators normally. | — | | | |

## Case 5: Signed out

| # | Step | Expected | Actual | Pass/Fail | Screenshot |
|---|---|---|---|---|---|
| 5.1 | Side menu → **Log out**. | The login screen opens. Back does not return to Home or show any hazard data. | | | |
| 5.2 | While signed out, open an alert link:<br>`adb shell am start -W -a android.intent.action.VIEW -d "ecoalertum://alert/alert_001" com.ecoalertum.android` | "Sign in to see live data" with a **Sign in** button. No raw "PERMISSION_DENIED" text and no crash. | | | |
| 5.3 | Tap **Sign in**. | The login screen opens. | | | |
| 5.4 | Sign in as the test student. | Home opens with live data. | | | |

## Case 6: Emergency contacts with no signal

| # | Step | Expected | Actual | Pass/Fail | Screenshot |
|---|---|---|---|---|---|
| 6.1 | Signed in, airplane mode on: side menu → **Emergency contacts**. | The list opens with every number. Tapping a number opens the phone dialer with it filled in. | | | |
| 6.2 | Signed out, airplane mode on: on the login screen, tap **Emergency contacts** (below "New here? Create an account"). | The same list opens with every number, titled "Emergency contacts" with a back arrow. Tapping a number opens the dialer. Back returns to the login screen. No sign-in is asked for. | | | |

## Result

| Case | Pass/Fail | Notes or bug links |
|---|---|---|
| 1. Airplane mode with cached data | | |
| 2. Airplane mode, fresh install | | |
| 3. Ingestion stopped | | |
| 4. AI unavailable | | |
| 5. Signed out | | |
| 6. Emergency contacts, no signal | | |
