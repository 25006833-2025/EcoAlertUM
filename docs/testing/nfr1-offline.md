# NFR1 failure test: offline cache and outdated data

A manual checklist for the Week 9 NFR1 failure test. Run it on the Android emulator against the local Firebase emulators. Copy this file for each run, then fill in the **Actual** and **Pass/Fail** columns.

| Run details | |
|---|---|
| Tester | |
| Date | |
| Commit (`git log -1 --oneline`) | |
| Android emulator (device, API level) | |

**What NFR1 expects:** when data can't be refreshed, the app keeps showing the last saved data and marks it with the same label on every screen: **"Outdated · last updated 10:42"**. The date is added if the time isn't today. Cards on Home use a short **OUTDATED** badge. The level word always keeps its colour, and the outdated label is always neutral grey. The app never crashes and never shows a raw Firebase error.

## Setup (once per run)

1. **Start the Firebase emulators** from the project root and leave them running:
   ```powershell
   firebase.cmd emulators:start
   ```
   The Emulator UI is at http://127.0.0.1:4000. Emulator data is lost when you stop them, so do every case in one session or repeat this setup.
2. **Create a test student:** Emulator UI → Authentication → Add user, e.g. `tester@siswa.um.edu.my` with password `test1234`. Then edit the user and turn on **Email verified**. Firestore only serves verified UM accounts.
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

| # | Step | Expected | Actual | Pass/Fail |
|---|---|---|---|---|
| 1.1 | Online: open Home, the Alerts tab and the `alert_001` detail. Note the time. | All three load. No outdated labels. The top-bar chip shows "Updated <time>". | | |
| 1.2 | Turn on airplane mode. Wait up to 30 s on Home. | The banner reads "Showing last saved data" with "Outdated · last updated <time from 1.1>". Each card has an OUTDATED badge and "<source> · last updated <time>" (the date is added if it isn't today). The top-bar chip shows "Outdated". The level words keep their colours. | | |
| 1.3 | Open the Alerts tab. | The alerts still show. "Outdated · last updated <time>" appears above the list. | | |
| 1.4 | Open `alert_001`. | The detail shows with the same outdated label above the header card. | | |
| 1.5 | Swipe the app away (close it), then reopen it, still in airplane mode. | It opens signed in and shows the same saved data and labels (from the phone's cache). No crash or spinner that never ends. | | |
| 1.6 | Turn airplane mode off. Wait up to 30 s without restarting. | The labels, banner and badges go away. The chip goes back to "Updated <time>". | | |

Note: on a normal online launch, "Outdated" may show for a second while the cache loads before the server answers. That's expected. It's only a failure if the label stays while online.

## Case 2: Airplane mode on a fresh install (no saved data)

| # | Step | Expected | Actual | Pass/Fail |
|---|---|---|---|---|
| 2.1 | Close the app. Delete only its saved Firestore data (you stay signed in):<br>`adb shell am force-stop com.ecoalertum.android`<br>`adb shell run-as com.ecoalertum.android sh -c "rm -f databases/firestore.*"` | The commands succeed. | | |
| 2.2 | Turn on airplane mode, then open the app. | It opens signed in. Home shows "Can't load hazard data / Check your connection and try again" with Retry, possibly after up to about 10 s of loading. No crash and no raw error. | | |
| 2.3 | Open the Alerts tab. | "No saved data yet. Connect to the internet to load it." It must **not** say "No alerts yet". | | |
| 2.4 | Turn airplane mode off. Tap Retry on Home, then open Alerts. | Home loads fresh data. Alerts load without a restart. | | |
| 2.5 | Fully fresh install: `adb uninstall com.ecoalertum.android`, turn on airplane mode, run `.\gradlew.bat installDebug`, open the app and try to sign in. | The login screen shows a network error message. No crash. (Signing in needs a connection.) | | |

## Case 3: Ingestion stopped (data feed down, readings go stale)

The app stays online here. The data itself gets too old: past 15 min for MET, or 45 min for InfoBanjir and DOE.

| # | Step | Expected | Actual | Pass/Fail |
|---|---|---|---|---|
| 3.1 | Online, with Home open and fresh. In the Emulator UI, edit the InfoBanjir flood reading (`hazardReadings/infobanjir_0232121WL_flood_level`): set `fetchedAt` to 2 hours ago. Edit `sourceStatus/infobanjir`: set `ok` to `false` and `lastSuccessAt` to 2 hours ago. | Within about 1 minute, only the Flood level card gets the OUTDATED badge and "Public InfoBanjir · last updated <2 h ago>". The banner shows "Outdated · last updated <2 h ago>". Weather and Air quality stay fresh. | | |
| 3.2 | Alternative with no edits: run the setup ingestion once, don't run it again, and wait 46 minutes. | Same result as 3.1 for all three cards. MET goes stale first, after 15 min. | | |
| 3.3 | Run the ingestion command from setup step 3 again. | Within about 1 minute the badges and banner disappear. | | |

## Case 4: AI unavailable (askAssistant fails → fallback text)

| # | Step | Expected | Actual | Pass/Fail |
|---|---|---|---|---|
| 4.1 | Stop the emulators. Put an invalid key in `functions/.secret.local` (`GEMINI_API_KEY=invalid-key-for-test`), keeping a copy of the real one. Start the emulators and repeat setup steps 2–4. | The emulators start. | | |
| 4.2 | Open `alert_001` and tap **Explain with AI**. | An explanation appears with the notice "AI is temporarily unavailable. Showing predefined safety guidance." and safety steps. No crash or endless spinner. | | |
| 4.3 | Stop the emulators and start only Auth and Firestore: `firebase.cmd emulators:start --only auth,firestore`. Repeat setup steps 2–4, then tap **Explain with AI** again. | "Unable to retrieve the hazard explanation. Please try again later." Home and Alerts still work. | | |
| 4.4 | Put the real key back in `functions/.secret.local` and restart the emulators normally. | — | | |

## Case 5: Signed out

| # | Step | Expected | Actual | Pass/Fail |
|---|---|---|---|---|
| 5.1 | Side menu → **Log out**. | The login screen opens. Back does not return to Home or show any hazard data. | | |
| 5.2 | While signed out, open an alert link:<br>`adb shell am start -W -a android.intent.action.VIEW -d "ecoalertum://alert/alert_001" com.ecoalertum.android` | "Sign in to see live data" with a **Sign in** button. No raw "PERMISSION_DENIED" text and no crash. | | |
| 5.3 | Tap **Sign in**. | The login screen opens. | | |
| 5.4 | Sign in as the test student. | Home opens with live data. | | |

## Result

| Case | Pass/Fail | Notes or bug links |
|---|---|---|
| 1. Airplane mode with cached data | | |
| 2. Airplane mode, fresh install | | |
| 3. Ingestion stopped | | |
| 4. AI unavailable | | |
| 5. Signed out | | |
