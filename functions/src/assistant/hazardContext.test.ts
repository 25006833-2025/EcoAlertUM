import { test } from "node:test";
import assert from "node:assert/strict";
import { Firestore, Timestamp } from "firebase-admin/firestore";

import {
  HazardContext,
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
  buildHazardContext,
  getExplanationSources,
  canUseReadingAsCurrent,
  sanitizeReadingForPrompt,
  prepareHazardContextForPrompt,
  formatMalaysiaTime,
  getExplanationNotices,
  canGenerateCurrentExplanation,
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
  assert.equal("description" in report, false);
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

test("verified report excludes identifiers and free-text location", () => {
  const report = normalizeVerifiedReport(
    "report_1",
    {
      status: "verified",
      category: "flooded_walkway",
      locationLabel: "Private student information",
      createdAt: minutesAgo(10),
    },
    NOW
  );

  assert.ok(report);
  assert.equal(report.category, "flooded_walkway");
  assert.equal("id" in report, false);
  assert.equal("locationLabel" in report, false);
});

test("custom report text is replaced with a generic category", () => {
  const report = normalizeVerifiedReport(
    "report_2",
    {
      status: "verified",
      category: "Arbitrary user-entered text",
      createdAt: minutesAgo(10),
    },
    NOW
  );

  assert.ok(report);
  assert.equal(report.category, "other");
});

function createMockFirestore(
  failedCollections: string[] = [],
  selectedAlertExists = true,
  selectedAlertFails = false
): Firestore {
  return {
    collection(name: string) {
      const query = {
        where() {
          return query;
        },

        orderBy() {
          return query;
        },

        limit() {
          return query;
        },

        async get() {
          if (failedCollections.includes(name)) {
            throw new Error(
              `Simulated failure: ${name}`
            );
          }

          return { docs: [] };
        },

        doc(id: string) {
          return {
            async get() {
              if (
                selectedAlertFails ||
                failedCollections.includes(name)
              ) {
                throw new Error(
                  "Simulated selected alert failure"
                );
              }

              return {
                id,
                exists: selectedAlertExists,

                data() {
                  return selectedAlertExists
                    ? {
                        hazardType: "flood_level",
                        status: "active",
                        issuedAt: minutesAgo(30),
                        expiresAt: minutesLater(60),
                        readingIds: [],
                      }
                    : undefined;
                },
              };
            },
          };
        },
      };

      return query;
    },
  } as unknown as Firestore;
}
test("context retains selected alert when all queries succeed", async () => {
  const db = createMockFirestore();

  const context = await buildHazardContext(
    db,
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);
  assert.equal(
    context.selectedAlert.hazardType,
    "flood_level"
  );

  assert.equal(
    context.selectedAlert.effectiveStatus,
    "active"
  );

  assert.deepEqual(context.unavailableSections, []);
  assert.equal(context.selectedAlertLookupFailed, false);
});

test("reports query failure does not discard selected alert", async () => {
  const db = createMockFirestore(["reports"]);

  const context = await buildHazardContext(
    db,
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);
  assert.deepEqual(context.verifiedReports, []);

  assert.ok(
    context.unavailableSections.includes(
      "verifiedReports"
    )
  );

  assert.equal(context.selectedAlertLookupFailed, false);
});

test("missing selected alert is distinguished from query failure", async () => {
  const db = createMockFirestore([], false);

  const context = await buildHazardContext(
    db,
    "missing_alert",
    NOW
  );

  assert.equal(context.selectedAlert, null);
  assert.equal(context.selectedAlertLookupFailed, false);
  assert.deepEqual(context.unavailableSections, []);
});

test("selected alert query failure is identified", async () => {
  const db = createMockFirestore([], true, true);

  const context = await buildHazardContext(
    db,
    "alert_1",
    NOW
  );

  assert.equal(context.selectedAlert, null);
  assert.equal(context.selectedAlertLookupFailed, true);

  assert.ok(
    context.unavailableSections.includes(
      "selectedAlert"
    )
  );
});

test("context preserves emergency guidance when all Firestore queries fail", async () => {
  const db = createMockFirestore([
    "hazardReadings",
    "sourceStatus",
    "reports",
    "forecasts",
    "alerts",
  ]);

  const context = await buildHazardContext(
    db,
    "alert_1",
    NOW
  );

  assert.equal(context.selectedAlert, null);
  assert.equal(context.selectedAlertLookupFailed, true);

  assert.deepEqual(context.readings, []);
  assert.deepEqual(context.activeAlerts, []);
  assert.deepEqual(context.verifiedReports, []);
  assert.deepEqual(context.forecasts, []);

  assert.equal(context.unavailableSections.length, 5);

  assert.equal(
    context.emergencyGuidance.nationalEmergencyNumber,
    "999"
  );
});

test("explanation includes MET source for a fresh weather warning", async () => {
  const context = await buildHazardContext(
    createMockFirestore(),
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);

  const reading = normalizeReading(
    "met_1",
    {
      source: "met",
      type: "weather_warning",
      fetchedAt: minutesAgo(5),
      validFrom: minutesAgo(30),
      validTo: minutesLater(60),
    },
    normalizeSourceStatus("met", { ok: true }),
    NOW
  );

  context.selectedAlert.associatedReadings = [reading];

  assert.deepEqual(
    getExplanationSources(context, "en"),
    [
      "EcoAlert UM alert record",
      "MET Malaysia",
    ]
  );
});

test("explanation excludes outdated readings from sources", async () => {
  const context = await buildHazardContext(
    createMockFirestore(),
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);

  const reading = normalizeReading(
    "jps_1",
    {
      source: "infobanjir",
      type: "flood_level",
      fetchedAt: minutesAgo(60),
    },
    normalizeSourceStatus("infobanjir", { ok: true }),
    NOW
  );

  context.selectedAlert.associatedReadings = [reading];

  assert.deepEqual(
    getExplanationSources(context, "en"),
    ["EcoAlert UM alert record"]
  );
});

test("explanation excludes expired weather warnings from sources", async () => {
  const context = await buildHazardContext(
    createMockFirestore(),
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);

  const reading = normalizeReading(
    "met_1",
    {
      source: "met",
      type: "weather_warning",
      fetchedAt: minutesAgo(5),
      validFrom: minutesAgo(60),
      validTo: minutesAgo(10),
    },
    normalizeSourceStatus("met", { ok: true }),
    NOW
  );

  context.selectedAlert.associatedReadings = [reading];

  assert.deepEqual(
    getExplanationSources(context, "en"),
    ["EcoAlert UM alert record"]
  );
});

test("explanation source labels support Bahasa Melayu", async () => {
  const context = await buildHazardContext(
    createMockFirestore(),
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);

  const reading = normalizeReading(
    "doe_1",
    {
      source: "doe",
      type: "air_quality",
      observedAt: minutesAgo(15),
      fetchedAt: minutesAgo(10),
    },
    normalizeSourceStatus("doe", { ok: true }),
    NOW
  );

  context.selectedAlert.associatedReadings = [reading];

  assert.deepEqual(
    getExplanationSources(context, "ms"),
    [
      "Rekod amaran EcoAlert UM",
      "Jabatan Alam Sekitar (JAS)",
    ]
  );
});

function createTestFloodReading(
  overrides: Record<string, unknown> = {},
  sourceAvailable: boolean = true
) {
  return normalizeReading(
    "test_flood_reading",
    {
      source: "infobanjir",
      type: "flood_level",
      stationId: "test_station",
      stationName: "Test Station",
      value: 32.5,
      previousValue: 31.8,
      unit: "m",
      level: "warning",
      thresholds: {
        alert: 31,
        warning: 32,
        danger: 33,
      },
      observedAt: minutesAgo(10),
      fetchedAt: minutesAgo(5),
      ...overrides,
    },
    normalizeSourceStatus("infobanjir", {
      ok: sourceAvailable,
    }),
    NOW
  );
}

test("allows a fresh observation from an available source", () => {
  const reading = createTestFloodReading();

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    true
  );
});

