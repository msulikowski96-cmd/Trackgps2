package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.model.RouteStopEntity
import com.example.data.routes.ArrivalDetector
import com.example.data.routes.RoutePlan
import com.example.data.routes.RoutePlanStore
import com.example.data.routes.RouteRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Collections
import kotlin.math.roundToInt

/**
 * Pilnuje trasy wybranej na dziś: gdy kierowca podjedzie pod punkt (domyślnie ±20 m),
 * punkt jest zaliczany i zapisywany w historii dnia bez dotykania telefonu.
 */
class RouteArrivalWatcher(private val context: Context, private val scope: CoroutineScope) {

    companion object {
        private const val TAG = "RouteArrivalWatcher"
        private const val CHANNEL_ID = "route_arrivals"
        private const val NOTIFICATION_BASE_ID = 4100

        /** Odczyty z większą niepewnością pomijamy – przy promieniu 20 m dałyby fałszywe zaliczenia. */
        const val MAX_ACCURACY_M = 30f
    }

    private val repo = RouteRepository(context)

    @Volatile private var plan: RoutePlan = RoutePlan()
    @Volatile private var stops: List<RouteStopEntity> = emptyList()
    @Volatile private var visitedInDb: Set<Long> = emptySet()
    private val inFlight: MutableSet<Long> = Collections.synchronizedSet(mutableSetOf())

    private var sessionId: Long? = null
    private var job: Job? = null
    private var prevLat: Double? = null
    private var prevLon: Double? = null

    fun start(sessionId: Long) {
        if (this.sessionId == sessionId && job?.isActive == true) return
        stop()
        this.sessionId = sessionId
        createChannel()
        job = scope.launch {
            launch {
                combine(RoutePlanStore.plan(context), repo.observeAllStops()) { p, all ->
                    p to all.filter { it.groupId == p.activeGroupId && it.hasPosition }
                }.collect { (p, active) ->
                    plan = p
                    stops = active
                }
            }
            launch {
                repo.observeVisits(sessionId).collect { visits ->
                    visitedInDb = visits.map { it.stopId }.toSet()
                    inFlight.retainAll { it !in visitedInDb }
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        sessionId = null
        prevLat = null
        prevLon = null
        inFlight.clear()
    }

    /** Wywoływane dla każdego dokładnego odczytu GPS (poza pauzą). */
    fun onLocation(latitude: Double, longitude: Double, accuracy: Float?, speedKmh: Double) {
        val session = sessionId ?: return
        val currentPlan = plan
        val candidates = stops
        val pLat = prevLat
        val pLon = prevLon
        prevLat = latitude
        prevLon = longitude
        if (currentPlan.activeGroupId == null || candidates.isEmpty()) return
        if (accuracy != null && accuracy > MAX_ACCURACY_M) return

        val pending = candidates.filter { it.id !in visitedInDb && it.id !in inFlight }
        if (pending.isEmpty()) return
        val hits = ArrivalDetector.detect(
            prevLatitude = pLat,
            prevLongitude = pLon,
            latitude = latitude,
            longitude = longitude,
            targets = pending.map { ArrivalDetector.Target(it.id, it.latitude!!, it.longitude!!) },
            radiusMeters = currentPlan.radiusMeters.toDouble(),
            requireStop = currentPlan.requireStop,
            speedKmh = speedKmh
        )
        if (hits.isEmpty()) return

        for (hit in hits) {
            val stop = pending.firstOrNull { it.id == hit.id } ?: continue
            if (!inFlight.add(stop.id)) continue
            scope.launch(Dispatchers.IO) {
                try {
                    val isNew = repo.recordVisit(stop, session, latitude, longitude, hit.distanceMeters, automatic = true)
                    if (isNew) {
                        val done = (visitedInDb + inFlight).count { id -> candidates.any { it.id == id } }
                        notifyArrival(stop, done.coerceAtMost(candidates.size), candidates.size, hit.distanceMeters)
                    }
                } catch (e: Exception) {
                    inFlight.remove(stop.id)
                    Log.w(TAG, "Nie zapisano punktu ${stop.id}: ${e.message}")
                }
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Punkty trasy", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Potwierdzenie automatycznego zapisania punktu z trasy na dziś"
            }
        )
    }

    private fun notifyArrival(stop: RouteStopEntity, done: Int, total: Int, distance: Double) {
        try {
            val open = PendingIntent.getActivity(
                context,
                3,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val text = buildString {
                append("$done z $total punktów")
                append(" · ${distance.roundToInt()} m od punktu")
                if (stop.address != stop.name) append("\n${stop.address}")
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("Zapisano: ${stop.name}")
                .setContentText(text.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(10 * 60_000L)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_BASE_ID + (stop.id % 1000).toInt(), notification)
        } catch (_: SecurityException) {
            // Brak zgody na powiadomienia – punkt i tak jest zapisany
        } catch (e: Exception) {
            Log.w(TAG, "Powiadomienie nie wyszło: ${e.message}")
        }
    }
}
