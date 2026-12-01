import {
  DocumentData,
  Firestore,
  Timestamp,
} from "firebase-admin/firestore";

import { MAX_AGE_MS } from "../alerts/runAlertRules";
import { READINGS, SOURCE_STATUS } from "../ingest/store";

export type DataFreshness =
  | "fresh"
  | "outdated"
  | "unavailable"
  | "unknown";

export type EffectiveAlertStatus =
  | "active"
  | "expired"
  | "cancelled"
  | "unknown";

/**
 * Converts a Firestore timestamp into a valid Date.
 */
export function toDate(value: unknown): Date | null {
  if (value instanceof Timestamp) {
    return value.toDate();
  }

  if (
    value instanceof Date &&
    Number.isFinite(value.getTime())
  ) {
    return value;
  }

  return null;
}

/**
 * Converts a timestamp into an ISO 8601 string
 * for the AI prompt.
 */
export function toIsoString(
  value: unknown
): string | null {
  return toDate(value)?.toISOString() ?? null;
}

/**
 * Determines the freshness of an individual
 * official hazard reading.
 */
export function getReadingFreshness(
  source: string,
  fetchedAt: unknown,
  sourceAvailable: boolean | null,
  now: Date,
): DataFreshness {
  if (sourceAvailable === false) {
    return "unavailable";
  }

  const fetched = toDate(fetchedAt);
  const maxAge = MAX_AGE_MS[source];

  if (!fetched || maxAge === undefined) {
    return "unknown";
  }

  const age = now.getTime() - fetched.getTime();

  if (age < 0) {
    return "unknown";
  }

  if (age > maxAge) {
    return "outdated";
  }

  if (sourceAvailable !== true) {
    return "unknown";
  }

  return "fresh";
}

/**
 * Determines the actual alert status using
 * both its stored status and expiration time.
 */
export function getEffectiveAlertStatus(
  status: unknown,
  expiresAt: unknown,
  now: Date,
): EffectiveAlertStatus {
  if (status === "cancelled") {
    return "cancelled";
  }

  if (status === "expired") {
    return "expired";
  }

  if (status !== "active") {
    return "unknown";
  }

  const expiry = toDate(expiresAt);

  if (!expiry) {
    return "unknown";
  }

  if (expiry.getTime() <= now.getTime()) {
    return "expired";
  }

  return "active";
}
export interface SourceContext {
  source: string;
  available: boolean | null;
  lastSuccessAt: string | null;
  lastAttemptAt: string | null;
  stationsMissing: string[];
}

export interface HazardReadingContext {
  id: string;
  type: string;
  source: string;
  stationId: string;
  stationName: string;
  stationDistanceKm: number | null;
  value: number | null;
  unit: string | null;
  previousValue: number | null;
  thresholds: {
    alert: number | null;
    warning: number | null;
    danger: number | null;
  } | null;
  level: string;
  summary: {
    en: string;
    ms: string;
  };
  observedAt: string | null;
  fetchedAt: string | null;
  validFrom: string | null;
  validTo: string | null;
  freshness: DataFreshness;
  sourceAvailable: boolean | null;
  stationMissing: boolean;
  validity: "current" | "expired" | "upcoming" | "unknown" | "not_applicable";
}
function stringOrNull(value: unknown): string | null {
  return typeof value === "string" ? value : null;
}

function numberOrNull(value: unknown): number | null {
  return typeof value === "number" &&
    Number.isFinite(value)
    ? value
    : null;
}

export function normalizeSourceStatus(
  source: string,
  data: DocumentData,
): SourceContext {
  return {
    source,
    available:
      typeof data.ok === "boolean" ? data.ok : null,
    lastSuccessAt: toIsoString(data.lastSuccessAt),
    lastAttemptAt: toIsoString(data.lastAttemptAt),
    stationsMissing: Array.isArray(data.stationsMissing)
      ? data.stationsMissing.filter(
          (item: unknown): item is string =>
            typeof item === "string"
        )
      : [],
  };
}

