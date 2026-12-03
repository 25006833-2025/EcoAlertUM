import { onCall, HttpsError } from "firebase-functions/v2/https";
import { getFirestore } from "firebase-admin/firestore";

import { geminiApiKey, generateGeminiText } from "./gemini";
import { buildAssistantPrompt } from "./prompts";
import { validateAssistantRequest } from "./validation";
import { createFallbackResponse } from "../shared/fallback";
import { parseExplanationResponse } from "./parseExplanation";
import { parseChatResponse } from "./parseChatResponse";
import {
  buildHazardContext,
  getExplanationSources,
  prepareHazardContextForPrompt,
  getExplanationNotices,
  canGenerateCurrentExplanation,
  getChatSources,
  getChatNotices,
} from "./hazardContext";

export const askAssistant = onCall(
  {
    secrets: [geminiApiKey],
  },
  async (request) => {
    if (!request.auth) {
      throw new HttpsError(
        "unauthenticated",
        "Please sign in to use the AI assistant."
      );
    }

    const email = request.auth.token.email;
    const emailVerified = request.auth.token.email_verified;

    if (
      typeof email !== "string" ||
      !email.toLowerCase().endsWith("@siswa.um.edu.my") ||
      emailVerified !== true
    ) {
      throw new HttpsError(
        "permission-denied",
        "A verified Universiti Malaya student email is required."
      );
    }

    const validated = (() => {
      try {
        return validateAssistantRequest(request.data);
      } catch (error) {
        throw new HttpsError(
          "invalid-argument",
          error instanceof Error
            ? error.message
            : "Invalid assistant request."
        );
      }
    })();
    const db = getFirestore();

    let hazardContext = "";
    let explanationSources: string[] = [];
    let explanationNotices: string[] = [];
    let selectedHazardType: string | undefined;

    if (validated.mode === "explain") {
      try {
        const context = await buildHazardContext(
          db,
          validated.alertId
        );

        if (context.selectedAlertLookupFailed) {
          return createFallbackResponse(
            validated.language,
            "Selected alert information is unavailable."
          );
        }

        if (!context.selectedAlert) {
          throw new HttpsError(
            "not-found",
            "Alert not found."
          );
        }

        selectedHazardType = context.selectedAlert.hazardType;
        const safeContext = prepareHazardContextForPrompt(context);

        hazardContext = JSON.stringify(safeContext, null, 2);
        explanationSources = getExplanationSources(
          context,
          validated.language
        );
        explanationNotices = getExplanationNotices(
          context,
          validated.language
        );
        if (!canGenerateCurrentExplanation(context)) {
          const isMalay = validated.language === "ms";

          const fallback = createFallbackResponse(
            validated.language,
            "",
            selectedHazardType
          );

          const limitation = isMalay
            ? "Keadaan bahaya semasa tidak dapat disahkan berdasarkan maklumat yang tersedia. Sila rujuk maklumat dan pengumuman rasmi."
            : "Current hazard conditions cannot be confirmed based on the available information. Please refer to official information and announcements.";

          return {
            ...fallback,

            explanation: [
              ...explanationNotices,
              limitation,
            ].join("\n\n"),

            sources: Array.from(
              new Set([
                ...explanationSources,
                ...fallback.sources,
              ])
            ),
          };
        }
      } catch (error) {
        if (error instanceof HttpsError) {
          throw error;
        }

        console.error("Failed to build hazard context.");

        return createFallbackResponse(
          validated.language,
          "Hazard information is unavailable."
        );
      }
    } else {
      try {
        const context = await buildHazardContext(
          db,
          validated.alertId
        );

        if (context.selectedAlertLookupFailed) {
          return createFallbackResponse(
            validated.language,
            "Selected alert information is unavailable."
          );
        }

        if (
          validated.alertId &&
          !context.selectedAlert
        ) {
          throw new HttpsError(
            "not-found",
            "Alert not found."
          );
        }

        selectedHazardType =
          context.selectedAlert?.hazardType;

        const safeContext =
          prepareHazardContextForPrompt(context);

        hazardContext = JSON.stringify(
          safeContext,
          null,
          2
        );

        explanationSources = getChatSources(
          context,
          validated.language
        );

        explanationNotices = getChatNotices(
          context,
          validated.language
        );

      } catch (error) {
        if (error instanceof HttpsError) {
          throw error;
        }

        console.error(
          "Failed to build chatbot hazard context."
        );

        return createFallbackResponse(
          validated.language,
          "Hazard information is unavailable."
        );
      }
    }

    const prompt = buildAssistantPrompt(
      validated.mode,
      validated.language,
      hazardContext,
      validated.message,
      validated.history
    );

    try {
      const responseText = await generateGeminiText(
      prompt,
      true
    );

      if (validated.mode === "explain") {
        const response = parseExplanationResponse(responseText);

        return {
          ...response,

          explanation: [
            ...explanationNotices,
            response.explanation,
          ].join("\n\n"),

          sources: explanationSources,
        };
      }

      const response = parseChatResponse(responseText);

      if (response.status === "declined") {
        return response;
      }

      return {
        ...response,

        explanation: [
          ...explanationNotices,
          response.explanation,
        ].join("\n\n"),

        sources: explanationSources,
      };
    } catch (error) {
      console.error(
        "Gemini request or response parsing failed:",
        error
      );

      const fallback = createFallbackResponse(
        validated.language,
        hazardContext || "No specific hazard information is available.",
        selectedHazardType
      );

      return {
        ...fallback,

        explanation: [
          ...explanationNotices,
          fallback.explanation,
        ].join("\n\n"),
      };
    }
  }
);