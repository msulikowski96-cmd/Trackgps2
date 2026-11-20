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
 * Powiadomienia z grupy:
 * - SOS innych osób (alarm, jeden na każde wysłanie SOS, chowany po odwołaniu),
 * - przyjazdy/wyjazdy z miejsc grupy i niski poziom baterii (każde zdarzenie raz).
 *
 * Wołane przy każdym odświeżeniu grupy – z usługi śledzenia i z ekranu Grupa.
 */
object GroupNotifier {

    private const val SOS_CHANNEL_ID = "group_sos_alerts"
    private const val EVENTS_CHANNEL_ID = "group_events"
    private const val PREFS = "group_notifier"
    /** Zdarzenia starsze niż tyle sekund nie dają powiadomień (np. po długiej przerwie). */
    private const val MAX_EVENT_AGE_S = 30 * 60
    const val EXTRA_OPEN_TAB = "open_tab"
    const val TAB_GROUP = "group"

    /** Urządzenia, o których SOS już powiadomiono (deviceId -> czas wysłania SOS w ms, w przybliżeniu). */
    private val notifiedSos = mutableMapOf<String, Long>()

    @Synchronized
    fun process(context: Context, snapshot: GroupSnapshot) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        processSos(context, nm, snapshot)
        processEvents(context, nm, snapshot)
    }

    private fun processSos(context: Context, nm: NotificationManager, snapshot: GroupSnapshot) {
        val now = System.currentTimeMillis()
        val activeSos = snapshot.members.filter { it.sos && !it.isMe }

        // Odwołane alarmy: usuń powiadomienie
        val activeIds = activeSos.map { it.deviceId }.toSet()
        notifiedSos.keys.filter { it !in activeIds }.toList().forEach { id ->
            notifiedSos.remove(id)
            nm.cancel(sosNotificationId(id))
        }

        for (m in activeSos) {
            val sentAt = now - (m.sosAgeSeconds ?: 0) * 1000L
            val previous = notifiedSos[m.deviceId]
            // Nowy alarm = wcześniej nie było albo wysłany ponownie (różnica > 1 min)
            if (previous != null && kotlin.math.abs(previous - sentAt) < 60_000L) continue
            notifiedSos[m.deviceId] = sentAt
            notify(
                context, nm, SOS_CHANNEL_ID, sosNotificationId(m.deviceId),
                title = "SOS: ${m.name} potrzebuje pomocy!",
                text = "Grupa „${snapshot.info.name}” – dotknij, aby zobaczyć pozycję na mapie.",
                alarm = true
            )
        }
    }

    private fun processEvents(context: Context, nm: NotificationManager, snapshot: GroupSnapshot) {
        if (snapshot.events.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "last_event_${snapshot.info.id}"
        val lastSeen = prefs.getLong(key, -1L)
        val newest = snapshot.events.maxOf { it.id }
        prefs.edit().putLong(key, maxOf(newest, lastSeen)).apply()
        // Pierwsze odświeżenie tej grupy: tylko zapamiętujemy, bez zalewu starych powiadomień
        if (lastSeen < 0) return

        val myId = snapshot.members.firstOrNull { it.isMe }?.deviceId
        snapshot.events
            .filter { it.id > lastSeen && it.deviceId != myId && it.ageSeconds <= MAX_EVENT_AGE_S }
            .sortedBy { it.id }
            .forEach { e ->
                notify(
                    context, nm, EVENTS_CHANNEL_ID, eventNotificationId(e),
                    title = e.text,
                    text = "Grupa „${snapshot.info.name}”",
                    alarm = false
                )
            }
    }

    private fun notify(
        context: Context,
        nm: NotificationManager,
        channelId: String,
        id: Int,
        title: String,
        text: String,
        alarm: Boolean,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                if (alarm) {
                    NotificationChannel(SOS_CHANNEL_ID, "Alarmy SOS z grupy", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Powiadomienia, gdy ktoś z Twojej grupy wyśle SOS"
                        enableVibration(true)
                        vibrationPattern = SOS_VIBRATION
                    }
                } else {
                    NotificationChannel(EVENTS_CHANNEL_ID, "Zdarzenia w grupie", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Przyjazdy i wyjazdy z miejsc grupy oraz niski poziom baterii"
                    }
                }
            )
        }
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_TAB, TAB_GROUP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(if (alarm) android.R.drawable.ic_dialog_alert else android.R.drawable.ic_dialog_map)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (alarm) {
            builder.setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVibrate(SOS_VIBRATION)
        } else {
            builder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
        }
        try {
            nm.notify(id, builder.build())
        } catch (_: SecurityException) {
        }
    }

    private val SOS_VIBRATION = longArrayOf(0, 600, 250, 600, 250, 600)

    private fun sosNotificationId(deviceId: String) = 3000 + Math.floorMod(deviceId.hashCode(), 1000)

    private fun eventNotificationId(e: GroupEvent) = 5000 + Math.floorMod(e.id, 10_000L).toInt()
}
