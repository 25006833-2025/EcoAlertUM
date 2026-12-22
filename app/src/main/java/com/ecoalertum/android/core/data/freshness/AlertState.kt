package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.AlertStatus
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.OutdatedReason
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Builds the [DataState] for the alert list. Shared by the fake and Firestore repositories. */
object AlertState {

    /**
     * Same NFR1 rules as [HazardState]. Alerts have no source freshness limit: the backend expires
     * them. They are outdated when they come from the offline cache ([fromCache]) or the read
     * failed after they were loaded. [lastSyncedAt] is the last time the server confirmed the list.
     * "No data at all" means no alerts of any hazard, so a filter that matches nothing is still a
     * Success.
     *
     * With [nowMillis], an `active` alert whose `expiresAt` has passed is shown as `expired` (see
     * [expireLocally]). Repositories always pass it; null skips the check.
     */
    fun of(
        type: HazardType?,
        alerts: List<Alert>,
        lastSyncedAt: Long?,
        errorMessage: String? = null,
        errorReason: ErrorReason = ErrorReason.READ_FAILED,
        fromCache: Boolean = false,
        nowMillis: Long? = null,
    ): DataState<List<Alert>> {
        val matching = (if (nowMillis == null) alerts else expireLocally(alerts, nowMillis))
            .filter { type == null || it.hazard == type }
            .sortedByDescending { it.issuedAt }

        if (errorMessage != null && (errorReason == ErrorReason.NOT_SIGNED_IN || alerts.isEmpty())) {
            return DataState.Error(errorMessage, matching.ifEmpty { null }, lastSyncedAt, errorReason)
        }
        // An empty cache is not "no alerts": we just don't know yet.
        if (alerts.isEmpty() && fromCache) return HazardState.noDataOffline()

        val outdated = fromCache || errorMessage != null
        return DataState.Success(
            matching,
            isOutdated = outdated,
            lastUpdated = lastSyncedAt,
            outdatedReason = OutdatedReason.Offline.takeIf { outdated },
        )
    }

    /**
     * NFR1: the backend's `expireAlerts` job sets `status = expired`, but a phone that is offline
     * never receives that change, so its saved copy would stay `active` forever. Apply the same rule
     * here: `active` with `expiresAt` at or before [nowMillis] becomes `expired`. `expiresAt = 0`
     * means no end time.
     */
    fun expireLocally(alerts: List<Alert>, nowMillis: Long): List<Alert> = alerts.map {
        if (it.status == AlertStatus.ACTIVE && it.expiresAt in 1..nowMillis) it.copy(status = AlertStatus.EXPIRED) else it
    }

    /** When the next `active` alert expires, so a screen left open can update then. Null if none will. */
    fun nextExpiry(alerts: List<Alert>, nowMillis: Long): Long? = alerts
        .filter { it.status == AlertStatus.ACTIVE && it.expiresAt > nowMillis }
        .minOfOrNull { it.expiresAt }
}

/**
 * The times at which [alerts] should be re-checked: now, then each time an `active` alert reaches
 * its `expiresAt`. Lets a screen left open offline move an alert to "past" on time, without
 * waiting for a new snapshot. Each step moves forward to at least the next expiry, so it ends.
 */
internal fun expiryTicks(alerts: List<Alert>, nowMillis: () -> Long): Flow<Long> = flow {
    var now = nowMillis()
    while (true) {
        emit(now)
        val next = AlertState.nextExpiry(alerts, now) ?: break
        delay(next - now)
        now = maxOf(nowMillis(), next)
    }
}
