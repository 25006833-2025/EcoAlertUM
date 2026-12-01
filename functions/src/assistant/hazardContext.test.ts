import { test } from "node:test";
import assert from "node:assert/strict";
import { Timestamp } from "firebase-admin/firestore";

import {
  toDate,
  toIsoString,
  getReadingFreshness,
  getEffectiveAlertStatus,
  normalizeSourceStatus,
  normalizeReading,
  normalizeAlert,
  normalizeVerifiedReport,
  normalizeForecast,
  getEmergencyGuidance,
} from "./hazardContext";

const NOW = new Date("2026-12-01T10:00:00Z");

function minutesAgo(minutes: number): Timestamp {
  return Timestamp.fromMillis(
    NOW.getTime() - minutes * 60_000
  );
}

function minutesLater(minutes: number): Timestamp {
  return Timestamp.fromMillis(
    NOW.getTime() + minutes * 60_000
  );
}

// Timestamp utilities

test("converts Firestore Timestamp into Date", () => {
  assert.deepEqual(
    toDate(Timestamp.fromDate(NOW)),
    NOW
  );
});

test("converts Timestamp into ISO string", () => {
  assert.equal(
    toIsoString(Timestamp.fromDate(NOW)),
    NOW.toISOString()
  );
});

test("handles missing and invalid timestamps", () => {
  assert.equal(toDate(null), null);
  assert.equal(toDate(undefined), null);
  assert.equal(toDate("invalid"), null);
  assert.equal(toDate(new Date("invalid")), null);
});

// Reading freshness

test("MET reading within 15 minutes is fresh", () => {
  assert.equal(
    getReadingFreshness(
      "met", minutesAgo(10), true, NOW
    ),
    "fresh"
  );
});

test("MET reading older than 15 minutes is outdated", () => {
  assert.equal(
    getReadingFreshness(
      "met", minutesAgo(16), true, NOW
    ),
    "outdated"
  );
});

test("InfoBanjir reading within 45 minutes is fresh", () => {
  assert.equal(
    getReadingFreshness(
      "infobanjir", minutesAgo(40), true, NOW
    ),
    "fresh"
  );
});

test("DOE reading older than 45 minutes is outdated", () => {
  assert.equal(
    getReadingFreshness(
      "doe", minutesAgo(46), true, NOW
    ),
    "outdated"
  );
});

test("failed source is unavailable", () => {
  assert.equal(
    getReadingFreshness(
      "met", minutesAgo(5), false, NOW
    ),
    "unavailable"
  );
});

test("missing source status is unknown", () => {
  assert.equal(
    getReadingFreshness(
      "met", minutesAgo(5), null, NOW
    ),
    "unknown"
  );
});

test("missing reading timestamp is unknown", () => {
  assert.equal(
    getReadingFreshness(
      "met", null, true, NOW
    ),
    "unknown"
  );
});

test("future fetchedAt is unknown", () => {
  assert.equal(
    getReadingFreshness(
      "met", minutesLater(5), true, NOW
    ),
    "unknown"
  );
});

// Alert status

test("unexpired active alert remains active", () => {
  assert.equal(
    getEffectiveAlertStatus(
      "active", minutesLater(30), NOW
    ),
    "active"
  );
});

test("past expiry overrides stored active status", () => {
  assert.equal(
    getEffectiveAlertStatus(
      "active", minutesAgo(1), NOW
    ),
    "expired"
  );
});

test("alert expiring now is expired", () => {
  assert.equal(
    getEffectiveAlertStatus(
      "active", Timestamp.fromDate(NOW), NOW
    ),
    "expired"
  );
});

test("cancelled alert remains cancelled", () => {
  assert.equal(
    getEffectiveAlertStatus(
      "cancelled", minutesLater(30), NOW
    ),
    "cancelled"
  );
});

test("active alert without expiry is unknown", () => {
  assert.equal(
    getEffectiveAlertStatus(
      "active", null, NOW
    ),
    "unknown"
  );
});

// Reading normalization

test("missing station is marked unavailable", () => {
  const source = normalizeSourceStatus(
    "infobanjir",
    {
      ok: true,
      lastSuccessAt: minutesAgo(1),
      stationsMissing: ["station_1"],
    }
  );

  const reading = normalizeReading(
    "reading_1",
    {
      source: "infobanjir",
      stationId: "station_1",
      type: "flood_level",
      fetchedAt: minutesAgo(5),
    },
    source,
    NOW
  );

  assert.equal(reading.stationMissing, true);
  assert.equal(reading.freshness, "unavailable");
});

test("expired weather warning is identified", () => {
  const source = normalizeSourceStatus(
    "met",
    { ok: true }
  );

  const reading = normalizeReading(
    "warning_1",
    {
      source: "met",
      type: "weather_warning",
      fetchedAt: minutesAgo(5),
      validFrom: minutesAgo(120),
      validTo: minutesAgo(10),
    },
    source,
    NOW
  );

  assert.equal(reading.validity, "expired");
});

// Alert normalization

test("alert preserves hazard type and missing reading IDs", () => {
  const alert = normalizeAlert(
    "alert_1",
    {
      hazardType: "flood_level",
      status: "active",
      expiresAt: minutesAgo(5),
      readingIds: ["missing_reading"],
    },
    [],
    NOW
  );

  assert.equal(alert.hazardType, "flood_level");
  assert.equal(alert.effectiveStatus, "expired");

  assert.deepEqual(
    alert.missingReadingIds,
    ["missing_reading"]
  );
});

// Verified reports

test("recent verified report is included", () => {
  const report = normalizeVerifiedReport(
    "report_1",
    {
      status: "verified",
      category: "flooded_walkway",
      description: "Water accumulation near walkway.",
      createdAt: minutesAgo(60),
      reporterUid: "private_uid",
      verifiedBy: "moderator_uid",
      photoPath: "private_photo_path",
    },
    NOW
  );

  assert.ok(report);
  assert.equal(report.status, "verified");

  assert.equal("reporterUid" in report, false);
  assert.equal("verifiedBy" in report, false);
  assert.equal("photoPath" in report, false);
});

test("unverified report is excluded", () => {
  assert.equal(
    normalizeVerifiedReport(
      "report_2",
      {
        status: "unverified",
        createdAt: minutesAgo(10),
      },
      NOW
    ),
    null
  );
});

test("verified report older than 24 hours is excluded", () => {
  assert.equal(
    normalizeVerifiedReport(
      "report_3",
      {
        status: "verified",
        createdAt: minutesAgo(1500),
      },
      NOW
    ),
    null
  );
});

// Forecasts

test("forecast excludes past dates", () => {
  const forecast = normalizeForecast(
    "Tn079",
    {
      locationName: "Kuala Lumpur",
      fetchedAt: minutesAgo(60),
      days: [
        { date: "2026-11-30" },
        { date: "2026-12-01" },
        { date: "2026-12-02" },
      ],
    },
    NOW
  );

  assert.equal(forecast.freshness, "fresh");

  assert.deepEqual(
    forecast.days.map((day) => day.date),
    ["2026-12-01", "2026-12-02"]
  );
});

test("forecast older than 12 hours is outdated", () => {
  const forecast = normalizeForecast(
    "Tn079",
    {
      fetchedAt: minutesAgo(721),
      days: [],
    },
    NOW
  );

  assert.equal(forecast.freshness, "outdated");
});

// Emergency guidance

test("emergency guidance uses approved national number", () => {
  const guidance = getEmergencyGuidance();

  assert.equal(guidance.nationalEmergencyNumber, "999");
  assert.equal(guidance.campusDirectoryAvailable, true);
});