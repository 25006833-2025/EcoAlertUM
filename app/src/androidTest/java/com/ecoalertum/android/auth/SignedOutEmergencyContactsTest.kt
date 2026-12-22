package com.ecoalertum.android.auth

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ecoalertum.android.R
import com.ecoalertum.android.core.navigation.EcoAlertNavHost
import com.ecoalertum.android.core.navigation.Routes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * NFR1: emergency contacts open without login. Starts on the login screen with nobody signed in,
 * follows the link, and checks the bundled contacts show (no network or Firestore involved).
 * Run on a device or emulator: .\gradlew.bat connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class SignedOutEmergencyContactsTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Nobody signed in, and every call fails: the test must not depend on Firebase. */
    private class SignedOutAuth : AuthRepository {
        override val currentUser: AuthUser? = null
        override fun observeUser(): Flow<AuthUser?> = flowOf(null)
        private fun <T> fail(): Result<T> = Result.failure(AuthException(AuthError.UNKNOWN))
        override suspend fun register(displayName: String, email: String, password: String) = fail<Unit>()
        override suspend fun signIn(email: String, password: String) = fail<AuthUser>()
        override suspend fun resendVerification() = fail<Unit>()
        override suspend fun refreshVerification() = fail<Boolean>()
        override suspend fun sendPasswordReset(email: String) = fail<Unit>()
        override suspend fun loadProfile() = fail<UserProfile>()
        override fun signOut() = Unit
    }

    @Test
    fun loginScreenOpensEmergencyContactsWithoutSigningIn() {
        compose.setContent {
            EcoAlertNavHost(
                navController = rememberNavController(),
                authViewModel = AuthViewModel(SignedOutAuth()),
                startDestination = Routes.LOGIN,
            )
        }
        val link = context.getString(R.string.auth_emergency_contacts)

        compose.onNodeWithText(link).performClick()

        // The bundled national emergency number is listed.
        assertTrue(compose.onAllNodesWithText("999", substring = true).fetchSemanticsNodes().isNotEmpty())

        // Back returns to the login screen (its emergency link is shown again; "Log in" appears twice there).
        compose.onNodeWithContentDescription(context.getString(R.string.nav_back)).performClick()
        compose.onNodeWithText(link).assertIsDisplayed()
    }
}
