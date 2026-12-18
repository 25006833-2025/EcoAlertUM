package com.ecoalertum.android

import android.app.Application
import android.content.pm.ApplicationInfo
import com.ecoalertum.android.core.data.AppContainer
import com.ecoalertum.android.core.data.FirebaseSetup

/** Creates the [AppContainer] once for the whole app. Access it with `(application as EcoAlertApplication).container`. */
class EcoAlertApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Offline cache always; debug builds talk to the local emulators (Auth, Firestore, Functions).
        FirebaseSetup.configure(useEmulators = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        container = AppContainer(this)
        container.syncAlertTopics() // FR2.2: keep topic subscriptions in line with the saved settings
        container.startLearnSync() // Module 5: quiz progress follows the signed-in account
    }
}
