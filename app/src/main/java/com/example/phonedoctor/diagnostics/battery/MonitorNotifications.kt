package com.example.phonedoctor.diagnostics.battery

import android.Manifest
import android.app.Notification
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
import com.example.phonedoctor.MainActivity
import com.example.phonedoctor.R
import com.example.phonedoctor.data.local.ChargerProfileEntity
import com.example.phonedoctor.domain.model.PlugType
import com.example.phonedoctor.receivers.ChargerTagReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** All notifications the app posts. Every channel is silent except battery alerts. */
@Singleton
class MonitorNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    companion object {
        const val CH_MONITOR = "monitor"
        const val CH_TAG = "charger_tag"
        const val CH_ALERTS = "alerts"
        const val ID_MONITOR = 1001
        const val ID_HEAT = 1002
        fun tagId(sessionId: Long): Int = 2000 + (sessionId % 100_000).toInt()

        fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_MONITOR, "Battery monitor", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Shown while charging sessions are recorded. Silent."
                    setShowBadge(false)
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_TAG, "Charger tagging", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Asks which charger you plugged in. Silent."
                    setShowBadge(false)
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERTS, "Battery alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Warns when the battery gets hot while charging."
                },
            )
        }
    }

    private val nm = NotificationManagerCompat.from(context)

    private fun canPost(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun monitorNotification(text: String): Notification =
        NotificationCompat.Builder(context, CH_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_pd)
            .setContentTitle("Phone Doctor")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .setContentIntent(openAppIntent(null, false))
            .build()

    fun updateMonitor(text: String) {
        if (canPost()) runCatching { nm.notify(ID_MONITOR, monitorNotification(text)) }
    }

    fun postTagPrompt(sessionId: Long, plug: PlugType, recent: List<ChargerProfileEntity>) {
        if (!canPost()) return
        val b = NotificationCompat.Builder(context, CH_TAG)
            .setSmallIcon(R.drawable.ic_stat_pd)
            .setContentTitle("Which charger is this?")
            .setContentText("${plug.label} connected. Tag it to compare chargers over time.")
            .setContentIntent(openAppIntent(sessionId, true))
            .setAutoCancel(true)
            .setSilent(true)
            .setTimeoutAfter(15 * 60_000L)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        val shown = if (recent.size >= 3) recent.take(2) else recent
        shown.forEachIndexed { i, p -> b.addAction(0, p.name, tagIntent(sessionId, p.id, i)) }
        b.addAction(0, if (recent.isEmpty()) "Add charger" else "Other…", openAppIntent(sessionId, true))
        runCatching { nm.notify(tagId(sessionId), b.build()) }
    }

    fun cancelTagPrompt(sessionId: Long) = nm.cancel(tagId(sessionId))

    fun postHeatAlert(tempC: Double) {
        if (!canPost()) return
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_pd)
            .setContentTitle("Battery is getting hot")
            .setContentText(String.format(Locale.US, "%.1f °C while charging. Remove the case or pause heavy use.", tempC))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(null, false))
            .build()
        runCatching { nm.notify(ID_HEAT, n) }
    }

    private fun openAppIntent(sessionId: Long?, openTag: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (sessionId != null) {
                putExtra(MainActivity.EXTRA_OPEN_SESSION_ID, sessionId)
                putExtra(MainActivity.EXTRA_OPEN_TAG, openTag)
            }
        }
        val request = sessionId?.let { (it % 100_000).toInt() + 10 } ?: 1
        return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun tagIntent(sessionId: Long, profileId: Long, index: Int): PendingIntent {
        val intent = Intent(context, ChargerTagReceiver::class.java).apply {
            action = ChargerTagReceiver.ACTION_TAG
            putExtra(ChargerTagReceiver.EXTRA_SESSION_ID, sessionId)
            putExtra(ChargerTagReceiver.EXTRA_PROFILE_ID, profileId)
        }
        val request = ((sessionId % 100_000) * 10 + index).toInt()
        return PendingIntent.getBroadcast(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
