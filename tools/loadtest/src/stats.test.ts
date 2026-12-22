import { test } from "node:test";
import assert from "node:assert/strict";
import { billedReads, percentile, summarise, verdicts } from "./stats.ts";

test("nearest-rank percentile", () => {
  const sorted = Array.from({ length: 100 }, (_, i) => i + 1); // 1..100
  assert.equal(percentile(sorted, 50), 50);
  assert.equal(percentile(sorted, 95), 95);
  assert.equal(percentile(sorted, 100), 100);
  assert.equal(percentile([7], 95), 7);
  assert.equal(percentile([], 95), null);
});

test("summary ignores failed samples for latency and counts errors", () => {
  const s = summarise([
    { ok: true, ms: 100 },
    { ok: true, ms: 300 },
    { ok: false, ms: 5000, error: "unavailable" },
    { ok: false, ms: 10, error: "unavailable" },
  ]);
  assert.equal(s.count, 4);
  assert.equal(s.ok, 2);
  assert.equal(s.successRate, 0.5);
  assert.equal(s.max, 300);
  assert.deepEqual(s.errors, { unavailable: 2 });
});

test("an empty query is still billed one read", () => {
  assert.equal(billedReads(0), 1);
  assert.equal(billedReads(12), 12);
});

test("verdicts: p95 under 3 s and 99% success", () => {
  const fast = summarise(Array.from({ length: 100 }, () => ({ ok: true, ms: 200 })));
  const slow = summarise(Array.from({ length: 100 }, () => ({ ok: true, ms: 3500 })));
  const flaky = summarise([
    ...Array.from({ length: 97 }, () => ({ ok: true, ms: 200 })),
    ...Array.from({ length: 3 }, () => ({ ok: false, ms: 0, error: "x" })),
  ]);

  const good = verdicts({ appOpen: fast, alerts: fast }, ["alerts"]);
  assert.ok(good.every((v) => v.pass));

  const bad = verdicts({ appOpen: slow, alerts: flaky }, ["alerts"]);
  assert.equal(bad.find((v) => v.name === "p95 < 3 s: appOpen")?.pass, false);
  assert.equal(bad.find((v) => v.name === "reads success rate >= 99%")?.pass, false);
  assert.equal(bad.find((v) => v.name === "every read still works")?.pass, true);
});
