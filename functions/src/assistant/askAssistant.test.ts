
import { test } from "node:test";
import assert from "node:assert/strict";
import {
  Firestore,
  Timestamp,
} from "firebase-admin/firestore";

import {
  buildHazardContext,
  normalizeReading,
  normalizeSourceStatus,
} from "./hazardContext";

import {
  createAskAssistantHandler,
} from "./askAssistant";

import type { CallableRequest } from "firebase-functions/v2/https";
import type { HazardContext } from "./hazardContext";

function createMockFirestore(): Firestore {
  return {
    collection(name: string) {
      const query: any = {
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
          return { docs: [] };
        },

        doc(id: string) {
          return {
            async get() {
              return {
                id,
                exists: true,

                data() {
                  return {
                    hazardType: "weather_warning",
                    status: "active",
                    issuedAt: Timestamp.fromDate(
                      new Date(Date.now() - 30 * 60_000)
                    ),
                    expiresAt: Timestamp.fromDate(
                      new Date(Date.now() + 60 * 60_000)
                    ),
                    readingIds: [],
                  };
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

async function createTestContext(
  readingType: "active" | "expired" | "outdated"
): Promise<HazardContext> {
  const db = createMockFirestore();
  const now = new Date();

  const context = await buildHazardContext(
    db,
    "test_alert",
    now
  );

  assert.ok(context.selectedAlert);

  let reading;

  if (readingType === "active") {
    reading = normalizeReading(
      "test_met_warning",
      {
        source: "met",
        type: "weather_warning",
        fetchedAt: Timestamp.fromDate(
          new Date(now.getTime() - 5 * 60_000)
        ),
        validFrom: Timestamp.fromDate(
          new Date(now.getTime() - 30 * 60_000)
        ),
        validTo: Timestamp.fromDate(
          new Date(now.getTime() + 60 * 60_000)
        ),
      },
      normalizeSourceStatus("met", { ok: true }),
      now
    );
  } else if (readingType === "expired") {
    reading = normalizeReading(
      "test_met_warning",
      {
        source: "met",
        type: "weather_warning",
        fetchedAt: Timestamp.fromDate(
          new Date(now.getTime() - 5 * 60_000)
        ),
        validFrom: Timestamp.fromDate(
          new Date(now.getTime() - 60 * 60_000)
        ),
        validTo: Timestamp.fromDate(
          new Date(now.getTime() - 10 * 60_000)
        ),
      },
      normalizeSourceStatus("met", { ok: true }),
      now
    );
  } else {
    reading = normalizeReading(
      "test_flood_reading",
      {
        source: "infobanjir",
        type: "flood_level",
        stationId: "test_station",
        stationName: "Test Station",
        observedAt: Timestamp.fromDate(
          new Date(now.getTime() - 60 * 60_000)
        ),
        fetchedAt: Timestamp.fromDate(
          new Date(now.getTime() - 5 * 60_000)
        ),
        value: 32.5,
      },
      normalizeSourceStatus("infobanjir", {
        ok: true,
      }),
      now
    );
  }

  context.selectedAlert.hazardType =
    reading.type === "weather_warning"
      ? "weather_warning"
      : "flood_level";

  context.selectedAlert.title = {
    en: "Test hazard warning",
    ms: "Amaran bahaya ujian",
  };

  context.selectedAlert.message = {
    en: "Test hazard information.",
    ms: "Maklumat bahaya ujian.",
  };

  context.selectedAlert.associatedReadings = [reading];
  context.selectedAlert.readingIds = [reading.id];
  context.selectedAlert.missingReadingIds = [];

  context.readings = [reading];

  return context;
}

const geminiResponse = JSON.stringify({
  explanation: "The latest readings indicate a current hazard.",
  steps: [
    "Avoid affected areas.",
    "Follow official safety instructions.",
  ],
});

async function runExplainTest(
  context: HazardContext
) {
  const db = createMockFirestore();
  let geminiCalls = 0;

  const handler = createAskAssistantHandler({
    getFirestore: () => db,

    buildHazardContext: async () => context,

    generateGeminiText: async () => {
      geminiCalls++;
      return geminiResponse;
    },
  });

  const request = {
    data: {
      mode: "explain",
      language: "en",
      alertId: "test_alert",
    },

    auth: {
      uid: "test-user",
      token: {
        email: "test@siswa.um.edu.my",
        email_verified: true,
      },
    },
  } as unknown as CallableRequest<unknown>;

  const result = await handler(request);

  return {
    result,
    geminiCalls,
  };
}

test(
  "active warning with current MET reading generates AI explanation",
  async () => {
    const context = await createTestContext("active");

    const { result, geminiCalls } =
      await runExplainTest(context);

    assert.equal(geminiCalls, 1);
    assert.equal(result.status, "ok");
    assert.equal(result.generatedBy, "ai");

    assert.match(
      result.explanation,
      /latest readings indicate a current hazard/
    );
  }
);

test(
  "expired MET warning returns fallback without calling Gemini",
  async () => {
    const context = await createTestContext("expired");

    const { result, geminiCalls } =
      await runExplainTest(context);

    assert.equal(geminiCalls, 0);
    assert.equal(result.status, "fallback");
    assert.equal(result.generatedBy, "rules");
  }
);

test(
  "outdated reading returns fallback without calling Gemini",
  async () => {
    const context = await createTestContext("outdated");

    const { result, geminiCalls } =
      await runExplainTest(context);

    assert.equal(geminiCalls, 0);
    assert.equal(result.status, "fallback");
    assert.equal(result.generatedBy, "rules");
  }
);
