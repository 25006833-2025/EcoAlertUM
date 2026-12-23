package com.ecoalertum.android.core.data

import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.functions.FirebaseFunctions

/**
 * The one place Firebase is configured. Called once from EcoAlertApplication.onCreate, before any
 * screen reads data: Firestore refuses settings and useEmulator() after its first read, so this
 * must not run again when an Activity is recreated (e.g. on rotation).
 */
object FirebaseSetup {

    /** 10.0.2.2 is the computer running the emulators, as seen from the Android emulator. */
    private const val EMULATOR_HOST = "10.0.2.2"
    private const val TAG = "EcoAlertFirebase"

    private var configured = false

    @Synchronized
    fun configure(useEmulators: Boolean) {
        if (configured) return
        configured = true

        // NFR1: keep the last data on the phone so screens open offline. Android enables this by
        // default; it is set here explicitly so it does not depend on the SDK default.
        val firestore = FirebaseFirestore.getInstance()
        firestore.firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
            .build()

        if (useEmulators) {
            FirebaseAuth.getInstance().useEmulator(EMULATOR_HOST, 9099)
            firestore.useEmulator(EMULATOR_HOST, 8080)
            FirebaseFunctions.getInstance().useEmulator(EMULATOR_HOST, 5001)
        }

        // Shown in Logcat at startup so a tester can see which backend the APK uses.
        val projectId = FirebaseApp.getInstance().options.projectId
        if (useEmulators) {
            Log.i(TAG, "Firebase: emulator ($EMULATOR_HOST, project $projectId)")
        } else {
            Log.i(TAG, "Firebase: production (project $projectId)")
        }
    }
}
