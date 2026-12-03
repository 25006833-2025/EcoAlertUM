export const REPORT_CATEGORIES = [
  "flooded_walkway",
  "fallen_tree",
  "blocked_drain",
  "custom",
] as const;

export type ReportCategory =
  (typeof REPORT_CATEGORIES)[number];

export interface ReportClassification {
  category: ReportCategory;
  confidence: number;
  summary: string;
}

export function isReportCategory(
  value: unknown
): value is ReportCategory {
  return (
    typeof value === "string" &&
    REPORT_CATEGORIES.includes(value as ReportCategory)
  );
}

export function parseReportClassification(
  responseText: string
): ReportClassification {
  const parsed: unknown = JSON.parse(responseText);

  if (
    !parsed ||
    typeof parsed !== "object" ||
    Array.isArray(parsed)
  ) {
    throw new Error("Invalid report classification.");
  }

  const response = parsed as Record<string, unknown>;

  if (!isReportCategory(response.category)) {
    throw new Error("Invalid report category.");
  }

  if (
    typeof response.confidence !== "number" ||
    !Number.isFinite(response.confidence) ||
    response.confidence < 0 ||
    response.confidence > 1
  ) {
    throw new Error("Invalid classification confidence.");
  }

  if (
    typeof response.summary !== "string" ||
    response.summary.trim().length === 0 ||
    response.summary.length > 600
  ) {
    throw new Error("Invalid report summary.");
  }

  return {
    category: response.category,
    confidence: response.confidence,
    summary: response.summary.trim(),
  };
}