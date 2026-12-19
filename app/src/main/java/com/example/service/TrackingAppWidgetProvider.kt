package com.example.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.data.model.LiveTrackingState
import com.example.data.repository.TrackingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Widget na ekranie głównym: status dnia, dystans, czas (tyka sam – Chronometer) i prędkość,
 * przyciski START/STOP, pauza i punkt na trasie. Domyślnie 4×2, po zmniejszeniu układ kompaktowy 4×1.
 */
class TrackingAppWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_START_STOP = "com.example.action.WIDGET_START_STOP"
        const val ACTION_WIDGET_PAUSE_RESUME = "com.example.action.WIDGET_PAUSE_RESUME"
        const val ACTION_WIDGET_CHECKPOINT = "com.example.action.WIDGET_CHECKPOINT"

        /** Poniżej tej wysokości (dp) widget ma układ kompaktowy. */
        private const val COMPACT_MAX_HEIGHT_DP = 100

        /** Poniżej tej szerokości (dp) prędkość przechodzi z osobnej kolumny do statusu. */
        private const val NARROW_MAX_WIDTH_DP = 290

        private val pl = Locale("pl", "PL")

        /** Ostatnio pokazany stan – widget odświeżamy tylko, gdy coś widocznego się zmieni. */
        @Volatile
        private var lastKey: String? = null

        fun updateAllWidgets(context: Context, state: LiveTrackingState) {
            val key = displayKey(state)
            if (key == lastKey) return
            lastKey = key
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val widgetComponent = ComponentName(context, TrackingAppWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(widgetComponent) ?: return
            for (widgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, widgetId, state)
            }
        }

        /**
         * To, co widać na widgecie (czas tyka sam, więc nie jest częścią klucza – poza zmianą pauzy,
         * po której trzeba przeliczyć początek odliczania).
         */
        internal fun displayKey(s: LiveTrackingState): String =
            "${s.isTrackingActive}|${s.isPaused}|${(s.totalDistanceMeters / 100).toLong()}|${s.currentSpeedKmh.toInt()}|${s.startTimeMillis}"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            state: LiveTrackingState = LocationTrackingService.liveState.value
        ) {
            val options = try {
                appWidgetManager.getAppWidgetOptions(appWidgetId)
            } catch (_: Exception) {
                null
            }
            appWidgetManager.updateAppWidget(appWidgetId, buildViews(context, state, isCompact(options), isNarrow(options)))
        }

        internal fun isNarrow(options: Bundle?): Boolean {
            val minWidth = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            return minWidth in 1 until NARROW_MAX_WIDTH_DP
        }

        internal fun isCompact(options: Bundle?): Boolean {
            val minHeight = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
            return minHeight in 1 until COMPACT_MAX_HEIGHT_DP
        }

        /** Buduje wygląd widgetu dla danego stanu (osobno do testów). */
        internal fun buildViews(context: Context, state: LiveTrackingState, compact: Boolean, narrow: Boolean = false): RemoteViews {
            val views = RemoteViews(
                context.packageName,
                if (compact) R.layout.tracking_widget_compact else R.layout.tracking_widget_layout
            )
            bindActions(context, views, compact)

            val active = state.isTrackingActive
            val paused = active && state.isPaused

            // Status
            views.setImageViewResource(
                R.id.widget_status_dot,
                when {
                    paused -> R.drawable.widget_dot_paused
                    active -> R.drawable.widget_dot_active
                    else -> R.drawable.widget_dot_idle
                }
            )
            val status = when {
                paused -> "PAUZA"
                active -> "W TRASIE"
                else -> "ZATRZYMANE"
            }
            views.setTextViewText(
                R.id.widget_status_text,
                if ((compact || narrow) && active && !paused) "$status · ${speedText(state)}" else status
            )

            // Czas: Chronometer tyka sam w launcherze, bez odświeżania widgetu co sekundę
            val base = SystemClock.elapsedRealtime() - state.trackingDurationMillis.coerceAtLeast(0)
            views.setChronometer(R.id.widget_time, base, null, active && !paused)

            // Przycisk START / STOP
            views.setInt(
                R.id.widget_btn_start_stop, "setBackgroundResource",
                if (active) R.drawable.widget_button_stop else R.drawable.widget_button_start
            )
            views.setImageViewResource(
                R.id.widget_start_stop_icon,
                if (active) R.drawable.ic_widget_stop else R.drawable.ic_widget_play
            )

            // Pauza tylko w trakcie trasy
            views.setViewVisibility(R.id.widget_btn_pause, if (active) View.VISIBLE else View.GONE)
            views.setImageViewResource(
                R.id.widget_pause_icon,
                if (paused) R.drawable.ic_widget_play else R.drawable.ic_widget_pause
            )

            if (compact) {
                views.setTextViewText(R.id.widget_distance, if (active) distanceText(state) else "Gotowy do drogi")
                views.setViewVisibility(R.id.widget_time, if (active) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_time_separator, if (active) View.VISIBLE else View.GONE)
            } else {
                views.setTextViewText(R.id.widget_start_stop_label, if (active) "STOP" else "START")
                views.setViewVisibility(R.id.widget_stats, if (active) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.widget_idle, if (active) View.GONE else View.VISIBLE)
                views.setTextViewText(R.id.widget_distance, distanceText(state))
                views.setTextViewText(R.id.widget_speed, speedText(state))
                views.setViewVisibility(R.id.widget_speed_column, if (narrow) View.GONE else View.VISIBLE)
            }
            return views
        }

        /** „64,3 km” – jednostka mniejsza od liczby. */
        private fun distanceText(state: LiveTrackingState): CharSequence {
            val km = state.totalDistanceMeters / 1000.0
            val number = if (km >= 100) String.format(pl, "%.0f", km) else String.format(pl, "%.1f", km)
            return withUnit(number, "km")
        }

        private fun speedText(state: LiveTrackingState): CharSequence =
            withUnit(String.format(pl, "%.0f", state.currentSpeedKmh.coerceAtLeast(0.0)), "km/h")

        private fun withUnit(number: String, unit: String): CharSequence {
            val sb = SpannableStringBuilder(number).append(' ')
            val start = sb.length
            sb.append(unit)
            sb.setSpan(RelativeSizeSpan(0.6f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }

        private fun bindActions(context: Context, views: RemoteViews, compact: Boolean) {
            val openApp = PendingIntent.getActivity(
                context, 100,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_header, openApp)
            if (!compact) {
                views.setOnClickPendingIntent(R.id.widget_stats, openApp)
                views.setOnClickPendingIntent(R.id.widget_idle, openApp)
                views.setOnClickPendingIntent(R.id.widget_btn_checkpoint, broadcast(context, ACTION_WIDGET_CHECKPOINT, 103))
            }
            views.setOnClickPendingIntent(R.id.widget_btn_start_stop, broadcast(context, ACTION_WIDGET_START_STOP, 101))
            views.setOnClickPendingIntent(R.id.widget_btn_pause, broadcast(context, ACTION_WIDGET_PAUSE_RESUME, 102))
        }

        private fun broadcast(context: Context, action: String, requestCode: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context, requestCode,
                Intent(context, TrackingAppWidgetProvider::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    /** Zmiana rozmiaru widgetu – przełączenie między układem 4×2 i kompaktowym. */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        appWidgetManager.updateAppWidget(
            appWidgetId,
            buildViews(context, LocationTrackingService.liveState.value, isCompact(newOptions), isNarrow(newOptions))
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_START_STOP -> {
                val state = LocationTrackingService.liveState.value
                if (state.isTrackingActive) {
                    TrackingServiceController.stopService(context)
                    Toast.makeText(context, "Zakończono dzień", Toast.LENGTH_SHORT).show()
                } else {
                    TrackingServiceController.startService(context)
                    Toast.makeText(context, "Rozpoczęto dzień", Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_WIDGET_PAUSE_RESUME -> {
                val state = LocationTrackingService.liveState.value
                if (state.isTrackingActive) {
                    if (state.isPaused) {
                        TrackingServiceController.resumeService(context)
                        Toast.makeText(context, "Wznowiono zapis trasy", Toast.LENGTH_SHORT).show()
                    } else {
                        TrackingServiceController.pauseService(context)
                        Toast.makeText(context, "Pauza", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, "Najpierw zacznij dzień", Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_WIDGET_CHECKPOINT -> {
                val state = LocationTrackingService.liveState.value
                val lat = state.currentLatitude
                val lon = state.currentLongitude
                if (lat == null || lon == null) {
                    Toast.makeText(context, "Brak sygnału GPS – poczekaj na pozycję", Toast.LENGTH_SHORT).show()
                    return
                }

                CoroutineScope(Dispatchers.IO).launch {
                    val repo = TrackingRepository(context)
                    val session = repo.getActiveSession() ?: repo.getOrCreateTodaySession()
                    val count = repo.dao.getPlacesForSessionSync(session.id).size + 1
                    val pointName = state.currentAddress ?: "Punkt trasy #$count"
                    repo.markPointOnRoute(
                        sessionId = session.id,
                        name = pointName,
                        category = "Punkt trasy",
                        note = "Zapisano z widgetu",
                        latitude = lat,
                        longitude = lon,
                        isPausedStop = state.isPaused
                    )
                }
                Toast.makeText(context, "📍 Zapisano punkt na trasie", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
