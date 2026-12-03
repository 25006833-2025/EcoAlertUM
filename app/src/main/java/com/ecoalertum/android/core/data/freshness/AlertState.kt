package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason

/** Builds the [DataState] for the alert list. Shared by the fake and Firestore repositories. */
object AlertState {

    /**
     * Same NFR1 rules as [HazardState]. Alerts have no source freshness limit: the backend expires
     * them. They are outdated when they come from the offline cache ([fromCache]) or the read
     * failed after they were loaded. [lastSyncedAt] is the last time the server confirmed the list.
     * "No data at all" means no alerts of any hazard, so a filter that matches nothing is still a
     * Success.
     */
    fun of(
        type: HazardType?,
        alerts: List<Alert>,
        lastSyncedAt: Long?,
        errorMessage: String? = null,
        errorReason: ErrorReason = ErrorReason.READ_FAILED,
        fromCache: Boolean = false,
    ): DataState<List<Alert>> {
        val matching = alerts
            .filter { type == null || it.hazard == type }
            .sortedByDescending { it.issuedAt }

        if (errorMessage != null && (errorReason == ErrorReason.NOT_SIGNED_IN || alerts.isEmpty())) {
            return DataState.Error(errorMessage, matching.ifEmpty { null }, lastSyncedAt, errorReason)
        }
        // An empty cache is not "no alerts": we just don't know yet.
        if (alerts.isEmpty() && fromCache) return HazardState.noDataOffline()

        return DataState.Success(matching, isOutdated = fromCache || errorMessage != null, lastUpdated = lastSyncedAt)
    }
}
