/**
 * NFR2 load test. N virtual students each sign in once, then repeatedly "open the app": the three
 * reads the app makes on open, in parallel (alerts, hazardReadings, sourceStatus), followed by a
 * random think time. "appOpen" is the time until all three have answered: Home plus alerts loaded.
 * It is also split into "appOpenFirst" (cold start, opens the connection) and "appOpenRepeat".
 *
 *   npm run run -- --users 50 --duration 180
 *   npm run run -- --users 100 --duration 180
 *   npm run run -- --users 50 --duration 120 --target production --confirm-production --max-reads 20000
 *
 * Options: --users N, --duration seconds, --ramp seconds (sign-ins spread over this time),
 * --think-min / --think-max ms, --accounts N (accounts to share; default = users),
 * --max-reads N (stop once this many billed reads are done), --timeout ms (a request slower than
 * this counts as failed, default 30000: a student would have given up), --out file.json
 */
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { accountEmail, numberArg, parseArgs, password, ROOT, targetFrom } from "./config.ts";
import { closeStudent, createStudent, errorCode, READS, type ReadName, signIn } from "./client.ts";
import { billedReads, type Sample, summarise, verdicts } from "./stats.ts";

const args = parseArgs(process.argv.slice(2));
const target = targetFrom(args);
const users = numberArg(args, "users", 50);
const durationMs = numberArg(args, "duration", 180) * 1000;
const rampMs = numberArg(args, "ramp", 10) * 1000;
const thinkMin = numberArg(args, "think-min", 1000);
const thinkMax = numberArg(args, "think-max", 5000);
const accounts = numberArg(args, "accounts", users);
const timeoutMs = numberArg(args, "timeout", 30_000);
const maxReads = numberArg(args, "max-reads", target === "production" ? 20_000 : Number.POSITIVE_INFINITY);
const out = typeof args.out === "string" ? args.out : join("results", `${target}-${users}users.json`);

const readNames = Object.keys(READS) as ReadName[];
const samples: Record<string, Sample[]> = { signIn: [], appOpen: [], appOpenFirst: [], appOpenRepeat: [], ...Object.fromEntries(readNames.map((n) => [n, []])) };
let reads = 0;
let stopReason = "duration reached";

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));
const think = () => thinkMin + Math.random() * (thinkMax - thinkMin);

/** Rejects after [timeoutMs]; the request itself is left to finish or fail on its own. */
function withTimeout<T>(promise: Promise<T>): Promise<T> {
  let timer: NodeJS.Timeout | undefined;
  const timeout = new Promise<never>((_, reject) => {
    timer = setTimeout(() => reject(new Error(`timeout after ${timeoutMs} ms`)), timeoutMs);
  });
  return Promise.race([promise, timeout]).finally(() => clearTimeout(timer));
}

async function timed<T>(fn: () => Promise<T>): Promise<{ ok: boolean; ms: number; value?: T; error?: string }> {
  const start = performance.now();
  try {
    const value = await withTimeout(fn());
    return { ok: true, ms: Math.round(performance.now() - start), value };
  } catch (error) {
    return { ok: false, ms: Math.round(performance.now() - start), error: errorCode(error) };
  }
}

async function virtualStudent(index: number, endAt: number): Promise<void> {
  await sleep((rampMs * index) / users);
  const student = createStudent(target, `vu-${index}`);
  try {
    const login = await timed(() => signIn(student, accountEmail(index % accounts), password(target)));
    samples.signIn.push({ ok: login.ok, ms: login.ms, error: login.error });
    if (!login.ok) return;

    let first = true;
    while (Date.now() < endAt && reads < maxReads) {
      const openStart = performance.now();
      const results = await Promise.all(
        readNames.map(async (name) => {
          const r = await timed(() => READS[name](student.db));
          const docs = r.value?.size ?? 0;
          if (r.ok) reads += billedReads(docs);
          samples[name].push({ ok: r.ok, ms: r.ms, docs, error: r.error });
          return r.ok;
        }),
      );
      const open: Sample = {
        ok: results.every(Boolean),
        ms: Math.round(performance.now() - openStart),
        error: results.every(Boolean) ? undefined : "a read failed",
      };
      // First open includes opening the connection (a cold app start); later opens reuse it.
      samples.appOpen.push(open);
      samples[first ? "appOpenFirst" : "appOpenRepeat"].push(open);
      first = false;
      if (reads >= maxReads) stopReason = `read budget of ${maxReads} reached`;
      await sleep(think());
    }
  } finally {
    await closeStudent(student);
  }
}

async function main() {
  console.log(`NFR2 load test: ${users} users on ${target}, ${durationMs / 1000} s, ramp ${rampMs / 1000} s, think ${thinkMin}-${thinkMax} ms, ${accounts} accounts.`);
  const startedAt = new Date();
  const endAt = Date.now() + rampMs + durationMs;
  await Promise.all(Array.from({ length: users }, (_, i) => virtualStudent(i, endAt)));

  const stats = Object.fromEntries(Object.entries(samples).map(([name, list]) => [name, summarise(list)]));
  const checks = verdicts(stats, readNames);
  const docsPerOpen = Object.fromEntries(readNames.map((n) => [n, samples[n].find((s) => s.ok)?.docs ?? null]));
  const result = {
    target,
    users,
    accounts,
    durationSeconds: durationMs / 1000,
    rampSeconds: rampMs / 1000,
    thinkMs: [thinkMin, thinkMax],
    timeoutMs,
    startedAt: startedAt.toISOString(),
    finishedAt: new Date().toISOString(),
    stopReason,
    billedReads: reads,
    docsPerOpen,
    stats,
    verdicts: checks,
  };

  console.table(
    Object.fromEntries(
      Object.entries(stats).map(([name, s]) => [
        name,
        { count: s.count, "success %": +(s.successRate * 100).toFixed(2), "p50 ms": s.p50, "p95 ms": s.p95, "max ms": s.max },
      ]),
    ),
  );
  for (const v of checks) console.log(`${v.pass ? "PASS" : "FAIL"}  ${v.name}: ${v.detail}`);
  console.log(`Billed reads (approx.): ${reads}. Docs per open: ${JSON.stringify(docsPerOpen)}. Stopped: ${stopReason}.`);
  const errors = Object.entries(stats).filter(([, s]) => Object.keys(s.errors).length);
  for (const [name, s] of errors) console.log(`Errors in ${name}: ${JSON.stringify(s.errors)}`);

  const path = join(ROOT, out);
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, JSON.stringify(result, null, 2) + "\n");
  console.log(`Saved ${out}`);
  process.exit(0);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
