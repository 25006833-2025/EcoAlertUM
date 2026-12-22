package com.ecoalertum.android.home

import com.ecoalertum.android.core.data.TestData.MINUTE
import com.ecoalertum.android.core.data.TestData.NOW
import com.ecoalertum.android.core.data.firestore.FirestoreAlertRepository
import com.ecoalertum.android.core.data.firestore.FirestoreHazardRepository
import com.ecoalertum.android.core.data.firestore.Listened
import com.ecoalertum.android.core.data.freshness.InMemorySyncTimeStore
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.AlertStatus
import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.Level
import com.ecoalertum.android.core.data.model.LocalizedText
import com.ecoalertum.android.core.data.model.ReadingType
import com.ecoalertum.android.core.data.model.Source
import com.ecoalertum.android.core.data.model.SourceStatus
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.OutdatedReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * NFR1 failure test, automated part (docs/testing/nfr1-offline.md). Each test plays one failure
 * from the checklist through the real Firestore repositories and HomeViewModel, with fake
 * listener and sign-in flows instead of Firebase: what Firestore would emit -> what Home shows.
 * Virtual time drives the clock, so "wait 20 minutes" takes no real time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Nfr1ScenariosTest {

    private val scheduler = TestCoroutineScheduler()
    private val clock = { NOW + scheduler.currentTime }

    private val fetched = NOW - 5 * MINUTE
    private val rainWarning = HazardReading(
        id = "met_warning", type = ReadingType.WEATHER_WARNING, source = Source.MET, level = Level.ADVISORY,
        stationName = "Thunderstorms Warning", fetchedAt = fetched, validFrom = NOW - 60 * MINUTE, validTo = NOW + 6 * 60 * MINUTE,
    )
    private val river = HazardReading(
        id = "river", type = ReadingType.FLOOD_LEVEL, source = Source.INFOBANJIR, level = Level.NORMAL,
        stationName = "Sg. Klang di Bukit Putra (F2)", stationDistanceKm = 1.2, value = 24.5, fetchedAt = fetched,
    )
    private val air = HazardReading(
        id = "air", type = ReadingType.AIR_QUALITY, source = Source.DOE, level = Level.NORMAL, value = 48.0, fetchedAt = fetched,
    )
    private val floodAlert = Alert(
        id = "alert_001", hazardType = ReadingType.FLOOD_LEVEL, level = Level.WARNING,
        title = LocalizedText(en = "River level high near UM"), status = AlertStatus.ACTIVE,
        issuedAt = NOW - 30 * MINUTE, expiresAt = NOW + 10 * MINUTE,
    )
    private val statuses = Source.entries.map { SourceStatus(it, ok = true, lastSuccessAt = fetched) }

    private val signedIn = MutableStateFlow(true)
    private val readingsFlow = MutableStateFlow(Listened(listOf(rainWarning, river, air)))
    private val statusFlow = MutableStateFlow(Listened(statuses))
    private val alertsFlow = MutableStateFlow(Listened(listOf(floodAlert)))

    private val hazards = FirestoreHazardRepository(readingsFlow, statusFlow, signedIn, nowMillis = clock)
    private val alerts = FirestoreAlertRepository(alertsFlow, signedIn, InMemorySyncTimeStore(), nowMillis = clock)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.(HomeViewModel) -> Unit) = runTest(UnconfinedTestDispatcher(scheduler)) {
        val viewModel = HomeViewModel(hazards, alerts, nowMillis = clock, language = "en")
        backgroundScope.launch { viewModel.uiState.collect {} }
        body(viewModel)
    }

    private val HomeViewModel.content get() = uiState.value as HomeUiState.Content

    /** The phone loses its connection: Firestore re-serves the same documents from the cache. */
    private fun goOffline() {
        readingsFlow.value = readingsFlow.value.copy(fromCache = true)
        statusFlow.value = statusFlow.value.copy(fromCache = true)
        alertsFlow.value = alertsFlow.value.copy(fromCache = true)
    }

    // Case 1: airplane mode with cached data ------------------------------------------------------

    @Test
    fun case1_airplaneModeKeepsTheSavedDataLabelledOutdated() = test { vm ->
        val online = vm.content
        assertFalse(online.isOutdated)
        assertEquals(HeroUiModel.Kind.ALERT, online.hero.kind)

        goOffline()

        val offline = vm.content
        assertTrue(offline.isOutdated)
        assertEquals(OutdatedReason.Offline, offline.bannerReason)
        assertTrue(offline.hero.isOutdated)
        // Same data as before, every card marked, with when it was last confirmed.
        assertEquals(24.5, (offline.flood as CardState.Ready).data.waterLevelMetres!!, 0.0)
        listOf(offline.weather, offline.flood, offline.air).forEach { assertTrue((it as CardState.Ready).isOutdated) }
        assertEquals(fetched, offline.savedAt)
    }

    @Test
    fun case1_backOnlineClearsTheLabels() = test { vm ->
        goOffline()
        assertTrue(vm.content.isOutdated)

        readingsFlow.value = readingsFlow.value.copy(fromCache = false)
        statusFlow.value = statusFlow.value.copy(fromCache = false)
        alertsFlow.value = alertsFlow.value.copy(fromCache = false)

        assertFalse(vm.content.isOutdated)
        assertNull(vm.content.bannerReason)
        assertFalse(vm.content.hero.isOutdated)
    }

    @Test
    fun case1_savedAlertExpiresWhileOffline() = test { vm ->
        goOffline()
        assertEquals("alert_001", vm.content.hero.alertId)

        advanceTimeBy(10 * MINUTE + 1) // past expiresAt; the backend's change can't arrive

        assertNull(vm.content.hero.alertId)
        assertEquals(AlertStatus.EXPIRED, (alerts.observeAlerts().first { it is DataState.Success } as DataState.Success).data.single().status)
    }

    // Case 2: airplane mode on a fresh install ------------------------------------------------------

    @Test
    fun case2_freshInstallOfflineShowsTheErrorScreenAndNoFalseNoAlerts() = test { vm ->
        readingsFlow.value = Listened(emptyList(), fromCache = true)
        statusFlow.value = Listened(emptyList(), fromCache = true)
        alertsFlow.value = Listened(emptyList(), fromCache = true)

        assertEquals(HomeUiState.Error, vm.uiState.value)
        val alertState = alerts.observeAlerts().first { it !is DataState.Loading } as DataState.Error
        assertEquals(ErrorReason.NO_DATA_OFFLINE, alertState.reason) // not "No alerts yet"
    }

    // Case 3: ingestion stopped (online, but nothing new arrives) ------------------------------------

    @Test
    fun case3_metGoesStaleFirstAndIsNamedOnTheBanner() = test { vm ->
        advanceTimeBy(12 * MINUTE) // MET data now 17 min old, limit 15; others 17 of 45

        val state = vm.content
        assertTrue(state.isOutdated)
        assertTrue((state.weather as CardState.Ready).isOutdated)
        assertFalse((state.flood as CardState.Ready).isOutdated)
        assertEquals(
            OutdatedReason.SourcesDown(listOf(OutdatedReason.SourceDown(Source.MET, fetched))),
            state.bannerReason,
        )
    }

    @Test
    fun case3_afterFortyFiveMinutesEverySourceIsListed() = test { vm ->
        advanceTimeBy(42 * MINUTE) // 47 min old: past every limit

        val down = vm.content.bannerReason as OutdatedReason.SourcesDown
        assertEquals(listOf(Source.MET, Source.DOE, Source.INFOBANJIR), down.sources.map { it.source })
    }

    @Test
    fun case3_ingestionResumingClearsTheLabels() = test { vm ->
        advanceTimeBy(42 * MINUTE)
        assertTrue(vm.content.isOutdated)

        val now = clock()
        readingsFlow.value = Listened(listOf(rainWarning, river, air).map { it.copy(fetchedAt = now) })

        assertFalse(vm.content.isOutdated)
        assertNull(vm.content.bannerReason)
    }

    @Test
    fun case3_alertsExpireEvenIfTheExpireJobStopped() = test { vm ->
        // Online, but expireAlerts hasn't run: the document still says "active".
        advanceTimeBy(10 * MINUTE + 1)

        assertNull(vm.content.hero.alertId)
    }

    // Case 5: signed out ------------------------------------------------------------------------------

    @Test
    fun case5_signedOutShowsTheSignInPromptNotData() = test { vm ->
        signedIn.value = false

        assertEquals(HomeUiState.NotSignedIn, vm.uiState.value)
        val states = mutableListOf<DataState<List<Alert>>>()
        backgroundScope.launch { alerts.observeAlerts().toList(states) }
        assertEquals(ErrorReason.NOT_SIGNED_IN, (states.last() as DataState.Error).reason)
    }
}
