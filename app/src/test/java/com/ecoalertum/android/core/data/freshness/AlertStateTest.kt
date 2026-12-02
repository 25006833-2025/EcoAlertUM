package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.TestData.MINUTE
import com.ecoalertum.android.core.data.TestData.NOW
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.ReadingType
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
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
}