export function normalizeReading(
  id: string,
  data: DocumentData,
  sourceStatus: SourceContext | undefined,
  now: Date,
): HazardReadingContext {
  const source = stringOrNull(data.source) ?? "unknown";
  const type = stringOrNull(data.type) ?? "unknown";
  const stationId = stringOrNull(data.stationId) ?? "";

  const stationMissing =
    sourceStatus?.stationsMissing.includes(stationId) ?? false;

  const freshness = stationMissing
    ? "unavailable"
    : getReadingFreshness(
        source,
        data.fetchedAt,
        sourceStatus?.available ?? null,
        now,
      );

  const validFrom = toDate(data.validFrom);
  const validTo = toDate(data.validTo);

  let validity: HazardReadingContext["validity"] =
    "not_applicable";

  if (type === "weather_warning") {
    if (validTo && validTo.getTime() <= now.getTime()) {
      validity = "expired";
    } else if (
      validFrom &&
      validFrom.getTime() > now.getTime()
    ) {
      validity = "upcoming";
    } else if (
      validFrom &&
      validTo &&
      validFrom.getTime() < validTo.getTime()
    ) {
      validity = "current";
    } else {
      validity = "unknown";
    }
  }

  return {
    id,
    type,
    source,
    stationId,
    stationName:
      stringOrNull(data.stationName) ?? "Unknown station",
    stationDistanceKm: numberOrNull(data.stationDistanceKm),
    value: numberOrNull(data.value),
    unit: stringOrNull(data.unit),
    previousValue: numberOrNull(data.previousValue),

    thresholds: data.thresholds
      ? {
          alert: numberOrNull(data.thresholds.alert),
          warning: numberOrNull(data.thresholds.warning),
          danger: numberOrNull(data.thresholds.danger),
        }
      : null,

    level: stringOrNull(data.level) ?? "unknown",

    summary: {
      en: stringOrNull(data.summary?.en) ?? "",
      ms: stringOrNull(data.summary?.ms) ?? "",
    },

    observedAt: toIsoString(data.observedAt),
    fetchedAt: toIsoString(data.fetchedAt),
    validFrom: toIsoString(data.validFrom),
    validTo: toIsoString(data.validTo),

    freshness,
    sourceAvailable: sourceStatus?.available ?? null,
    stationMissing,
    validity,
  };
}
export async function loadOfficialReadings(
  db: Firestore,
  now: Date = new Date(),
): Promise<{
  readings: HazardReadingContext[];
  sources: SourceContext[];
}> {
  const [readingSnapshot, statusSnapshot] =
    await Promise.all([
      db.collection(READINGS).get(),
      db.collection(SOURCE_STATUS).get(),
    ]);

  const sources = statusSnapshot.docs.map((doc) =>
    normalizeSourceStatus(doc.id, doc.data())
  );

  const sourceMap = new Map(
    sources.map((source) => [source.source, source])
  );

  const readings = readingSnapshot.docs.map((doc) => {
    const data = doc.data();

    return normalizeReading(
      doc.id,
      data,
      sourceMap.get(data.source),
      now,
    );
  });

  return {
    readings,
    sources,
  };
}
export interface AlertContext {
  id: string;
  hazardType: string;
  title: {
    en: string;
    ms: string;
  };
  message: {
    en: string;
    ms: string;
  };
  level: string;
  area: string;
  storedStatus: string;
  effectiveStatus: EffectiveAlertStatus;
  issuedAt: string | null;
  expiresAt: string | null;
  ruleId: string | null;
  readingIds: string[];
  associatedReadings: HazardReadingContext[];
  missingReadingIds: string[];
}
export function normalizeAlert(
  id: string,
  data: DocumentData,
  readings: HazardReadingContext[],
  now: Date,
): AlertContext {
  const readingIds: string[] = Array.isArray(data.readingIds)
    ? data.readingIds.filter(
        (item: unknown): item is string =>
          typeof item === "string"
      )
    : [];

  const readingMap = new Map(
    readings.map((reading) => [reading.id, reading])
  );

  const associatedReadings = readingIds
    .map((readingId) => readingMap.get(readingId))
    .filter(
      (reading): reading is HazardReadingContext =>
        reading !== undefined
    );

  const missingReadingIds = readingIds.filter(
    (readingId) => !readingMap.has(readingId)
  );

  return {
    id,

    hazardType:
      stringOrNull(data.hazardType) ?? "unknown",

    title: {
      en: stringOrNull(data.title?.en) ?? "",
      ms: stringOrNull(data.title?.ms) ?? "",
    },

    message: {
      en: stringOrNull(data.message?.en) ?? "",
      ms: stringOrNull(data.message?.ms) ?? "",
    },

    level: stringOrNull(data.level) ?? "unknown",

    area: stringOrNull(data.area) ?? "unknown",

    storedStatus:
      stringOrNull(data.status) ?? "unknown",

    effectiveStatus: getEffectiveAlertStatus(
      data.status,
      data.expiresAt,
      now,
    ),

    issuedAt: toIsoString(data.issuedAt),

    expiresAt: toIsoString(data.expiresAt),

    ruleId: stringOrNull(data.ruleId),

    readingIds,

    associatedReadings,

    missingReadingIds,
  };
}
export async function loadSelectedAlert(
  db: Firestore,
  alertId: string,
  readings: HazardReadingContext[],
  now: Date = new Date(),
): Promise<AlertContext | null> {
  const snapshot = await db
    .collection("alerts")
    .doc(alertId)
    .get();

  if (!snapshot.exists) {
    return null;
  }

  const data = snapshot.data();

  if (!data) {
    return null;
  }

  return normalizeAlert(
    snapshot.id,
    data,
    readings,
    now,
  );
}
export async function loadActiveAlerts(
  db: Firestore,
  readings: HazardReadingContext[],
  now: Date = new Date(),
): Promise<AlertContext[]> {
  const snapshot = await db
    .collection("alerts")
    .where("status", "==", "active")
    .get();

  return snapshot.docs
    .map((doc) =>
      normalizeAlert(
        doc.id,
        doc.data(),
        readings,
        now,
      )
    )
    .filter(
      (alert) => alert.effectiveStatus === "active"
    );
}
const MAX_VERIFIED_REPORTS = 20;
const REPORT_MAX_AGE_MS = 24 * 60 * 60 * 1000;

