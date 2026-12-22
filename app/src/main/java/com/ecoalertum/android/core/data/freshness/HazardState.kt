package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.Source
import com.ecoalertum.android.core.data.model.SourceStatus
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.OutdatedReason

/** Builds the [DataState] for one hazard. Shared by the fake and Firestore repositories so both follow one rule. */
object HazardState {

    /**
     * NFR1 rules:
     * - any readings -> [DataState.Success]. `isOutdated` is true when they came from the offline
     *   cache ([fromCache]), the read failed ([errorMessage]), or any reading is past its source's
     *   FreshnessPolicy limit. `lastUpdated` is the oldest reading's time. `outdatedReason` is
     *   [OutdatedReason.Offline] for the first two, else the sources past their limit (F4).
     * - no readings -> [DataState.Error] when the read failed or the phone is offline with nothing
     *   saved; an empty [DataState.Success] when the server says there are none.
     * - not signed in -> always [DataState.Error] with [ErrorReason.NOT_SIGNED_IN].
     */
    fun of(
        type: HazardType,
        readings: List<HazardReading>,
        statusOf: (Source) -> SourceStatus?,
        policy: FreshnessPolicy,
        nowMillis: Long,
        errorMessage: String? = null,
        errorReason: ErrorReason = ErrorReason.READ_FAILED,
        fromCache: Boolean = false,
    ): DataState<List<HazardReading>> {
        val matching = readings.filter { it.type.hazardType == type }
        val lastUpdatedTimes = matching.map { Freshness.lastUpdatedOf(it, statusOf(it.source)) }
        val lastUpdated = lastUpdatedTimes.filterNotNull().minOrNull()

        if (errorMessage != null && (errorReason == ErrorReason.NOT_SIGNED_IN || matching.isEmpty())) {
            return DataState.Error(errorMessage, matching.ifEmpty { null }, lastUpdated, errorReason)
        }
        if (matching.isEmpty()) {
            return if (fromCache) noDataOffline() else DataState.Success(matching, isOutdated = false, lastUpdated = null)
        }

        val pastLimit = matching.indices.filter { i -> policy.isOutdated(matching[i].source, lastUpdatedTimes[i], nowMillis) }
        val reason = when {
            fromCache || errorMessage != null -> OutdatedReason.Offline
            pastLimit.isNotEmpty() -> OutdatedReason.SourcesDown(
                pastLimit.groupBy({ matching[it].source }, { lastUpdatedTimes[it] })
                    .map { (source, times) -> OutdatedReason.SourceDown(source, times.filterNotNull().minOrNull()) }
                    .sortedBy { it.source.ordinal },
            )
            else -> null
        }
        return DataState.Success(matching, isOutdated = reason != null, lastUpdated, reason)
    }

    fun <T> notSignedIn(): DataState<T> = DataState.Error("Not signed in", reason = ErrorReason.NOT_SIGNED_IN)

    fun <T> noDataOffline(): DataState<T> = DataState.Error("No saved data while offline", reason = ErrorReason.NO_DATA_OFFLINE)
}