test("rejects an outdated observation despite fresh retrieval", () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    false
  );
});

test("rejects a reading with missing observation time", () => {
  const reading = createTestFloodReading({
    observedAt: null,
  });

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    false
  );
});

test("rejects a future observation timestamp", () => {
  const reading = createTestFloodReading({
    observedAt: minutesLater(10),
  });

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    false
  );
});

test("rejects a reading when its source is unavailable", () => {
  const reading = createTestFloodReading({}, false);

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    false
  );
});

test("allows an observation exactly at the freshness limit", () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(45),
  });

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    true
  );
});

test("rejects an observation beyond the freshness limit", () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(46),
  });

  assert.equal(
    canUseReadingAsCurrent(reading, NOW),
    false
  );
});

test("preserves measurements from an eligible reading", () => {
  const reading = createTestFloodReading();

  const sanitized = sanitizeReadingForPrompt(reading, NOW);

  assert.equal(sanitized.value, 32.5);
  assert.equal(sanitized.previousValue, 31.8);
  assert.equal(sanitized.level, "warning");
  assert.deepEqual(sanitized.thresholds, {
    alert: 31,
    warning: 32,
    danger: 33,
  });
  assert.equal(sanitized.canUseAsCurrent, true);
  assert.equal(sanitized.measurementWithheld, false);
});

