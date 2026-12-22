# NFR2 load test: 50 and 100 concurrent students

**NFR2 (Performance):** The app shall load the Home dashboard and active alerts within 3 seconds with 50 concurrent users, and continue to deliver its expected functions with up to 100 concurrent users. (See [architecture.md](../architecture.md), section 8.)

**Pass marks used here**

| Users | Check | Pass when |
|---|---|---|
| 50 | Home + alerts load time | p95 of **appOpen** under **3 s**, and p95 of each read under 3 s |
| 100 | Still works | Success rate of all reads **at least 99%**, and every read still succeeds |

## Status

| Run | Where | Result |
|---|---|---|
| 50 users, 3 min | Firebase emulator | **PASS** |
| 100 users, 3 min | Firebase emulator | **PASS** |
| 10 concurrent AI calls | Firebase emulator, no Gemini key | All 10 answered with the safe fallback, no errors |
| 50 and 100 users | Real Blaze project | **Not run yet.** Waiting for approval. Steps below. |

The emulator results show that the app's reads and security rules work under 50 and 100 concurrent students, and that the test tool works. They are **not** proof of production speed: the emulator runs on the same laptop as the test, with no network in between (see Limitations). NFR2's evidence should come from the production run.

## Method

The tool is in [`tools/loadtest/`](../../tools/loadtest/) (Node + TypeScript, Firebase JS SDK).

- **One virtual student = one phone.** Each has its own Firebase app, its own sign-in and its own Firestore connection. It uses the client SDK, so the real security rules apply: only verified `@siswa.um.edu.my` accounts can read.
- **What each student does** (the same as the app on open, see `FirestoreAlertRepository` and `FirestoreHazardRepository`):
  1. Sign in once with email and password (`signIn`).
  2. "Open the app": three reads **in parallel**. Each one goes to the server, never a cache.
     - `alerts`: the newest 100 by `issuedAt`
     - `hazardReadings`: the whole collection
     - `sourceStatus`: the whole collection
  3. Wait a random think time (1–5 s on the emulator), then repeat step 2 until the time is up.
- **appOpen** is the time until all three reads have answered, which is when Home and the alerts are loaded. It is also split into:
  - **appOpenFirst**: the first open of each student. This is a cold start, because it also opens the connection.
  - **appOpenRepeat**: every later open.
