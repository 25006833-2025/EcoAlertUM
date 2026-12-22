package com.ecoalertum.android.core.data.firestore

import com.ecoalertum.android.core.data.TestData.MINUTE
import com.ecoalertum.android.core.data.TestData.NOW
import com.ecoalertum.android.core.data.freshness.InMemorySyncTimeStore
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.AlertStatus
import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.ReadingType
import com.ecoalertum.android.core.data.model.Source
import com.ecoalertum.android.core.data.model.SourceStatus
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Firestore repositories driven by fake listener and sign-in flows, so the NFR1 rules are
 * tested without Firebase: cache vs server, sign-in, and listener errors.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirestoreRepositoriesTest {

    private val river = HazardReading(
        id = "river", type = ReadingType.FLOOD_LEVEL, source = Source.INFOBANJIR, fetchedAt = NOW - 10 * MINUTE,
    )
    private val alert = Alert(id = "a1", hazardType = ReadingType.FLOOD_LEVEL, issuedAt = NOW - 20 * MINUTE)

    private val signedIn = MutableStateFlow(true)
    private val readings = MutableStateFlow(Listened(listOf(river), fromCache = false))
    private val statuses = MutableStateFlow(Listened<SourceStatus>(emptyList()))
    private val alerts = MutableStateFlow(Listened(listOf(alert), fromCache = false))

    private val hazardRepository = FirestoreHazardRepository(readings, statuses, signedIn, nowMillis = { NOW })

    /** Collects every state into a list while the test runs. */
    private fun <T> TestScope.collect(flow: Flow<DataState<T>>): List<DataState<T>> {
        val states = mutableListOf<DataState<T>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { flow.toList(states) }
        return states
    }

    // --- Hazard readings ---------------------------------------------------------------------

    @Test
    fun serverReadingsAreFresh() = runTest {
        val states = collect(hazardRepository.observeReadings(HazardType.FLOOD))

        assertEquals(DataState.Loading, states.first())
        val success = states.last() as DataState.Success
        assertFalse(success.isOutdated)
        assertEquals(NOW - 10 * MINUTE, success.lastUpdated)
    }

    @Test
    fun cachedReadingsAreOutdatedUntilTheServerAnswers() = runTest {
        readings.value = Listened(listOf(river), fromCache = true)
        val states = collect(hazardRepository.observeReadings(HazardType.FLOOD))

        assertTrue((states.last() as DataState.Success).isOutdated)

        readings.value = Listened(listOf(river), fromCache = false)
        assertFalse((states.last() as DataState.Success).isOutdated)
    }

    @Test
    fun freshInstallOfflineIsNoDataOffline() = runTest {
        readings.value = Listened(emptyList(), fromCache = true)
        val states = collect(hazardRepository.observeReadings(HazardType.FLOOD))

        assertEquals(ErrorReason.NO_DATA_OFFLINE, (states.last() as DataState.Error).reason)
    }

    @Test
    fun listenerErrorAfterDataKeepsTheReadingsAsOutdated() = runTest {
        val states = collect(hazardRepository.observeReadings(HazardType.FLOOD))
        readings.value = Listened(listOf(river), ListenError(ErrorReason.READ_FAILED, "UNAVAILABLE"))

        val success = states.last() as DataState.Success
        assertTrue(success.isOutdated)
        assertEquals(listOf(river), success.data)
    }

    @Test
    fun notSignedInNeverOpensAListener() = runTest {
        signedIn.value = false
        val failing: Flow<Listened<HazardReading>> = flow { error("must not listen while signed out") }
        val repository = FirestoreHazardRepository(failing, statuses, signedIn, nowMillis = { NOW })

        val states = collect(repository.observeReadings(HazardType.FLOOD))

        assertEquals(ErrorReason.NOT_SIGNED_IN, (states.last() as DataState.Error).reason)
    }

    @Test
    fun signingOutAndInAgainSwitchesBetweenErrorAndData() = runTest {
        val states = collect(hazardRepository.observeReadings(HazardType.FLOOD))
        assertTrue(states.last() is DataState.Success)

        signedIn.value = false
        assertEquals(ErrorReason.NOT_SIGNED_IN, (states.last() as DataState.Error).reason)

        signedIn.value = true
        assertTrue(states.last() is DataState.Success)
    }

    @Test
    fun permissionDeniedIsReportedAsNotSignedIn() = runTest {
        val states = collect(hazardRepository.observeReadings(HazardType.FLOOD))
        readings.value = Listened(listOf(river), ListenError(ErrorReason.NOT_SIGNED_IN, "PERMISSION_DENIED"))

        assertEquals(ErrorReason.NOT_SIGNED_IN, (states.last() as DataState.Error).reason)
    }

    // --- Alerts ------------------------------------------------------------------------------

    @Test
    fun cachedAlertsShowTheLastServerSyncTime() = runTest {
        var now = NOW - 30 * MINUTE
        val repository = FirestoreAlertRepository(alerts, signedIn, InMemorySyncTimeStore(), nowMillis = { now })
        val states = collect(repository.observeAlerts())

        val fresh = states.last() as DataState.Success
        assertFalse(fresh.isOutdated)
        assertEquals(NOW - 30 * MINUTE, fresh.lastUpdated)

        // 30 minutes later the phone goes offline: same alerts, now from the cache.
        now = NOW
        alerts.value = Listened(listOf(alert), fromCache = true)
        val cached = states.last() as DataState.Success
        assertTrue(cached.isOutdated)
        assertEquals(NOW - 30 * MINUTE, cached.lastUpdated)
    }

    @Test
    fun syncTimeSurvivesARestart() = runTest {
        val store = InMemorySyncTimeStore().apply { markSynced("alerts", NOW - 90 * MINUTE) }
        alerts.value = Listened(listOf(alert), fromCache = true)
        val repository = FirestoreAlertRepository(alerts, signedIn, store, nowMillis = { NOW })

        val cached = collect(repository.observeAlerts()).last() as DataState.Success
        assertTrue(cached.isOutdated)
        assertEquals(NOW - 90 * MINUTE, cached.lastUpdated)
    }

    @Test
    fun alertsOnAFreshInstallOfflineAreNoDataOffline() = runTest {
        alerts.value = Listened(emptyList(), fromCache = true)
        val repository = FirestoreAlertRepository(alerts, signedIn, InMemorySyncTimeStore(), nowMillis = { NOW })

        val error = collect(repository.observeAlerts()).last() as DataState.Error
        assertEquals(ErrorReason.NO_DATA_OFFLINE, error.reason)
    }

    @Test
    fun alertsWhenNotSignedIn() = runTest {
        signedIn.value = false
        val repository = FirestoreAlertRepository(alerts, signedIn, InMemorySyncTimeStore(), nowMillis = { NOW })

        val error = collect(repository.observeAlerts()).last() as DataState.Error
        assertEquals(ErrorReason.NOT_SIGNED_IN, error.reason)
    }

    @Test
    fun cachedAlertPastItsEndTimeIsShownAsExpired() = runTest {
        // Offline: the backend expired it, but the phone only has the old "active" copy.
        alerts.value = Listened(listOf(alert.copy(expiresAt = NOW - MINUTE)), fromCache = true)
        val repository = FirestoreAlertRepository(alerts, signedIn, InMemorySyncTimeStore(), nowMillis = { NOW })

        val cached = collect(repository.observeAlerts()).last() as DataState.Success
        assertEquals(AlertStatus.EXPIRED, cached.data.single().status)
        assertTrue(cached.isOutdated)
    }

    @Test
    fun openScreenMovesTheAlertToExpiredWhenItsTimeComes() = runTest {
        alerts.value = Listened(listOf(alert.copy(expiresAt = NOW + 10 * MINUTE)), fromCache = true)
        val repository = FirestoreAlertRepository(
            alerts, signedIn, InMemorySyncTimeStore(), nowMillis = { NOW + testScheduler.currentTime },
        )
        val states = collect(repository.observeAlerts())

        assertEquals(AlertStatus.ACTIVE, (states.last() as DataState.Success).data.single().status)
        advanceTimeBy(10 * MINUTE + 1)
        assertEquals(AlertStatus.EXPIRED, (states.last() as DataState.Success).data.single().status)
    }
}
