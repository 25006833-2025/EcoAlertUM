package com.ecoalertum.android.learn.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoalertum.android.EcoAlertApplication
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** My progress & badges page (FR5.3). */
class ProgressViewModel(
    repository: ProgressRepository,
) : ViewModel() {

    val uiState: StateFlow<LearnProgress> =
        repository.progress.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repository.current())

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as EcoAlertApplication).container
                ProgressViewModel(container.progressRepository)
            }
        }
    }
}
