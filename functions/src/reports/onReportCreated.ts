import { onDocumentCreated } from
  "firebase-functions/v2/firestore";

import {
  FieldValue,
  getFirestore,
} from "firebase-admin/firestore";

import {
  geminiApiKey,
  generateGeminiText,
} from "../assistant/gemini";

import {
  parseReportClassification,
} from "./reportClassification";

import {
  buildReportClassificationPrompt,
} from "./reportPrompt";

import {
  createReportFallback,
} from "./reportFallback";

export const onReportCreated = onDocumentCreated(
  {
    document: "reports/{reportId}",
    secrets: [geminiApiKey],
  },

  async (event) => {
    const snapshot = event.data;

    if (!snapshot) {
      return;
    }

    const report = snapshot.data();
    const reportId = event.params.reportId;
    const db = getFirestore();

    // Avoid unnecessary processing of completed reports.
    const latestSnapshot = await snapshot.ref.get();

    if (!latestSnapshot.exists) {
      return;
    }

    const latestReport = latestSnapshot.data();

    if (
      latestReport?.aiProcessingStatus === "completed" ||
      latestReport?.aiProcessingStatus === "fallback"
    ) {
      return;
    }

    const description = report.description;

    let result: Record<string, unknown>;

    if (
      typeof description !== "string" ||
      description.trim().length === 0 ||
      description.length > 3000
    ) {
      const fallback = createReportFallback(
        report.category
      );

      result = {
        aiCategory: fallback.category,
        aiConfidence: fallback.confidence,
        aiSummary: fallback.summary,
        aiProcessingStatus: "fallback",
        aiGeneratedBy: "rules",
        aiErrorCode: "invalid_description",
      };

    } else {
      try {
        const prompt =
          buildReportClassificationPrompt(
            description.trim()
          );

        const responseText =
          await generateGeminiText(prompt, true);

        const classification =
          parseReportClassification(responseText);

        result = {
          aiCategory: classification.category,
          aiConfidence: classification.confidence,
          aiSummary: classification.summary,
          aiProcessingStatus: "completed",
          aiGeneratedBy: "ai",
          aiErrorCode: null,
        };

      } catch {
        console.error(
          `AI classification failed for report ${reportId}.`
        );

        const fallback = createReportFallback(
          report.category
        );

        result = {
          aiCategory: fallback.category,
          aiConfidence: fallback.confidence,
          aiSummary: fallback.summary,
          aiProcessingStatus: "fallback",
          aiGeneratedBy: "rules",
          aiErrorCode: "classification_unavailable",
        };
      }
    }

    // Write only AI-generated metadata.
    // Preserve all moderator decisions and report fields.
    await db.runTransaction(async (transaction) => {
      const currentSnapshot =
        await transaction.get(snapshot.ref);

      if (!currentSnapshot.exists) {
        return;
      }

      const currentReport = currentSnapshot.data();

      if (
        currentReport?.aiProcessingStatus === "completed" ||
        currentReport?.aiProcessingStatus === "fallback"
      ) {
        return;
      }

      // Do not attach outdated AI results if the
      // original report has changed during processing.
      if (
        currentReport?.description !== report.description ||
        currentReport?.category !== report.category
      ) {
        return;
      }

      transaction.update(snapshot.ref, {
        ...result,
        aiProcessedAt: FieldValue.serverTimestamp(),
      });
    });

    console.log(
      `AI processing finished for report ${reportId}.`
    );
  }
);