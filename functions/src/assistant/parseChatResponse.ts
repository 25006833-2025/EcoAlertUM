import { AssistantResponse } from "../shared/types";

export function parseChatResponse(
  responseText: string
): AssistantResponse {
  let parsed: unknown;

  try {
    parsed = JSON.parse(responseText);
  } catch {
    throw new Error("Invalid chatbot JSON response.");
  }

  if (
    !parsed ||
    typeof parsed !== "object" ||
    Array.isArray(parsed)
  ) {
    throw new Error("Invalid chatbot response.");
  }

  const response = parsed as Record<string, unknown>;

  if (
    response.status !== "ok" &&
    response.status !== "declined"
  ) {
    throw new Error("Invalid chatbot response status.");
  }

  if (
    typeof response.explanation !== "string" ||
    response.explanation.trim().length === 0
  ) {
    throw new Error("Invalid chatbot explanation.");
  }

  if (
    !Array.isArray(response.steps) ||
    response.steps.length > 3 ||
    response.steps.some(
      (step) =>
        typeof step !== "string" ||
        step.trim().length === 0
    )
  ) {
    throw new Error("Invalid chatbot safety steps.");
  }

  return {
    status: response.status,
    explanation: response.explanation.trim(),

    steps:
      response.status === "declined"
        ? []
        : response.steps.map(
            (step: string) => step.trim()
          ),

    sources: [],
    generatedBy: "ai",
  };
}