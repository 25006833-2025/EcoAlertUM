package com.ecoalertum.android

import com.ecoalertum.android.core.ui.AppLanguage
import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import androidx.compose.runtime.getValue
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.ecoalertum.android.alerts.AlertNotifier
import com.ecoalertum.android.core.data.repository.DataState
import com.ecoalertum.android.core.ui.EcoAlertApp
import com.ecoalertum.android.ui.theme.EcoAlertUMTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    // FR2.1: the alert to open from a tapped push. Set in onCreate (app was closed)
    // and onNewIntent (app was in the background).
    private val alertToOpen = MutableStateFlow<String?>(null)

    // FR2.1: asks for notification permission (Android 13+), then checks the alerts.
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) checkAlertsForNotifications()
        }

    // Language switch (Week 11): on Android 12 and older, show the language picked with the EN | BM switch.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Firebase (emulators in debug, offline cache) is set up once in EcoAlertApplication.

        // FR2.1: notifications
        AlertNotifier.createChannel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            checkAlertsForNotifications()
        }

        // FR2.1: a push tapped while the app was closed arrives with an alertId extra.
        alertToOpen.value = intent.getStringExtra("alertId")

        enableEdgeToEdge()

        setContent {
            EcoAlertUMTheme {
                val openAlert by alertToOpen.collectAsStateWithLifecycle()
                EcoAlertApp(alertToOpen = openAlert, onAlertOpened = { alertToOpen.value = null })
            }
        }
    }

    /** FR2.1: a push tapped while the app was in the background (singleTop, so no new activity). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("alertId")?.let { alertToOpen.value = it }
    }

    /** FR2.1 (Alpha): reads the alerts once and notifies any new ones that match the rule. */
    private fun checkAlertsForNotifications() {
        val repository = (application as EcoAlertApplication).container.alertRepository
        lifecycleScope.launch {
            val state = repository.observeAlerts().first { it !is DataState.Loading }
            if (state is DataState.Success) {
                val preferences = (application as EcoAlertApplication).container.alertPreferencesStore.load()
                AlertNotifier.notifyNewAlerts(this@MainActivity, state.data, preferences)
            }
        }
    }
}