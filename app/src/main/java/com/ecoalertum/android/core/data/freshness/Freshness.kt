package com.ecoalertum.android.core.data.freshness

import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.SourceStatus

/** Pure "is this data too old?" rules. All times are epoch milliseconds. */
object Freshness {

    /** True when [lastUpdatedMillis] is missing or more than [maxAgeMillis] before [nowMillis]. */
    fun isOutdated(lastUpdatedMillis: Long?, maxAgeMillis: Long, nowMillis: Long): Boolean =
        lastUpdatedMillis == null || nowMillis - lastUpdatedMillis > maxAgeMillis

    /**
     * When the app last knew [reading] was current: the later of the reading's `fetchedAt` and its
     * source's `lastSuccessAt`. The backend now refreshes `fetchedAt` on every successful fetch
     * ("last confirmed by the source"); `lastSuccessAt` still covers readings saved before that change.
     * Returns null when neither time is known.
     */
    fun lastUpdatedOf(reading: HazardReading, status: SourceStatus?): Long? =
        listOfNotNull(reading.fetchedAt.takeIf { it > 0 }, status?.lastSuccessAt).maxOrNull()
}
