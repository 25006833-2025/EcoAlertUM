package com.ecoalertum.android.core.data.firestore

import com.ecoalertum.android.core.data.freshness.AlertState
import com.ecoalertum.android.core.data.freshness.HazardState
import com.ecoalertum.android.core.data.freshness.InMemorySyncTimeStore
import com.ecoalertum.android.core.data.freshness.SyncTimeStore
import com.ecoalertum.android.core.data.freshness.expiryTicks
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.repository.AlertRepository
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart

/**
 * Live alerts from `alerts`, newest first. The hazard filter runs on the phone: one hazard maps to
 * several stored types (rain = rainfall + weather_warning), and this avoids a composite index.
 * Each list confirmed by the server is recorded in [syncTimes], so alerts served from the offline
 * cache can say when they were last updated, even after a restart.
 * Alerts past `expiresAt` are shown as expired even when the backend's change hasn't arrived,
 * e.g. offline (NFR1, see [AlertState.expireLocally]).
 */
class FirestoreAlertRepository internal constructor(
    private val alerts: Flow<Listened<Alert>>,
    private val signedIn: Flow<Boolean>,
    private val syncTimes: SyncTimeStore = InMemorySyncTimeStore(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : AlertRepository {

    constructor(
        db: FirebaseFirestore = FirebaseFirestore.getInstance(),
        auth: FirebaseAuth = FirebaseAuth.getInstance(),
        syncTimes: SyncTimeStore = InMemorySyncTimeStore(),
        limit: Long = 100,
    ) : this(
        alerts = db.collection("alerts")
            .orderBy("issuedAt", Query.Direction.DESCENDING)
            .limit(limit)
            .listen { FirestoreMappers.toAlert(it.id, it.data.orEmpty()) },
        signedIn = auth.signedInFlow(),
        syncTimes = syncTimes,
    )

    @OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest
    override fun observeAlerts(type: HazardType?): Flow<DataState<List<Alert>>> =
        signedIn
            .distinctUntilChanged()
            .flatMapLatest { isSignedIn ->
                if (!isSignedIn) flowOf(HazardState.notSignedIn()) else live(type).onStart { emit(DataState.Loading) }
            }
            .onStart { emit(DataState.Loading) }
            .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest
    private fun live(type: HazardType?): Flow<DataState<List<Alert>>> = alerts
        .onEach { listened ->
            if (listened.error == null && !listened.fromCache) syncTimes.markSynced(SYNC_KEY, nowMillis())
        }
        .flatMapLatest { listened ->
            val items = listened.items.orEmpty()
            expiryTicks(items, nowMillis).map { now ->
                AlertState.of(
                    type = type,
                    alerts = items,
                    lastSyncedAt = syncTimes.lastSyncedAt(SYNC_KEY),
                    errorMessage = listened.error?.message,
                    errorReason = listened.error?.reason ?: ErrorReason.READ_FAILED,
                    fromCache = listened.fromCache,
                    nowMillis = now,
                )
            }
        }

    private companion object {
        const val SYNC_KEY = "alerts"
    }
}
