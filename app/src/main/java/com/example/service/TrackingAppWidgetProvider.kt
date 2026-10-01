package com.example.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

class TrackingAppWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_WIDGET_START_STOP = "com.example.action.WIDGET_START_STOP"
        const val ACTION_WIDGET_PAUSE_RESUME = "com.example.action.WIDGET_PAUSE_RESUME"
        const val ACTION_WIDGET_CHECKPOINT = "com.example.action.WIDGET_CHECKPOINT"

        fun updateAllWidgets(context: Context, state: LiveTrackingState) {
            val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
            val widgetComponent = ComponentName(context, TrackingAppWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(widgetComponent) ?: return
            for (widgetId in appWidgetIds) {
                updateAppWidget(context, appWidgetManager, widgetId, state)
            }
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            state: LiveTrackingState = LocationTrackingService.liveState.value
        ) {
            val views = RemoteViews(context.packageName, R.layout.tracking_widget_layout)

            // Open app on info click
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                100,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_info_container, openAppPendingIntent)

            // Start / Stop Button PendingIntent
            val startStopIntent = Intent(context, TrackingAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_START_STOP
            }
            val startStopPendingIntent = PendingIntent.getBroadcast(
                context,
                101,
                startStopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_start_stop, startStopPendingIntent)

            // Pause / Resume Button PendingIntent
            val pauseIntent = Intent(context, TrackingAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_PAUSE_RESUME
            }
            val pausePendingIntent = PendingIntent.getBroadcast(
                context,
                102,
                pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_pause, pausePendingIntent)

            // Checkpoint Button PendingIntent
            val checkpointIntent = Intent(context, TrackingAppWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_CHECKPOINT
            }
            val checkpointPendingIntent = PendingIntent.getBroadcast(
                context,
                103,
                checkpointIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_checkpoint, checkpointPendingIntent)

            // Format texts based on state
            val distKm = state.totalDistanceMeters / 1000.0
            val seconds = (state.trackingDurationMillis / 1000) % 60
            val minutes = (state.trackingDurationMillis / (1000 * 60)) % 60
            val hours = state.trackingDurationMillis / (1000 * 60 * 60)
            val timeStr = String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
            val distStr = String.format(Locale.getDefault(), "%.2f km", distKm)
            val speedStr = String.format(Locale.getDefault(), "%.0f km/h", state.currentSpeedKmh)

            if (state.isTrackingActive) {
                if (state.isPaused) {
                    views.setTextViewText(R.id.widget_status_text, "TRASA WSTRZYMANA (PAUZA)")
                    views.setTextColor(R.id.widget_status_text, android.graphics.Color.parseColor("#F59E0B"))
                    views.setImageViewResource(R.id.widget_btn_pause, android.R.drawable.ic_media_play)
                } else {
                    views.setTextViewText(R.id.widget_status_text, "ŚLEDZENIE AKTYWNE")
                    views.setTextColor(R.id.widget_status_text, android.graphics.Color.parseColor("#10B981"))
                    views.setImageViewResource(R.id.widget_btn_pause, android.R.drawable.ic_media_pause)
                }
                views.setTextViewText(R.id.widget_metrics_text, "$distStr • $speedStr")
                views.setTextViewText(R.id.widget_time_text, "Czas: $timeStr")
                views.setImageViewResource(R.id.widget_btn_start_stop, android.R.drawable.ic_media_pause)
                views.setInt(R.id.widget_btn_start_stop, "setBackgroundResource", R.drawable.widget_button_red)
            } else {
                views.setTextViewText(R.id.widget_status_text, "ŚLEDZENIE ZATRZYMANE")
                views.setTextColor(R.id.widget_status_text, android.graphics.Color.parseColor("#94A3B8"))
                views.setTextViewText(R.id.widget_metrics_text, "Gotowy do startu")
                views.setTextViewText(R.id.widget_time_text, "Dotknij START, aby rejestrować")
                views.setImageViewResource(R.id.widget_btn_start_stop, android.R.drawable.ic_media_play)
                views.setInt(R.id.widget_btn_start_stop, "setBackgroundResource", R.drawable.widget_button_green)
                views.setImageViewResource(R.id.widget_btn_pause, android.R.drawable.ic_media_pause)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_START_STOP -> {
                val state = LocationTrackingService.liveState.value
                if (state.isTrackingActive) {
                    TrackingServiceController.stopService(context)
                    Toast.makeText(context, "Zakończono rejestrowanie trasy", Toast.LENGTH_SHORT).show()
                } else {
                    TrackingServiceController.startService(context)
                    Toast.makeText(context, "Rozpoczęto rejestrowanie trasy", Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_WIDGET_PAUSE_RESUME -> {
                val state = LocationTrackingService.liveState.value
                if (state.isTrackingActive) {
                    if (state.isPaused) {
                        TrackingServiceController.resumeService(context)
                        Toast.makeText(context, "Wznowiono rejestrowanie trasy", Toast.LENGTH_SHORT).show()
                    } else {
                        TrackingServiceController.pauseService(context)
                        Toast.makeText(context, "Wstrzymano trasę (Pauza)", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, "Najpierw uruchom trasę", Toast.LENGTH_SHORT).show()
                }
            }
            ACTION_WIDGET_CHECKPOINT -> {
                val state = LocationTrackingService.liveState.value
                val lat = state.currentLatitude ?: 52.2297
                val lon = state.currentLongitude ?: 21.0122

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
                Toast.makeText(context, "📍 Zapisano punkt na trasie!", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
