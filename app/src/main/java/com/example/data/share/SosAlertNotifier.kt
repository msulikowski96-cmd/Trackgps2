package com.example.data.share

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity

/**
 * Powiadomienia o SOS innych osób z grupy. Pokazuje jedno powiadomienie na każdy nowy alarm
 * (ten sam alarm nie powtarza się przy kolejnych sprawdzeniach), a po odwołaniu SOS je chowa.
 */
object SosAlertNotifier {

    private const val CHANNEL_ID = "group_sos_alerts"
    const val EXTRA_OPEN_TAB = "open_tab"
    const val TAB_GROUP = "group"

    /** Urządzenia, o których SOS już powiadomiono (deviceId -> czas wysłania SOS w ms, w przybliżeniu). */
    private val notified = mutableMapOf<String, Long>()

    fun process(context: Context, snapshot: GroupSnapshot) {
        val now = System.currentTimeMillis()
        val activeSos = snapshot.members.filter { it.sos && !it.isMe }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        // Odwołane alarmy: usuń powiadomienie
        val activeIds = activeSos.map { it.deviceId }.toSet()
        notified.keys.filter { it !in activeIds }.toList().forEach { id ->
            notified.remove(id)
            nm.cancel(notificationId(id))
        }

        for (m in activeSos) {
            val sentAt = now - (m.sosAgeSeconds ?: 0) * 1000L
            val previous = notified[m.deviceId]
            // Nowy alarm = wcześniej nie było albo wysłany ponownie (różnica > 1 min)
            if (previous != null && kotlin.math.abs(previous - sentAt) < 60_000L) continue
            notified[m.deviceId] = sentAt
            show(context, nm, m, snapshot.info.name)
        }
    }

    private fun show(context: Context, nm: NotificationManager, m: GroupMember, groupName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Alarmy SOS z grupy", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Powiadomienia, gdy ktoś z Twojej grupy wyśle SOS"
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 600, 250, 600, 250, 600)
                }
            )
        }
        val open = PendingIntent.getActivity(
            context,
            m.deviceId.hashCode(),
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_TAB, TAB_GROUP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SOS: ${m.name} potrzebuje pomocy!")
            .setContentText("Grupa „$groupName” – dotknij, aby zobaczyć pozycję na mapie.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVibrate(longArrayOf(0, 600, 250, 600, 250, 600))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(notificationId(m.deviceId), notification)
        } catch (_: SecurityException) {
        }
    }

    private fun notificationId(deviceId: String) = 3000 + Math.floorMod(deviceId.hashCode(), 1000)
}
