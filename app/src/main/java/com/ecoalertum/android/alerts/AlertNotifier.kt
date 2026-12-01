package com.ecoalertum.android.alerts

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.ecoalertum.android.MainActivity
import com.ecoalertum.android.R
import com.ecoalertum.android.core.data.model.Alert
import com.ecoalertum.android.core.data.model.AlertStatus
import com.ecoalertum.android.core.data.model.Level
import com.ecoalertum.android.home.labelRes

/** FR2.1: shows phone notifications for alerts, from a push or from the check when the app opens. */
object AlertNotifier {

    private const val CHANNEL_ID = "hazard_alerts"

    /** Danger has its own channel (FR2.1). Same ID as CHANNEL_DANGER in functions/src/alerts/pushAlerts.ts. */
    private const val CHANNEL_DANGER_ID = "hazard_alerts_danger"

    private const val PREFS = "alert_notifier"
    private const val KEY_NOTIFIED = "notified_ids"

    /** Android 8+ needs "channels" before showing notifications. Safe to call many times. */
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.alert_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply { description = context.getString(R.string.alert_channel_description) },
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_DANGER_ID,
                    context.getString(R.string.alert_channel_danger_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.alert_channel_danger_description)
                    enableVibration(true)
                },
            )
        }
    }

    /** When the app opens: notifies each active alert the student's settings want (FR2.2), once. */
    fun notifyNewAlerts(context: Context, alerts: List<Alert>, preferences: AlertPreferences) {
        if (!canNotify(context)) return
        val notified = notifiedIds(context)
        alerts
            .filter { it.status == AlertStatus.ACTIVE && preferences.wants(it.hazard, it.level) && notifiedKey(it.id, it.level) !in notified }
            .forEach { alert ->
                val levelWord = context.getString(alert.level.labelRes)
                show(context, alert.id, "$levelWord: ${alert.title.get("en")}", alert.message.get("en"), alert.level)
            }
    }

    /**
     * A push that arrived while the app was open (the system shows it by itself when the app is closed).
     * Always shown, so an escalation of the same alert appears again. The topic already matched the settings.
     */
    fun showPush(context: Context, alertId: String, title: String, body: String, level: Level) {
        if (!canNotify(context)) return
        show(context, alertId, title, body, level)
    }

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    private fun notifiedIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()

    private fun markNotified(context: Context, alertId: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_NOTIFIED, notifiedIds(context) + alertId).apply()
    }

    /** Remembers alert + level, so the same alert notifies again if it escalates (e.g. Advisory → Warning). */
    private fun notifiedKey(alertId: String, level: Level): String = "$alertId:${level.value}"

    @SuppressLint("MissingPermission") // checked in canNotify()
    private fun show(context: Context, alertId: String, title: String, message: String, level: Level) {
        // Tapping opens the alert detail screen through the deep link in EcoAlertNavHost.
        val intent = Intent(Intent.ACTION_VIEW, "ecoalertum://alert/$alertId".toUri(), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val pendingIntent = PendingIntent.getActivity(
            context,
            alertId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, if (level == Level.DANGER) CHANNEL_DANGER_ID else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title) // level word first, e.g. "Warning: River level high near UM"
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        // Tag = alert ID: a newer notification for the same alert replaces the old one (same as the server push).
        NotificationManagerCompat.from(context).notify(alertId, 0, notification)
        markNotified(context, notifiedKey(alertId, level))
    }

}