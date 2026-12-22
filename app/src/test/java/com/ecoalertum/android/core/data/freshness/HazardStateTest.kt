package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.TestData.MINUTE
import com.ecoalertum.android.core.data.TestData.NOW
import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.ReadingType
import com.ecoalertum.android.core.data.model.Source
import com.ecoalertum.android.core.data.model.SourceStatus
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.OutdatedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NFR1: how readings, cache and errors become a DataState. */
class HazardStateTest {

    private fun river(fetchedAgoMinutes: Long) = HazardReading(
        id = "river",
        type = ReadingType.FLOOD_LEVEL,
        source = Source.INFOBANJIR,
        fetchedAt = NOW - fetchedAgoMinutes * MINUTE,
    )

    private fun state(
        readings: List<HazardReading>,
        status: SourceStatus? = null,
        error: String? = null,
        reason: ErrorReason = ErrorReason.READ_FAILED,
        fromCache: Boolean = false,
    ) = HazardState.of(HazardType.FLOOD, readings, { status }, FreshnessPolicy(), NOW, error, reason, fromCache)

    @Test
    fun freshServerReadingIsNotOutdated() {
        val success = state(listOf(river(fetchedAgoMinutes = 10))) as DataState.Success

        assertFalse(success.isOutdated)
        assertEquals(NOW - 10 * MINUTE, success.lastUpdated)
    }

    @Test
    fun readingPastItsSourceLimitIsOutdated() {
        // InfoBanjir limit is 45 min.
        val success = state(listOf(river(fetchedAgoMinutes = 46))) as DataState.Success

        assertTrue(success.isOutdated)
        assertEquals(NOW - 46 * MINUTE, success.lastUpdated)
    }

    @Test
    fun recentSourceSuccessKeepsAnOlderReadingFresh() {
        val status = SourceStatus(Source.INFOBANJIR, lastSuccessAt = NOW - 5 * MINUTE)
        val success = state(listOf(river(fetchedAgoMinutes = 120)), status) as DataState.Success

        assertFalse(success.isOutdated)
        assertEquals(NOW - 5 * MINUTE, success.lastUpdated)
    }

    @Test
    fun cachedReadingIsOutdatedEvenWhenRecent() {
        val success = state(listOf(river(fetchedAgoMinutes = 10)), fromCache = true) as DataState.Success

        assertTrue(success.isOutdated)
        assertEquals(NOW - 10 * MINUTE, success.lastUpdated)
    }

    @Test
    fun failedReadWithSavedReadingsIsAnOutdatedSuccess() {
        val success = state(listOf(river(fetchedAgoMinutes = 10)), error = "UNAVAILABLE") as DataState.Success

        assertTrue(success.isOutdated)
        assertEquals(listOf(river(fetchedAgoMinutes = 10)), success.data)
    }

    @Test
    fun failedReadWithNoDataIsAnError() {
        val error = state(emptyList(), error = "UNAVAILABLE") as DataState.Error

        assertEquals(ErrorReason.READ_FAILED, error.reason)
        assertNull(error.cachedData)
    }

    @Test
    fun emptyCacheIsNoDataOfflineNotAnEmptyList() {
        val error = state(emptyList(), fromCache = true) as DataState.Error

        assertEquals(ErrorReason.NO_DATA_OFFLINE, error.reason)
    }

    @Test
    fun emptyServerResultIsAnEmptySuccess() {
        val success = state(emptyList()) as DataState.Success

        assertTrue(success.data.isEmpty())
        assertFalse(success.isOutdated)
    }

    @Test
    fun notSignedInIsAnErrorEvenWithSavedReadings() {
        val error = state(listOf(river(10)), error = "PERMISSION_DENIED", reason = ErrorReason.NOT_SIGNED_IN) as DataState.Error

        assertEquals(ErrorReason.NOT_SIGNED_IN, error.reason)
        assertEquals(listOf(river(10)), error.cachedData)
    }

    @Test
    fun otherHazardsAreFilteredOut() {
        val success = HazardState.of(HazardType.HAZE, listOf(river(10)), { null }, FreshnessPolicy(), NOW) as DataState.Success

        assertTrue(success.data.isEmpty())
        assertFalse(success.isOutdated)
    }

    // --- F4: why the data is outdated -----------------------------------------------------------

    @Test
    fun cacheOrFailedRefreshIsOffline() {
        assertEquals(OutdatedReason.Offline, (state(listOf(river(10)), fromCache = true) as DataState.Success).outdatedReason)
        assertEquals(OutdatedReason.Offline, (state(listOf(river(10)), error = "UNAVAILABLE") as DataState.Success).outdatedReason)
    }

    @Test
    fun onlineButPastTheLimitNamesTheSourceAndSince() {
        val success = state(listOf(river(fetchedAgoMinutes = 120))) as DataState.Success

        assertEquals(
            OutdatedReason.SourcesDown(listOf(OutdatedReason.SourceDown(Source.INFOBANJIR, NOW - 120 * MINUTE))),
            success.outdatedReason,
        )
    }

    @Test
    fun offlineWinsOverPastTheLimit() {
        val success = state(listOf(river(fetchedAgoMinutes = 120)), fromCache = true) as DataState.Success

        assertEquals(OutdatedReason.Offline, success.outdatedReason)
    }

    @Test
    fun freshDataHasNoReason() {
        assertNull((state(listOf(river(10))) as DataState.Success).outdatedReason)
    }
}