test("withholds measurements from an outdated observation", () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  const sanitized = sanitizeReadingForPrompt(reading, NOW);

  assert.equal(sanitized.value, null);
  assert.equal(sanitized.previousValue, null);
  assert.equal(sanitized.thresholds, null);
  assert.equal(sanitized.level, "unknown");
  assert.equal(sanitized.canUseAsCurrent, false);
  assert.equal(sanitized.measurementWithheld, true);
});

test("withholds measurements when the source is unavailable", () => {
  const reading = createTestFloodReading({}, false);

  const sanitized = sanitizeReadingForPrompt(reading, NOW);

  assert.equal(sanitized.value, null);
  assert.equal(sanitized.previousValue, null);
  assert.equal(sanitized.thresholds, null);
  assert.equal(sanitized.measurementWithheld, true);
});

test("removes unreliable measurement summaries", () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
    summary: {
      en: "Water level is 32.5 metres.",
      ms: "Paras air ialah 32.5 meter.",
    },
  });

  const sanitized = sanitizeReadingForPrompt(reading, NOW);

  assert.deepEqual(sanitized.summary, {
    en: "",
    ms: "",
  });
});

test("preserves summaries from eligible readings", () => {
  const reading = createTestFloodReading({
    summary: {
      en: "Water level exceeds the warning threshold.",
      ms: "Paras air melebihi ambang amaran.",
    },
  });

  const sanitized = sanitizeReadingForPrompt(reading, NOW);

  assert.deepEqual(sanitized.summary, reading.summary);
});

test("sanitizing a reading does not modify the original reading", () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  const sanitized = sanitizeReadingForPrompt(reading, NOW);

  assert.equal(sanitized.value, null);

  assert.equal(reading.value, 32.5);
  assert.equal(reading.previousValue, 31.8);
  assert.equal(reading.level, "warning");
  assert.deepEqual(reading.thresholds, {
    alert: 31,
    warning: 32,
    danger: 33,
  });
});

async function createTestAlertContext(
  reading = createTestFloodReading()
): Promise<HazardContext> {
  const context = await buildHazardContext(
    createMockFirestore(),
    "alert_1",
    NOW
  );

  assert.ok(context.selectedAlert);

  context.selectedAlert.title = {
    en: "Rising river water level",
    ms: "Paras air sungai meningkat",
  };

  context.selectedAlert.message = {
    en: "River water level is 32.5 metres.",
    ms: "Paras air sungai ialah 32.5 meter.",
  };

  context.selectedAlert.associatedReadings = [reading];
  context.selectedAlert.readingIds = [reading.id];
  context.selectedAlert.missingReadingIds = [];

  context.readings = [reading];

  return context;
}

test("preserves alert text when associated readings are eligible", async () => {
  const context = await createTestAlertContext();

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.canDescribeCurrentConditions,
    true
  );

  assert.equal(
    sanitized.selectedAlert.alertTextWithheld,
    false
  );

  assert.deepEqual(
    sanitized.selectedAlert.title,
    context.selectedAlert?.title
  );

  assert.deepEqual(
    sanitized.selectedAlert.message,
    context.selectedAlert?.message
  );
});

test("withholds alert text when the alert is expired", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "expired";

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.canDescribeCurrentConditions,
    false
  );

  assert.equal(
    sanitized.selectedAlert.alertTextWithheld,
    true
  );

  assert.deepEqual(sanitized.selectedAlert.title, {
    en: "",
    ms: "",
  });

  assert.deepEqual(sanitized.selectedAlert.message, {
    en: "",
    ms: "",
  });
});

test("withholds alert text when associated observations are outdated", async () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  const context = await createTestAlertContext(reading);

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.alertTextWithheld,
    true
  );

  assert.equal(
    sanitized.selectedAlert.associatedReadings[0].value,
    null
  );
});

test("withholds alert text when the source is unavailable", async () => {
  const reading = createTestFloodReading({}, false);

  const context = await createTestAlertContext(reading);

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.alertTextWithheld,
    true
  );
});

test("withholds alert text when associated readings are missing", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.missingReadingIds = [
    "missing_reading",
  ];

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.alertTextWithheld,
    true
  );
});

test("withholds alert text when no associated readings exist", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.associatedReadings = [];
  context.selectedAlert.readingIds = [];

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.alertTextWithheld,
    true
  );
});

