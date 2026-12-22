package com.ecoalertum.android.core.data.repository

import com.ecoalertum.android.core.data.model.Source

/** What a screen gets from a repository. Times are epoch milliseconds. */
sealed interface DataState<out T> {

    /** Nothing to show yet, not even saved data. */
    data object Loading : DataState<Nothing>

    /**
     * Data to show. [isOutdated] is true when it may not be current (NFR1): it came from the phone's
     * offline cache, a read failed after it was loaded, or a source is past its FreshnessPolicy limit.
     * The data is still shown with an "Outdated · last updated <time>" label; [lastUpdated] is that time.
     * [outdatedReason] says why, when known, so Home can say "You're offline" or name the source.
     */
    data class Success<out T>(
        val data: T,
        val isOutdated: Boolean,
        val lastUpdated: Long?,
        val outdatedReason: OutdatedReason? = null,
    ) : DataState<T>

    /**
     * Nothing to show: no data at all, or the user is not signed in ([reason] says which).
     * [cachedData] is a saved copy, if one is still in memory (e.g. the session ended while reading).
     */
    data class Error<out T>(
        val message: String,
        val cachedData: T? = null,
        val lastUpdated: Long? = null,
        val reason: ErrorReason = ErrorReason.READ_FAILED,
    ) : DataState<T>
}

/** Why a [DataState.Error] happened, so screens can show the right message. */
enum class ErrorReason {
    /** The read failed and nothing is saved on the phone. */
    READ_FAILED,

    /** Offline and nothing saved yet (e.g. first launch in airplane mode). */
    NO_DATA_OFFLINE,

    /** No signed-in user, or Firestore refused the read: the screen offers "Sign in". */
    NOT_SIGNED_IN,
}

/** Why a [DataState.Success] is outdated (F4). */
sealed interface OutdatedReason {

    /** The phone can't reach the server: data came from the offline cache, or the refresh failed. */
    data object Offline : OutdatedReason

    /**
     * The phone is online, but these sources are past their FreshnessPolicy limit: the source or our
     * ingestion has stopped updating. Each has the last time its data was confirmed, if known.
     */
    data class SourcesDown(val sources: List<SourceDown>) : OutdatedReason

    data class SourceDown(val source: Source, val since: Long?)
}
