package com.ecoalertum.android.assistant

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

class AssistantRepository(
    private val functions: FirebaseFunctions =
        FirebaseFunctions.getInstance(),
) {
    suspend fun explainHazard(
        alertId: String,
        language: String = "en",
    ): AssistantResponse {
        require(alertId.isNotBlank()) {
            "An alert ID is required."
        }

        val request = mapOf(
            "mode" to "explain",
            "language" to language,
            "alertId" to alertId,
        )

        return callAssistant(request)
    }

    suspend fun chat(
        message: String,
        language: String = "en",
        alertId: String? = null,
        history: List<AssistantChatMessage> = emptyList(),
    ): AssistantResponse {
        require(message.isNotBlank()) {
            "A message is required."
        }

        val request = mutableMapOf<String, Any>(
            "mode" to "chat",
            "language" to language,
            "message" to message.trim(),
            "history" to history
                .filter { it.content.isNotBlank() }
                .takeLast(10)
                .map { chatMessage ->
                    mapOf(
                        "role" to chatMessage.role,
                        "content" to buildHistoryContent(chatMessage),
                    )
                },
        )

        if (!alertId.isNullOrBlank()) {
            request["alertId"] = alertId
        }

        return callAssistant(request)
    }

    private suspend fun callAssistant(
        request: Map<String, Any>,
    ): AssistantResponse {
        val result = functions
            .getHttpsCallable("askAssistant")
            .call(request)
            .await()

        val data = result.data as? Map<*, *>
            ?: throw IllegalStateException(
                "Invalid AI Assistant response."
            )

        return AssistantResponse(
            status = data["status"] as? String
                ?: throw IllegalStateException(
                    "Missing response status."
                ),

            explanation = data["explanation"] as? String
                ?: throw IllegalStateException(
                    "Missing explanation."
                ),

            steps = (data["steps"] as? List<*>)
                ?.filterIsInstance<String>()
                ?: emptyList(),

            sources = (data["sources"] as? List<*>)
                ?.filterIsInstance<String>()
                ?: emptyList(),

            generatedBy = data["generatedBy"] as? String
                ?: "unknown",
        )
    }
}
private fun buildHistoryContent(
    message: AssistantChatMessage,
): String {
    if (message.role != "assistant") {
        return message.content.take(2000)
    }

    val additionalContext = buildString {
        if (message.steps.isNotEmpty()) {
            append("\n\nWhat to do now:\n")

            message.steps.forEachIndexed { index, step ->
                append("${index + 1}. $step\n")
            }
        }

        if (message.sources.isNotEmpty()) {
            append("\nAvailable context sources:\n")

            message.sources.forEach { source ->
                append("- $source\n")
            }
        }
    }.take(1500)

    val explanationLimit = 2000 - additionalContext.length

    return message.content.take(explanationLimit) +
            additionalContext
}