test("filters unreliable readings throughout the hazard context", async () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  const context = await createTestAlertContext(reading);

  assert.ok(context.selectedAlert);

  context.activeAlerts = [context.selectedAlert];

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.selectedAlert.associatedReadings[0].value,
    null
  );

  assert.equal(
    sanitized.activeAlerts[0].associatedReadings[0].value,
    null
  );

  assert.equal(
    sanitized.readings[0].value,
    null
  );
});

test("context sanitization does not modify original alert text", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "expired";

  const originalMessage = {
    ...context.selectedAlert.message,
  };

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.deepEqual(sanitized.selectedAlert.message, {
    en: "",
    ms: "",
  });

  assert.deepEqual(
    context.selectedAlert.message,
    originalMessage
  );
});

test("converts UTC timestamp to Malaysian time", () => {
  const result = formatMalaysiaTime(
    "2026-12-01T10:00:00.000Z"
  );

  assert.equal(
    result,
    "01/12/2026, 18:00:00 MYT (UTC+8)"
  );
});

test("handles midnight rollover in Malaysian time", () => {
  const result = formatMalaysiaTime(
    "2026-12-01T18:30:00.000Z"
  );

  assert.equal(
    result,
    "02/12/2026, 02:30:00 MYT (UTC+8)"
  );
});

test("handles year rollover in Malaysian time", () => {
  const result = formatMalaysiaTime(
    "2026-12-31T18:00:00.000Z"
  );

  assert.equal(
    result,
    "01/01/2027, 02:00:00 MYT (UTC+8)"
  );
});

test("returns null for missing timestamp", () => {
  assert.equal(formatMalaysiaTime(null), null);
});

test("returns null for invalid timestamp", () => {
  assert.equal(
    formatMalaysiaTime("invalid-date"),
    null
  );
});

test("prompt context includes Malaysian timestamps", async () => {
  const context = await createTestAlertContext();

  const sanitized = prepareHazardContextForPrompt(context);

  assert.ok(sanitized.selectedAlert);

  assert.equal(
    sanitized.currentTimeMYT,
    formatMalaysiaTime(context.currentTime)
  );

  assert.equal(
    sanitized.selectedAlert.issuedAtMYT,
    formatMalaysiaTime(
      sanitized.selectedAlert.issuedAt
    )
  );

  assert.equal(
    sanitized.selectedAlert.expiresAtMYT,
    formatMalaysiaTime(
      sanitized.selectedAlert.expiresAt
    )
  );

  assert.equal(
    sanitized.readings[0].observedAtMYT,
    formatMalaysiaTime(context.readings[0].observedAt)
  );

  assert.equal(
    sanitized.readings[0].fetchedAtMYT,
    formatMalaysiaTime(context.readings[0].fetchedAt)
  );

  assert.equal(
    sanitized.currentTime,
    context.currentTime
  );
});

test("generates a notice for an expired alert", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "expired";

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes("This alert has expired.")
  );
});

test("generates a notice for a cancelled alert", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "cancelled";

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes("This alert has been cancelled.")
  );
});

test("generates a notice for unknown alert status", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "unknown";

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes(
      "The current status of this alert cannot be confirmed."
    )
  );
});

test("generates a notice when an associated source is unavailable", async () => {
  const reading = createTestFloodReading({}, false);

  const context = await createTestAlertContext(reading);

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes(
      "At least one associated data source is currently unavailable."
    )
  );
});

test("generates a notice for outdated readings", async () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(65),
    fetchedAt: minutesAgo(60),
  });

  const context = await createTestAlertContext(reading);

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes(
      "Some associated readings are outdated and do not represent current conditions."
    )
  );
});

test("generates a limitation notice for outdated observations with fresh retrieval", async () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  const context = await createTestAlertContext(reading);

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes(
      "The available information is insufficient to fully confirm current conditions."
    )
  );
});

test("generates a local testing environment disclaimer", async () => {
  const context = await createTestAlertContext();

  context.executionEnvironment = "emulator";

  const notices = getExplanationNotices(context, "en");

  assert.ok(
    notices.includes(
      "This information comes from a local testing environment and does not confirm actual campus conditions."
    )
  );
});

test("generates deterministic notices in Bahasa Melayu", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.executionEnvironment = "emulator";
  context.selectedAlert.effectiveStatus = "expired";

  const notices = getExplanationNotices(context, "ms");

  assert.ok(
    notices.includes(
      "Amaran ini telah tamat tempoh."
    )
  );

  assert.ok(
    notices.includes(
      "Maklumat ini daripada persekitaran ujian tempatan dan tidak mengesahkan keadaan sebenar kampus."
    )
  );
});