export interface VerifiedReportContext {
  id: string;
  category: string;
  description: string;
  locationLabel: string;
  status: "verified";
  createdAt: string | null;
  verifiedAt: string | null;
  informationType: "verified_student_report";
}

export function normalizeVerifiedReport(
  id: string,
  data: DocumentData,
  now: Date,
): VerifiedReportContext | null {
  if (data.status !== "verified") {
    return null;
  }

  const createdAt = toDate(data.createdAt);

  if (!createdAt) {
    return null;
  }

  const age = now.getTime() - createdAt.getTime();

  if (age < 0 || age > REPORT_MAX_AGE_MS) {
    return null;
  }

  return {
    id,

    category:
      stringOrNull(data.category) ?? "unknown",

    description:
      (stringOrNull(data.description) ?? "")
        .slice(0, 500),

    locationLabel:
      stringOrNull(data.locationLabel) ??
      "Unknown location",

    status: "verified",

    createdAt: toIsoString(data.createdAt),

    verifiedAt: toIsoString(data.verifiedAt),

    informationType: "verified_student_report",
  };
}
export async function loadVerifiedReports(
  db: Firestore,
  now: Date = new Date(),
): Promise<VerifiedReportContext[]> {
  const cutoff = Timestamp.fromMillis(
    now.getTime() - REPORT_MAX_AGE_MS
  );

  const snapshot = await db
    .collection("reports")
    .where("status", "==", "verified")
    .where("createdAt", ">=", cutoff)
    .orderBy("createdAt", "desc")
    .limit(MAX_VERIFIED_REPORTS)
    .get();

  return snapshot.docs
    .map((doc) =>
      normalizeVerifiedReport(
        doc.id,
        doc.data(),
        now,
      )
    )
    .filter(
      (report): report is VerifiedReportContext =>
        report !== null
    );
}
const FORECAST_MAX_AGE_MS = 12 * 60 * 60 * 1000;

interface LocalizedContextText {
  en: string;
  ms: string;
}

export interface ForecastDayContext {
  date: string;
  morning: LocalizedContextText;
  afternoon: LocalizedContextText;
  night: LocalizedContextText;
  summary: LocalizedContextText;
  summaryWhen: LocalizedContextText;
  minTemp: number | null;
  maxTemp: number | null;
}

export interface ForecastContext {
  locationId: string;
  locationName: string;
  source: "met";
  fetchedAt: string | null;
  freshness: DataFreshness;
  informationType: "weather_forecast";
  days: ForecastDayContext[];
}
function normalizeLocalizedText(
  value: unknown,
): LocalizedContextText {
  if (typeof value === "string") {
    return {
      en: value,
      ms: "",
    };
  }

  const data = value as
    | { en?: unknown; ms?: unknown }
    | null
    | undefined;

  return {
    en: stringOrNull(data?.en) ?? "",
    ms: stringOrNull(data?.ms) ?? "",
  };
}

