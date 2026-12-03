package com.ecoalertum.android.assistant

data class AssistantChatMessage(
    val role: String,
    val content: String,
    val status: String = "ok",
    val steps: List<String> = emptyList(),
    val sources: List<String> = emptyList(),
    val generatedBy: String = "",
)