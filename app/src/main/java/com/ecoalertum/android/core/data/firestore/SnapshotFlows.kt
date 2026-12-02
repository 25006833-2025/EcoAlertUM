package com.ecoalertum.android.core.data.firestore

import com.ecoalertum.android.core.data.repository.ErrorReason
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Why a listener stopped. */
internal data class ListenError(val reason: ErrorReason, val message: String)

/**
 * Latest documents of a live query. [fromCache] is true when Firestore served them from the phone's
 * offline cache instead of the server. After an error, [items] is the last good list (or null).
 */
internal data class Listened<T>(
    val items: List<T>?,
    val error: ListenError? = null,
    val fromCache: Boolean = false,
)

/**
 * Listens to [this] query while the flow is collected. Firestore serves its offline cache first,
 * so saved data arrives quickly even without a connection (NFR1). Metadata changes are included,
 * so a switch between cache and server is reported even when the documents are the same.
 * A listener stops after an error; collecting again (e.g. Retry on Home) starts a new one.
 */
internal fun <T> Query.listen(map: (DocumentSnapshot) -> T?): Flow<Listened<T>> = callbackFlow {
    var last: List<T>? = null
    var lastFromCache = true
    val registration = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
        when {
            error != null -> trySend(Listened(last, error.toListenError(), lastFromCache))
            snapshot != null -> {
                val items = snapshot.documents.mapNotNull(map)
                last = items
                lastFromCache = snapshot.metadata.isFromCache
                trySend(Listened(items, null, lastFromCache))
            }
        }
    }
    awaitClose { registration.remove() }
}

/** Permission errors mean the user is signed out (or not a verified UM account): firestore.rules. */
internal fun FirebaseFirestoreException.toListenError(): ListenError {
    val reason = when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        FirebaseFirestoreException.Code.UNAUTHENTICATED,
        -> ErrorReason.NOT_SIGNED_IN
        else -> ErrorReason.READ_FAILED
    }
    return ListenError(reason, message ?: code.name)
}

/** True while someone is signed in. Emits the current state first. */
internal fun FirebaseAuth.signedInFlow(): Flow<Boolean> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser != null) }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}.distinctUntilChanged()
