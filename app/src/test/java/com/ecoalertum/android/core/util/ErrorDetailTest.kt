package com.ecoalertum.android.core.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorDetailTest {

    @Test
    fun showsTheExceptionChainUpToThreeLevels() {
        val error = IllegalStateException(
            "outer",
            RuntimeException("middle", java.io.IOException("inner", Exception("hidden"))),
        )
        assertEquals(
            "IllegalStateException: outer ← RuntimeException: middle ← IOException: inner",
            error.errorDetail(),
        )
    }

    @Test
    fun exceptionWithoutMessageShowsOnlyItsName() {
        assertEquals("IllegalStateException", IllegalStateException().errorDetail())
    }
}
