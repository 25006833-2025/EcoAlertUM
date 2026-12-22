/**
 * Loads fixed test data into the Firestore EMULATOR (never production): the app's mock readings
 * with fresh times, three ok sourceStatus documents, and --alerts alerts (default 20; the app reads
 * at most 100). Uses the app's own mock files, so no government site is called.
 *
 *   npm run seed:emulator -- --alerts 20
 */
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { adminApp } from "./admin.ts";
import { numberArg, parseArgs, ROOT } from "./config.ts";

const MOCK = join(ROOT, "..", "..", "app", "src", "main", "assets", "mock");
const TIME_FIELDS = new Set(["validFrom", "validTo", "observedAt", "fetchedAt", "issuedAt", "expiresAt", "updatedAt"]);
const HOUR = 3_600_000;

type Doc = Record<string, unknown> & { id: string };

function withTimestamps(doc: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(doc)) {
    out[key] = TIME_FIELDS.has(key) && typeof value === "string" ? Timestamp.fromDate(new Date(value)) : value;
  }
  return out;
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const alertCount = numberArg(args, "alerts", 20);
  const db = getFirestore(adminApp("emulator"));
  const now = Date.now();
  const batch = db.batch();

  const readings = JSON.parse(readFileSync(join(MOCK, "hazardReadings.json"), "utf8")) as Doc[];
  for (const { id, ...reading } of readings) {
    const fresh = { ...withTimestamps(reading), fetchedAt: Timestamp.fromMillis(now) };
    if (reading.type === "weather_warning") {
      Object.assign(fresh, { validFrom: Timestamp.fromMillis(now - HOUR), validTo: Timestamp.fromMillis(now + 3 * HOUR) });
    }
    batch.set(db.collection("hazardReadings").doc(id), fresh);
  }

  for (const source of ["met", "infobanjir", "doe"]) {
    batch.set(db.collection("sourceStatus").doc(source), {
      source,
      ok: true,
      lastSuccessAt: Timestamp.fromMillis(now),
      lastAttemptAt: Timestamp.fromMillis(now),
      error: null,
      stationsMissing: [],
    });
  }

  // Repeat the mock alerts to the wanted count: the newest two active, the rest expired.
  const mockAlerts = JSON.parse(readFileSync(join(MOCK, "alerts.json"), "utf8")) as Doc[];
  for (let i = 0; i < alertCount; i++) {
    const { id: _id, ...base } = mockAlerts[i % mockAlerts.length];
    const issuedAt = now - i * 2 * HOUR;
    const active = i < 2;
    batch.set(db.collection("alerts").doc(`loadtest_alert_${String(i + 1).padStart(3, "0")}`), {
      ...withTimestamps(base),
      status: active ? "active" : "expired",
      issuedAt: Timestamp.fromMillis(issuedAt),
      updatedAt: Timestamp.fromMillis(issuedAt),
      expiresAt: Timestamp.fromMillis(active ? now + 3 * HOUR : issuedAt + HOUR),
    });
  }

  await batch.commit();
  console.log(`Seeded the emulator: ${readings.length} hazardReadings, 3 sourceStatus, ${alertCount} alerts.`);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
