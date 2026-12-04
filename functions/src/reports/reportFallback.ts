import {
  isReportCategory,
  ReportCategory,
} from "./reportClassification";

export interface ReportFallback {
  category: ReportCategory;
  confidence: null;
  summary: string;
}

export function createReportFallback(
  originalCategory: unknown
): ReportFallback {
  return {
    category: isReportCategory(originalCategory)
      ? originalCategory
      : "custom",

    confidence: null,

    summary:
      "AI classification is unavailable. " +
      "Please review the original report description " +
      "and supporting evidence manually.",
  };
}