- Students start spread over a 10 s ramp, then the load runs for 180 s.
- A request slower than 30 s counts as **failed**, because a student would have given up.
- The tool measures success rate, p50, p95 and max per action (nearest-rank percentiles of the successful requests), plus the approximate billed reads: one per document returned, minimum one per query.
- **Test data on the emulator:** 5 hazard readings (the app's mock file with fresh times), 3 `sourceStatus` documents, and 20 alerts (2 active, 18 expired). Each open therefore reads 28 documents.
- **AI:** a separate small run, to protect the Gemini quota. 10 students each send one `askAssistant` "explain" request at the same moment.

### Commands (emulator)

```powershell
firebase.cmd emulators:start --only auth,firestore,functions      # terminal 1, leave running
cd tools\loadtest; npm install                                    # terminal 2
npm run seed:emulator -- --alerts 20
npm run accounts -- create --count 100
npm run run -- --users 30 --duration 45 --ramp 5 --out results/warmup.json   # warm-up, not counted
npm run run -- --users 50 --duration 180
npm run run -- --users 100 --duration 180
npm run ai -- --alert loadtest_alert_001
```

Each run prints a table and PASS/FAIL lines, and saves a JSON file in `tools/loadtest/results/`.

## Results (emulator, 22 Dec 2026)

Laptop: Windows 11, Node 24, Firebase emulators (Auth, Firestore, Functions) and the load tool on the same machine. Times are in milliseconds.

### 50 users ([results](../../tools/loadtest/results/emulator-50users.json))

| Action | Count | Success | p50 | p95 | Max |
|---|---|---|---|---|---|
| signIn | 50 | 100% | 9 | 21 | 31 |
| **appOpen** (Home + alerts) | 3,088 | 100% | 22 | **53** | 219 |
| appOpenFirst (cold start) | 50 | 100% | 61 | 90 | 219 |
| appOpenRepeat | 3,038 | 100% | 22 | 49 | 174 |
| alerts | 3,088 | 100% | 20 | 47 | 191 |
| hazardReadings | 3,088 | 100% | 20 | 50 | 191 |
| sourceStatus | 3,088 | 100% | 21 | 52 | 218 |

**PASS:** appOpen p95 53 ms, well under 3 s, and every read under 3 s. 9,264 of 9,264 reads succeeded.

### 100 users ([results](../../tools/loadtest/results/emulator-100users.json))

| Action | Count | Success | p50 | p95 | Max |
|---|---|---|---|---|---|
| signIn | 100 | 100% | 1,646 | 3,108 | 3,365 |
| **appOpen** | 5,863 | 100% | 32 | 117 | 4,336 |
| appOpenFirst (cold start) | 100 | 100% | 2,063 | **3,997** | 4,336 |
| appOpenRepeat | 5,763 | 100% | 31 | 89 | 2,951 |
| alerts | 5,863 | 100% | 28 | 101 | 4,336 |
| hazardReadings | 5,863 | 100% | 30 | 107 | 4,336 |
| sourceStatus | 5,863 | 100% | 32 | 117 | 4,336 |

**PASS:** 17,589 of 17,589 reads succeeded (100%), and every read kept working. Note that sign-in and the first open were slow in this run: the first-open p95 was 4.0 s. That happened while 100 Firebase clients were starting at once on the same laptop as the emulator (CPU contention). Later opens were fast (p95 89 ms). The 3 s target applies to 50 users, so this doesn't fail NFR2, but it is worth watching in production.

### Earlier runs (kept for honesty, not used for the verdict)

- **Cold emulator, 50 users.** This was the first load after starting the emulators, so the Firestore emulator's Java process hadn't warmed up. Overall it passed: appOpen p50 20 ms, p95 1,624 ms, 100% of 8,589 reads. But first opens had a p95 of 4,249 ms (max 5,466 ms). After a short warm-up run, the same test gave 90 ms. The production service is always warm, so the warm figures are the fair ones.
- **First 100-user run, before the 30 s timeout existed.** 100% of 15,261 reads succeeded and appOpen p95 was 105 ms. However, **one** `sourceStatus` read took **29 minutes** (1,732,205 ms) to answer, which stretched the run to 31 minutes. The tool then had no time limit, so it counted that read as a success. We added the 30 s limit, and no request hit it in the later runs. The stall was on localhost, most likely in the emulator or the Node SDK, but we will look for it in the production run.

### AI: 10 concurrent askAssistant calls ([results](../../tools/loadtest/results/emulator-ai-10calls.json))

| Calls | Answered | Fallback | Errors | p50 | p95 | Max |
|---|---|---|---|---|---|---|
| 10 | 10 | **10** | 0 | 18,280 | 21,089 | 21,089 |

The emulator had no Gemini key (`functions/.secret.local` does not exist), and it was refused access to Secret Manager. So **all 10 answers were the predefined fallback text**: no crash, no raw error. This confirms the NFR1 fallback, but **the latency is not Gemini's**. It is mostly the emulator failing to fetch the secret and starting function workers. A real Gemini latency needs the production run below (or a real key in `.secret.local`).

## Running it against the real Blaze project (not done yet)

**Do not run this until it has been approved.** Every production command refuses to run without `--confirm-production`, and `run` stops itself at `--max-reads` (default 20,000).

### What is needed

1. **A web app config.** In the Firebase console, open Project settings → General → Your apps → Add app → Web (for example, name it `loadtest`). Copy `apiKey`, `authDomain` and `projectId` into `tools/loadtest/.env.loadtest.local`. This file is git-ignored.
   ```
   FIREBASE_API_KEY=...
   FIREBASE_AUTH_DOMAIN=ecoalertum.firebaseapp.com
   FIREBASE_PROJECT_ID=ecoalertum
   LOADTEST_PASSWORD=<a long random password>
   ```
   Don't use the key from `app/google-services.json`: it may be restricted to the Android app.
2. **A service account key**, used only to create and delete the test accounts. Get it from Project settings → Service accounts → Generate new private key. Save it as `tools/loadtest/ecoalertum.serviceAccount.json` (git-ignored), then run:
   ```powershell
   $env:GOOGLE_APPLICATION_CREDENTIALS = "$PWD\ecoalertum.serviceAccount.json"
   ```
3. **Test accounts.** 100 accounts, from `ecoalert-loadtest-001@siswa.um.edu.my` to `-100`, created already verified with the Admin SDK, so **no email is sent**. The unusual prefix makes a clash with a real student's address very unlikely. The test only reads, so nothing is written to Firestore. Delete the accounts straight after the run.
4. **No change to security rules or indexes.** The test uses the same rules and queries as the app (`alerts` ordered by `issuedAt` uses the automatic single-field index).
5. **A budget alert** on the Blaze plan, if not already set (architecture.md suggests about RM 20).

### Read count and cost

The count per open is `min(alerts, 100) + hazardReadings + sourceStatus`. On the emulator that was 20 + 5 + 3 = 28. **Check the real `alerts` count in the console first**: with 100 or more alerts, every open costs about 108 reads.

The emulator plan (1–5 s think time, 3 min) is a stress test. It did about 86,000 reads at 50 users and 164,000 at 100. That's too many for the free tier. **For production, use a lighter plan that stays inside the free 50,000 reads a day:**

| Run | Command | Opens (approx.) | Reads at 28 per open |
|---|---|---|---|
| A: 50 users | `npm run run -- --users 50 --duration 60 --ramp 30 --think-min 5000 --think-max 10000 --max-reads 15000 --target production --confirm-production` | about 500 | about 14,000 (capped at 15,000) |
| B: 100 users | `npm run run -- --users 100 --duration 60 --ramp 30 --think-min 5000 --think-max 10000 --max-reads 25000 --target production --confirm-production` | about 1,000 | about 25,000 (capped) |
| AI: 10 calls | `npm run ai -- --alert <id of a current alert> --target production --confirm-production` | 10 calls | a few hundred reads (hazard context), 10 Gemini requests |
| **Total** | | | **about 40,000 reads**, inside the free 50,000 a day |

- **Cost:** Firestore reads beyond the free tier cost about US$0.06 per 100,000 (check the price for the project's Firestore location in the console). Even if the cap were hit and the free tier was already used by other traffic that day, A + B would cost less than US$0.05. At 108 reads per open, the caps stop each run early. Raise the caps, or run A and B on different days, to get the full minute.
- **Auth:** 100 email/password sign-ins are free. They are spread over a 30 s ramp, because Firebase Auth may answer `auth/too-many-requests` to many sign-ins from one IP. If that happens, it shows up under `signIn` errors.
- **Functions and Gemini:** 10 calls are far inside the free invocations. `setGlobalOptions({ maxInstances: 10 })` means 10 calls at once is the most that can run in parallel. The Gemini model is `gemini-3.5-flash-lite`. If its rate limit is lower than 10 requests a minute, some answers will be `fallback`. That is itself a result worth recording.

### Steps

```powershell
cd tools\loadtest
npm run accounts -- create --count 100 --target production --confirm-production
# Run A, Run B and the AI run (commands in the table above), one at a time
npm run accounts -- delete --count 100 --target production --confirm-production
```

Afterwards:
- Delete the service account key in the console (Service accounts → Manage keys) and the local JSON file.
- Optionally remove the `loadtest` web app.
- Copy the production results into a new section of this file.

## Limitations

- **Emulator is not production.** The emulator is a single local process on the same laptop as the test, with no network between them, and it doesn't scale like Firestore. Its numbers mostly show that the queries, rules and tool work under concurrency. On a phone in Malaysia, production adds network time to every read, so expect higher numbers there.
- **One machine plays every phone.** In the 100-user run, starting 100 clients at once competed for CPU with the emulator, which is why sign-in and first opens were slow. Production removes the emulator from the laptop, but the tool still runs on one computer and one network connection.
- **One-off reads, not listeners.** The app keeps live listeners open. The test repeats one-off server reads, which load the server more than a listener that only receives changes. Real-time updates are not simulated.
- **Think time.** 1–5 s between opens means each student re-opens the app about every 3 s. That's much heavier than real use, on purpose (a stress test). The production plan uses 5–10 s to stay inside the free tier.
- **Accounts.** The emulator used one account per student. In production, if fewer accounts are created and shared (`--accounts`), several "phones" share one user. Firestore reads aren't affected, but it is less realistic for Auth.
- **Fixed data size.** Results depend on how many alerts exist (up to 100 per open). The emulator had 20.
- **AI latency** was not measured with Gemini (no key on the emulator).
