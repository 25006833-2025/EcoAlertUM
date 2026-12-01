package com.ecoalertum.android.alerts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoalertum.android.EcoAlertApplication
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Level
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AlertPreferencesUiState(
    val preferences: AlertPreferences,
    /** True right after Save, until the student changes something again. */
    val saved: Boolean = false,
)

/** FR2.2: edits the alert settings. Nothing is stored or subscribed until Save. */
class AlertPreferencesViewModel(
    private val store: AlertPreferencesStore,
    private val subscriber: TopicSubscriber,
) : ViewModel() {

    private val _state = MutableStateFlow(AlertPreferencesUiState(store.load()))
    val state: StateFlow<AlertPreferencesUiState> = _state.asStateFlow()

    fun toggleHazard(type: HazardType, on: Boolean) = _state.update { s ->
        val hazards = if (on) s.preferences.enabledHazards + type else s.preferences.enabledHazards - type
        s.copy(preferences = s.preferences.copy(enabledHazards = hazards), saved = false)
    }

    fun setMinLevel(level: Level) = _state.update { s ->
        s.copy(preferences = s.preferences.copy(minLevel = level), saved = false)
    }

    fun save() {
        val preferences = _state.value.preferences
        store.save(preferences)
        subscriber.apply(AlertTopics.topicsFor(preferences))
        _state.update { it.copy(saved = true) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as EcoAlertApplication).container
                AlertPreferencesViewModel(container.alertPreferencesStore, container.topicSubscriber)
            }
        }
    }
}