/** Latency and success statistics for one action. Times are milliseconds. */
export interface Sample {
  ok: boolean;
  ms: number;
  /** Documents returned (Firestore bills one read per document, and at least one per query). */
  docs?: number;
  error?: string;
}

export interface ActionStats {
  count: number;
  ok: number;
  successRate: number;
  p50: number | null;
  p95: number | null;
  max: number | null;
  errors: Record<string, number>;
}

/** Nearest-rank percentile of successful latencies; null when there are none. */
export function percentile(sorted: number[], p: number): number | null {
  if (sorted.length === 0) return null;
  const rank = Math.ceil((p / 100) * sorted.length);
  return sorted[Math.min(sorted.length, Math.max(1, rank)) - 1];
}

export function summarise(samples: Sample[]): ActionStats {
  const okTimes = samples.filter((s) => s.ok).map((s) => s.ms).sort((a, b) => a - b);
  const errors: Record<string, number> = {};
  for (const s of samples) if (!s.ok) errors[s.error ?? "unknown"] = (errors[s.error ?? "unknown"] ?? 0) + 1;
  return {
    count: samples.length,
    ok: okTimes.length,
    successRate: samples.length ? okTimes.length / samples.length : 0,
    p50: percentile(okTimes, 50),
    p95: percentile(okTimes, 95),
    max: okTimes.length ? okTimes[okTimes.length - 1] : null,
    errors,
  };
}

/** Billed reads for one query result: one per document, minimum one. */
export function billedReads(docs: number): number {
  return Math.max(1, docs);
}

export interface Verdict {
  name: string;
  pass: boolean;
  detail: string;
}

export const P95_TARGET_MS = 3000;
export const MIN_SUCCESS_RATE = 0.99;

/**
 * NFR2 checks. At 50 users: p95 under 3 s for "app open" (Home + alerts) and each read.
 * At 100 users: success rate at least 99% and every read still succeeding.
 * Both are reported for any run; the README says which one applies to which user count.
 */
export function verdicts(stats: Record<string, ActionStats>, readActions: string[]): Verdict[] {
  const timed = ["appOpen", ...readActions];
  const p95 = timed.map((name) => {
    const s = stats[name];
    const pass = s !== undefined && s.p95 !== null && s.p95 < P95_TARGET_MS;
    return { name: `p95 < 3 s: ${name}`, pass, detail: s?.p95 === null || !s ? "no successful samples" : `${s.p95} ms` };
  });
  const reads = readActions.map((name) => stats[name]).filter(Boolean);
  const total = reads.reduce((n, s) => n + s.count, 0);
  const ok = reads.reduce((n, s) => n + s.ok, 0);
  const rate = total ? ok / total : 0;
  const success: Verdict = {
    name: "reads success rate >= 99%",
    pass: rate >= MIN_SUCCESS_RATE,
    detail: `${(rate * 100).toFixed(2)}% (${ok}/${total})`,
  };
  const working: Verdict = {
    name: "every read still works",
    pass: readActions.every((name) => (stats[name]?.ok ?? 0) > 0),
    detail: readActions.map((name) => `${name}: ${stats[name]?.ok ?? 0} ok`).join(", "),
  };
  return [...p95, success, working];
}
