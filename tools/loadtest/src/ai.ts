/**
 * Small AI check, kept separate to protect the Gemini quota: --calls concurrent askAssistant
 * "explain" requests (default 10), one per test account, all at once. Records latency and how
 * many answers were the rules-based fallback (`status: "fallback"`) instead of Gemini.
 *
 *   npm run ai -- --alert loadtest_alert_001
 *   npm run ai -- --alert <real active alert id> --target production --confirm-production
 */
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { accountEmail, numberArg, parseArgs, password, ROOT, targetFrom } from "./config.ts";
import { askAssistant, closeStudent, createStudent, errorCode, signIn } from "./client.ts";
import { type Sample, summarise } from "./stats.ts";

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const target = targetFrom(args);
  const calls = Math.min(numberArg(args, "calls", 10), 20); // hard cap: Gemini quota
  const alertId = typeof args.alert === "string" ? args.alert : "loadtest_alert_001";
  const out = typeof args.out === "string" ? args.out : join("results", `${target}-ai-${calls}calls.json`);

  const students = Array.from({ length: calls }, (_, i) => createStudent(target, `ai-${i}`));
  await Promise.all(students.map((s, i) => signIn(s, accountEmail(i), password(target))));

  const samples: (Sample & { status?: string })[] = await Promise.all(
    students.map(async (student) => {
      const start = performance.now();
      try {
        const response = await askAssistant(student, alertId);
        const status = String((response.data as { status?: unknown })?.status ?? "unknown");
        return { ok: true, ms: Math.round(performance.now() - start), status };
      } catch (error) {
        return { ok: false, ms: Math.round(performance.now() - start), error: errorCode(error) };
      }
    }),
  );
  await Promise.all(students.map(closeStudent));

  const statuses: Record<string, number> = {};
  for (const s of samples) if (s.ok) statuses[s.status ?? "unknown"] = (statuses[s.status ?? "unknown"] ?? 0) + 1;
  const stats = summarise(samples);
  const result = { target, calls, alertId, at: new Date().toISOString(), stats, statuses, samples };

  console.log(`askAssistant x${calls} (concurrent) on ${target}:`);
  console.log(`  answered ${stats.ok}/${calls}, p50 ${stats.p50} ms, p95 ${stats.p95} ms, max ${stats.max} ms`);
  console.log(`  statuses: ${JSON.stringify(statuses)}  errors: ${JSON.stringify(stats.errors)}`);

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
