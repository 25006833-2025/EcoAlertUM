package com.ecoalertum.android.core.data.fake

import com.ecoalertum.android.core.data.freshness.AlertState
import com.ecoalertum.android.core.data.freshness.expiryTicks
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.repository.AlertRepository
import com.ecoalertum.android.core.data.repository.DataState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [AlertRepository] backed by mock alerts. Call [simulateError] to see the error state. */
class FakeAlertRepository(
    alerts: List<Alert>,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val loadDelayMillis: Long = 0L,
) : AlertRepository {

    private data class State(val alerts: List<Alert>, val errorMessage: String? = null)

    private val state = MutableStateFlow(State(alerts))

    /** Pretends the last read failed: the alerts are then shown as outdated. Pass null to clear. */
    fun simulateError(message: String?) {
        state.update { it.copy(errorMessage = message) }
    }

    @OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest
    override fun observeAlerts(type: HazardType?): Flow<DataState<List<Alert>>> = flow {
        emit(DataState.Loading)
        if (loadDelayMillis > 0) delay(loadDelayMillis)
        emitAll(state.flatMapLatest { s -> expiryTicks(s.alerts, nowMillis).map { now -> s.toDataState(type, now) } })
    }

    // Same rules as the Firestore repository, including local expiry. The fake list counts as just synced.
    private fun State.toDataState(type: HazardType?, now: Long): DataState<List<Alert>> =
        AlertState.of(type, alerts, lastSyncedAt = now, errorMessage = errorMessage, nowMillis = now)
}
