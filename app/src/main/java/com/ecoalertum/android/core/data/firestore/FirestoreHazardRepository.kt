package com.ecoalertum.android.core.data.firestore

import com.ecoalertum.android.core.data.freshness.FreshnessPolicy
import com.ecoalertum.android.core.data.freshness.HazardState
import com.ecoalertum.android.core.data.model.HazardReading
import com.ecoalertum.android.core.data.model.HazardType
import com.ecoalertum.android.core.data.model.SourceStatus
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.data.repository.ErrorReason
import com.ecoalertum.android.core.data.repository.HazardRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart

/**
 * Live readings from `hazardReadings`, with `sourceStatus` for freshness (docs/data-models.md).
 * Both collections are small (latest-only), so each is one listener. Freshness is re-checked every
 * [recheckMillis] because data becomes outdated with time even when nothing in Firestore changes.
 * Nothing is read while nobody is signed in (firestore.rules); the screens then offer "Sign in".
 *
 * The Firestore and Auth flows are constructor parameters so tests can drive them with fakes.
 */
class FirestoreHazardRepository internal constructor(
    private val readings: Flow<Listened<HazardReading>>,
    private val statuses: Flow<Listened<SourceStatus>>,
    private val signedIn: Flow<Boolean>,
    private val freshnessPolicy: FreshnessPolicy = FreshnessPolicy(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val recheckMillis: Long = 60_000L,
) : HazardRepository {

    constructor(
        db: FirebaseFirestore = FirebaseFirestore.getInstance(),
        auth: FirebaseAuth = FirebaseAuth.getInstance(),
    ) : this(
        readings = db.collection(READINGS).listen { FirestoreMappers.toReading(it.id, it.data.orEmpty()) },
        statuses = db.collection(SOURCE_STATUS).listen { FirestoreMappers.toSourceStatus(it.id, it.data.orEmpty()) },
        signedIn = auth.signedInFlow(),
    )

    @OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest
    override fun observeReadings(type: HazardType): Flow<DataState<List<HazardReading>>> =
        signedIn
            .distinctUntilChanged()
            .flatMapLatest { isSignedIn ->
                if (!isSignedIn) flowOf(HazardState.notSignedIn()) else live(type).onStart { emit(DataState.Loading) }
            }
            .onStart { emit(DataState.Loading) }
            .distinctUntilChanged()

    private fun live(type: HazardType): Flow<DataState<List<HazardReading>>> =
        combine(readings, statuses, ticker()) { r, s, _ ->
            // Source status only refines freshness; if it can't be read, readings fall back to fetchedAt.
            val bySource = s.items.orEmpty().associateBy { it.source }
            HazardState.of(
                type = type,
                readings = r.items.orEmpty(),
                statusOf = bySource::get,
                policy = freshnessPolicy,
                nowMillis = nowMillis(),
                errorMessage = r.error?.message,
                errorReason = r.error?.reason ?: ErrorReason.READ_FAILED,
                fromCache = r.fromCache,
            )
        }

    private fun ticker(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(recheckMillis)
        }
    }

    private companion object {
        const val READINGS = "hazardReadings"
        const val SOURCE_STATUS = "sourceStatus"
    }
}