test("includes testing environment labels in English", async () => {
  const context = await createTestAlertContext();

  context.executionEnvironment = "emulator";

  assert.deepEqual(
    getExplanationSources(context, "en"),
    [
      "EcoAlert UM alert record (test environment)",
      "Public InfoBanjir (JPS) (test environment)",
    ]
  );
});

test("includes testing environment labels in Bahasa Melayu", async () => {
  const context = await createTestAlertContext();

  context.executionEnvironment = "emulator";

  assert.deepEqual(
    getExplanationSources(context, "ms"),
    [
      "Rekod amaran EcoAlert UM (persekitaran ujian)",
      "Public InfoBanjir (JPS) (persekitaran ujian)",
    ]
  );
});

test("does not include testing labels in deployed environments", async () => {
  const context = await createTestAlertContext();

  context.executionEnvironment = "deployed";

  assert.deepEqual(
    getExplanationSources(context, "en"),
    [
      "EcoAlert UM alert record",
      "Public InfoBanjir (JPS)",
    ]
  );
});

test("excludes unavailable sources in emulator environments", async () => {
  const reading = createTestFloodReading({}, false);

  const context = await createTestAlertContext(reading);

  context.executionEnvironment = "emulator";

  assert.deepEqual(
    getExplanationSources(context, "en"),
    [
      "EcoAlert UM alert record (test environment)",
    ]
  );
});

test("excludes outdated observations despite fresh retrieval", async () => {
  const reading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  const context = await createTestAlertContext(reading);

  context.executionEnvironment = "deployed";

  assert.deepEqual(
    getExplanationSources(context, "en"),
    [
      "EcoAlert UM alert record",
    ]
  );
});

test("does not duplicate source attribution labels", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.executionEnvironment = "deployed";

  const reading = createTestFloodReading();

  context.selectedAlert.associatedReadings = [
    reading,
    {
      ...reading,
      id: "another_reading",
    },
  ];

  assert.deepEqual(
    getExplanationSources(context, "en"),
    [
      "EcoAlert UM alert record",
      "Public InfoBanjir (JPS)",
    ]
  );
});

test("allows AI explanation for an active alert with eligible readings", async () => {
  const context = await createTestAlertContext();

  assert.equal(
    canGenerateCurrentExplanation(context),
    true
  );
});

test("rejects AI explanation for an expired alert", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "expired";

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation for a cancelled alert", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "cancelled";

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation for unknown alert status", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.effectiveStatus = "unknown";

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation when no alert is selected", async () => {
  const context = await createTestAlertContext();

  context.selectedAlert = null;

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation when official readings fail to load", async () => {
  const context = await createTestAlertContext();

  context.unavailableSections.push("officialReadings");

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation when no associated readings exist", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.associatedReadings = [];
  context.selectedAlert.readingIds = [];

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation when associated readings are missing", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  context.selectedAlert.missingReadingIds = [
    "missing_reading",
  ];

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation when the associated source is unavailable", async () => {
  const reading = createTestFloodReading({}, false);

  const context = await createTestAlertContext(reading);

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("rejects AI explanation when any associated observation is outdated", async () => {
  const context = await createTestAlertContext();

  assert.ok(context.selectedAlert);

  const outdatedReading = createTestFloodReading({
    observedAt: minutesAgo(60),
  });

  context.selectedAlert.associatedReadings.push({
    ...outdatedReading,
    id: "outdated_reading",
  });

  context.selectedAlert.readingIds.push(
    "outdated_reading"
  );

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});

test("allows AI explanation for an active MET weather warning with future validTo", async () => {
  const reading = normalizeReading(
    "met_weather_warning",
    {
      source: "met",
      type: "weather_warning",
      fetchedAt: minutesAgo(5),
      validFrom: minutesAgo(30),
      validTo: minutesLater(60),
    },
    normalizeSourceStatus("met", { ok: true }),
    NOW
  );

  const context = await createTestAlertContext(reading);

  assert.equal(reading.validity, "current");

  assert.equal(
    canGenerateCurrentExplanation(context),
    true
  );
});

test("rejects AI explanation for an expired MET weather warning", async () => {
  const reading = normalizeReading(
    "met_weather_warning",
    {
      source: "met",
      type: "weather_warning",
      fetchedAt: minutesAgo(5),
      validFrom: minutesAgo(60),
      validTo: minutesAgo(10),
    },
    normalizeSourceStatus("met", { ok: true }),
    NOW
  );

  const context = await createTestAlertContext(reading);

  assert.equal(reading.validity, "expired");

  assert.equal(
    canGenerateCurrentExplanation(context),
    false
  );
});