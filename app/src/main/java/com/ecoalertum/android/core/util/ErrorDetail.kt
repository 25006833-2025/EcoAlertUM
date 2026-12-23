package com.ecoalertum.android.core.util

import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.functions.FirebaseFunctionsException

private const val MAX_DETAIL_CAUSES = 3

/**
 * The real error behind a friendly message, for testers' screenshots (debug and userTest builds,
 * see BuildConfig.SHOW_ERROR_DETAILS): the Firebase code if there is one, then the exception chain.
 *
 * Examples:
 * - "ERROR_OPERATION_NOT_ALLOWED | FirebaseAuthException: ..."
 * - "functions/NOT_FOUND | FirebaseFunctionsException: NOT_FOUND"
 * - "FirebaseNetworkException: A network error ... ← UnknownHostException: Unable to resolve host ..."
 */
fun Throwable.errorDetail(): String {
    val code = when (this) {
        is FirebaseAuthException -> errorCode
        is FirebaseFunctionsException -> "functions/${code.name}"
        else -> null
    }
    val chain = generateSequence(this) { it.cause }
        .take(MAX_DETAIL_CAUSES)
        .joinToString(" ← ") { e -> listOfNotNull(e.javaClass.simpleName, e.message).joinToString(": ") }
    return listOfNotNull(code, chain).joinToString(" | ")
}
