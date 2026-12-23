package com.ecoalertum.android

import android.app.Application
import com.ecoalertum.android.core.data.AppContainer
import com.ecoalertum.android.core.data.FirebaseSetup

/** Creates the [AppContainer] once for the whole app. Access it with `(application as EcoAlertApplication).container`. */
class EcoAlertApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Offline cache always; only debug builds talk to the local emulators (Auth, Firestore, Functions).
        // The userTest and release builds set USE_FIREBASE_EMULATORS=false and use the real project.
        FirebaseSetup.configure(useEmulators = BuildConfig.USE_FIREBASE_EMULATORS)
        container = AppContainer(this)
        container.syncAlertTopics() // FR2.2: keep topic subscriptions in line with the saved settings
        container.startLearnSync() // Module 5: quiz progress follows the signed-in account
    }
}