export function normalizeForecast(
  id: string,
  data: DocumentData,
  now: Date,
): ForecastContext {
  const fetchedAt = toDate(data.fetchedAt);

  let freshness: DataFreshness = "unknown";

  if (fetchedAt) {
    const age =
      now.getTime() - fetchedAt.getTime();

    if (age >= 0) {
      freshness =
        age > FORECAST_MAX_AGE_MS
          ? "outdated"
          : "fresh";
    }
  }

  const today = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Kuala_Lumpur",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(now);

  const days: ForecastDayContext[] =
    Array.isArray(data.days)
      ? data.days
          .filter(
            (day: DocumentData) =>
              day &&
              typeof day.date === "string" &&
              /^\d{4}-\d{2}-\d{2}$/.test(day.date) &&
              day.date >= today
          )
          .map((day: DocumentData) => ({
            date: day.date,
            morning: normalizeLocalizedText(day.morning),
            afternoon: normalizeLocalizedText(day.afternoon),
            night: normalizeLocalizedText(day.night),
            summary: normalizeLocalizedText(day.summary),
            summaryWhen: normalizeLocalizedText(day.summaryWhen),
            minTemp: numberOrNull(day.minTemp),
            maxTemp: numberOrNull(day.maxTemp),
          }))
          .sort(
            (a: ForecastDayContext, b: ForecastDayContext) =>
              a.date.localeCompare(b.date)
          )
          .slice(0, 7)
      : [];

  return {
    locationId: id,
    locationName:
      stringOrNull(data.locationName) ??
      "Unknown location",
    source: "met",
    fetchedAt: toIsoString(data.fetchedAt),
    freshness,
    informationType: "weather_forecast",
    days,
  };
}
export async function loadForecasts(
  db: Firestore,
  now: Date = new Date(),
): Promise<ForecastContext[]> {
  const snapshot = await db
    .collection("forecasts")
    .get();

  return snapshot.docs.map((doc) =>
    normalizeForecast(
      doc.id,
      doc.data(),
      now,
    )
  );
}
export interface EmergencyGuidanceContext {
  nationalEmergencyNumber: string;
  instructions: LocalizedContextText;
  campusDirectoryAvailable: boolean;
  campusDirectoryLocation: string;
}

export function getEmergencyGuidance(): EmergencyGuidanceContext {
  return {
    nationalEmergencyNumber: "999",

    instructions: {
      en: "In an emergency, call 999. Follow official emergency instructions. Refer to the Emergency Contacts screen for campus contact information.",

      ms: "Dalam situasi kecemasan, hubungi 999. Ikuti arahan kecemasan rasmi. Rujuk skrin Kenalan Kecemasan untuk maklumat hubungan kampus.",
    },

    campusDirectoryAvailable: true,

    campusDirectoryLocation: "Emergency Contacts screen",
  };
}
export interface HazardContext {
  currentTime: string;
  timeZone: string;
  selectedAlert: AlertContext | null;
  activeAlerts: AlertContext[];
  readings: HazardReadingContext[];
  sources: SourceContext[];
  verifiedReports: VerifiedReportContext[];
  forecasts: ForecastContext[];
  emergencyGuidance: EmergencyGuidanceContext;
}

export async function buildHazardContext(
  db: Firestore,
  alertId?: string,
  now: Date = new Date(),
): Promise<HazardContext> {
  const [
    officialData,
    verifiedReports,
    forecasts,
  ] = await Promise.all([
    loadOfficialReadings(db, now),
    loadVerifiedReports(db, now),
    loadForecasts(db, now),
  ]);

  const { readings, sources } = officialData;

  const [selectedAlert, activeAlerts] =
    await Promise.all([
      alertId
        ? loadSelectedAlert(
            db,
            alertId,
            readings,
            now,
          )
        : Promise.resolve(null),

      loadActiveAlerts(db, readings, now),
    ]);

  return {
    currentTime: now.toISOString(),
    timeZone: "Asia/Kuala_Lumpur",
    selectedAlert,
    activeAlerts,
    readings,
    sources,
    verifiedReports,
    forecasts,
    emergencyGuidance: getEmergencyGuidance(),
  };
}