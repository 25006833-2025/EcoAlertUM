package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.TestData.MINUTE
import com.ecoalertum.android.core.data.TestData.NOW
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.AlertStatus
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.ReadingType
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.OutdatedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NFR1: how alerts, cache and errors become a DataState. */
class AlertStateTest {

    private val flood = Alert(id = "flood", hazardType = ReadingType.FLOOD_LEVEL, issuedAt = NOW - 60 * MINUTE)
    private val haze = Alert(id = "haze", hazardType = ReadingType.AIR_QUALITY, issuedAt = NOW - 10 * MINUTE)
    private val synced = NOW - 30 * MINUTE

    @Test
    fun serverListIsFreshAndNewestFirst() {
        val success = AlertState.of(null, listOf(flood, haze), lastSyncedAt = NOW) as DataState.Success

        assertFalse(success.isOutdated)
        assertEquals(listOf("haze", "flood"), success.data.map { it.id })
        assertEquals(NOW, success.lastUpdated)
    }

    @Test
    fun cachedListIsOutdatedWithTheLastSyncTime() {
        val success = AlertState.of(null, listOf(flood), lastSyncedAt = synced, fromCache = true) as DataState.Success

        assertTrue(success.isOutdated)
        assertEquals(synced, success.lastUpdated)
    }

    @Test
    fun failedReadWithSavedAlertsIsAnOutdatedSuccess() {
        val success = AlertState.of(null, listOf(flood), synced, errorMessage = "UNAVAILABLE") as DataState.Success

        assertTrue(success.isOutdated)
        assertEquals(listOf(flood), success.data)
    }

    @Test
    fun filterWithNoMatchIsStillASuccess() {
        val success = AlertState.of(HazardType.RAIN, listOf(flood), synced, fromCache = true) as DataState.Success

        assertTrue(success.data.isEmpty())
        assertTrue(success.isOutdated)
    }

    @Test
    fun emptyCacheIsNoDataOffline() {
        val error = AlertState.of(null, emptyList(), lastSyncedAt = null, fromCache = true) as DataState.Error

        assertEquals(ErrorReason.NO_DATA_OFFLINE, error.reason)
    }

    @Test
    fun emptyServerListMeansNoAlerts() {
        val success = AlertState.of(null, emptyList(), lastSyncedAt = NOW) as DataState.Success

        assertTrue(success.data.isEmpty())
        assertFalse(success.isOutdated)
    }

    @Test
    fun failedReadWithNoDataIsAnError() {
        val error = AlertState.of(null, emptyList(), null, errorMessage = "UNAVAILABLE") as DataState.Error

        assertEquals(ErrorReason.READ_FAILED, error.reason)
        assertNull(error.cachedData)
    }

    @Test
    fun notSignedInIsAnError() {
        val error = AlertState.of(null, listOf(flood), synced, "PERMISSION_DENIED", ErrorReason.NOT_SIGNED_IN) as DataState.Error

        assertEquals(ErrorReason.NOT_SIGNED_IN, error.reason)
    }

    // --- F1: alerts past expiresAt (NFR1, offline phones never get the backend's change) ------

    private fun active(id: String, expiresAt: Long) =
        Alert(id = id, hazardType = ReadingType.FLOOD_LEVEL, issuedAt = NOW - 60 * MINUTE, expiresAt = expiresAt)

    @Test
    fun activeAlertPastExpiryIsShownAsExpired() {
        val alerts = listOf(active("past", NOW - MINUTE), active("atNow", NOW), active("future", NOW + MINUTE))

        val success = AlertState.of(null, alerts, synced, fromCache = true, nowMillis = NOW) as DataState.Success
        val status = success.data.associate { it.id to it.status }

        assertEquals(AlertStatus.EXPIRED, status["past"])
        assertEquals(AlertStatus.EXPIRED, status["atNow"])
        assertEquals(AlertStatus.ACTIVE, status["future"])
    }

    @Test
    fun alertWithNoEndTimeOrAnotherStatusIsLeftAlone() {
        val noEnd = active("noEnd", expiresAt = 0L)
        val cancelled = active("cancelled", NOW - MINUTE).copy(status = AlertStatus.CANCELLED)

        val result = AlertState.expireLocally(listOf(noEnd, cancelled), NOW)

        assertEquals(listOf(AlertStatus.ACTIVE, AlertStatus.CANCELLED), result.map { it.status })
    }

    @Test
    fun withoutAClockNothingIsExpired() {
        val success = AlertState.of(null, listOf(active("past", NOW - MINUTE)), synced) as DataState.Success

        assertEquals(AlertStatus.ACTIVE, success.data.single().status)
    }

    @Test
    fun nextExpiryIsTheEarliestFutureActiveAlert() {
        val alerts = listOf(
            active("past", NOW - MINUTE),
            active("later", NOW + 30 * MINUTE),
            active("soon", NOW + 5 * MINUTE),
            active("noEnd", 0L),
        )

        assertEquals(NOW + 5 * MINUTE, AlertState.nextExpiry(alerts, NOW))
        assertNull(AlertState.nextExpiry(listOf(active("noEnd", 0L)), NOW))
    }

    @Test
    fun savedAlertsAreOutdatedBecauseOffline() {
        val cached = AlertState.of(null, listOf(flood), synced, fromCache = true) as DataState.Success
        val fresh = AlertState.of(null, listOf(flood), NOW) as DataState.Success

        assertEquals(OutdatedReason.Offline, cached.outdatedReason)
        assertNull(fresh.outdatedReason)
    }
}
