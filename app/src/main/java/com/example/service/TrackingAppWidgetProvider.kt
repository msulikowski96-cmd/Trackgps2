package com.example.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.data.model.LiveTrackingState

class TrackingAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val state = LocationTrackingService.liveState.value
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id, state)
        }
    }

    companion object {
        fun updateAllWidgets(context: Context, state: LiveTrackingState) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val thisWidget = ComponentName(context, TrackingAppWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(thisWidget)
            for (id in ids) {
                updateWidget(context, appWidgetManager, id, state)
            }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
            state: LiveTrackingState
        ) {
            val views = RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
            val text = if (state.isTrackingActive) {
                String.format("📍 %.1f km | %.0f km/h", state.totalDistanceMeters / 1000.0, state.currentSpeedKmh)
            } else {
                "GPS gotowy - dotknij aby otworzyć"
            }
            views.setTextViewText(android.R.id.text1, text)

            val openIntent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(android.R.id.text1, pendingIntent)

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
