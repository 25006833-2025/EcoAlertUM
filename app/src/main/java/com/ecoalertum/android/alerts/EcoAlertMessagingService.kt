package com.ecoalertum.android.alerts

import com.ecoalertum.android.EcoAlertApplication
import com.ecoalertum.android.core.data.model.Level
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** FR2.1: receives alert pushes from FCM (sent by functions/src/alerts/pushAlerts.ts). */
class EcoAlertMessagingService : FirebaseMessagingService() {

    /** Called when a push arrives while the app is open. When it is closed, Android shows it by itself. */
    override fun onMessageReceived(message: RemoteMessage) {
        val alertId = message.data["alertId"] ?: return
        val title = message.notification?.title ?: return
        AlertNotifier.showPush(
            context = this,
            alertId = alertId,
            title = title,
            body = message.notification?.body.orEmpty(),
            level = Level.fromValue(message.data["level"]), // "advisory" is accepted too
        )
    }

    /** A new FCM token means topic subscriptions must be made again (FR2.2, Dhanya's point 1). */
    override fun onNewToken(token: String) {
        (application as EcoAlertApplication).container.syncAlertTopics()
    }
}