package com.ecoalertum.android.assistant

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ecoalertum.android.BuildConfig
import com.ecoalertum.android.core.util.errorDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AssistantUiState(
    val messages: List<AssistantChatMessage> = emptyList(),
    val input: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    /** The real error code under the friendly message (debug and userTest builds only). */
    val errorDetail: String? = null,
    val alertId: String? = null,
    val language: String = "en",
)

class AssistantViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AssistantRepository =
        AssistantRepository(),
    private val mockRepository: MockAssistantRepository =
        MockAssistantRepository(),
) : AndroidViewModel(application) {

    private val _uiState =
        MutableStateFlow(AssistantUiState())

    val uiState = _uiState.asStateFlow()

    private var requestJob: Job? = null

    fun initialize(
        alertId: String?,
        language: String,
    ) {
        val normalizedAlertId =
            alertId?.takeIf { it.isNotBlank() }

        if (_uiState.value.alertId != normalizedAlertId) {
            requestJob?.cancel()

            _uiState.value = AssistantUiState(
                alertId = normalizedAlertId,
                language = language,
            )
        } else {
            _uiState.value = _uiState.value.copy(
                language = language,
            )
        }
    }

    fun updateInput(input: String) {
        _uiState.value = _uiState.value.copy(
            input = input.take(1000),
            error = null,
        )
    }

    fun sendMessage(
        message: String = _uiState.value.input,
    ) {
        val current = _uiState.value
        val question = message.trim()

        if (
            question.isBlank() ||
            question.length > 1000 ||
            current.isLoading
        ) {
            return
        }

        val history = current.messages
            .filter {
                it.role == "user" || it.status == "ok"
            }
            .takeLast(10)

        val userMessage = AssistantChatMessage(
            role = "user",
            content = question,
        )

        _uiState.value = current.copy(
            messages = current.messages + userMessage,
            input = "",
            isLoading = true,
            error = null,
            errorDetail = null,
        )

        requestJob = viewModelScope.launch {
            try {
                val response =
                    if (
                        BuildConfig.DEBUG &&
                        BuildConfig.USE_MOCK_AI
                    ) {
                        mockRepository.chat(
                            message = question,
                            language = current.language,
                            alertId = current.alertId,
                        )
                    } else {
                        repository.chat(
                            message = question,
                            language = current.language,
                            alertId = current.alertId,
                            history = history,
                        )
                    }

                val assistantMessage = AssistantChatMessage(
                    role = "assistant",
                    content = response.explanation,
                    status = response.status,
                    steps = response.steps,
                    sources = response.sources,
                    generatedBy = response.generatedBy,
                )

                _uiState.value = _uiState.value.copy(
                    messages = _uiState.value.messages +
                            assistantMessage,
                    isLoading = false,
                )

            } catch (error: CancellationException) {
                throw error

            } catch (error: Exception) {
                Log.e(
                    "EcoAlertAssistant",
                    "Chat request failed",
                    error,
                )

                _uiState.value = _uiState.value.copy(
                    messages = current.messages,
                    input = question,
                    isLoading = false,

                    error = if (current.language == "ms") {
                        "Mesej tidak dapat dihantar. " +
                                "Sila cuba lagi."
                    } else {
                        "Unable to send message. " +
                                "Please try again."
                    },
                    errorDetail = if (BuildConfig.SHOW_ERROR_DETAILS) error.errorDetail() else null,
                )
            }
        }
    }

    fun clearConversation() {
        requestJob?.cancel()

        _uiState.value = AssistantUiState(
            alertId = _uiState.value.alertId,
            language = _uiState.value.language,
        )
    }
}