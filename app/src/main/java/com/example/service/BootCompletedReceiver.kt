package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Po restarcie telefonu (lub aktualizacji aplikacji) wznawia śledzenie,
 * jeśli przed wyłączeniem trwał zapis dnia.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val active = AppDatabase.getDatabase(appContext).trackingDao().getActiveSession()
                if (active != null) resume(appContext)
            } catch (e: Exception) {
                Log.w(TAG, "Nie udało się sprawdzić aktywnego dnia: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    private fun resume(context: Context) {
        val hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasLocation) {
            showResumeNotification(context)
            return
        }
        try {
            TrackingServiceController.resumeSession(context)
            Log.i(TAG, "Wznowiono śledzenie po restarcie")
        } catch (e: Exception) {
            // Np. Android nie pozwala uruchomić usługi lokalizacji w tle – prosimy użytkownika o dotknięcie.
            Log.w(TAG, "Nie można wznowić śledzenia w tle: ${e.message}")
            showResumeNotification(context)
        }
    }

    private fun showResumeNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Wznawianie śledzenia", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Śledzenie dnia przerwane")
            .setContentText("Dotknij, aby wznowić zapis trasy.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
        private const val CHANNEL_ID = "tracking_resume_channel"
        private const val NOTIFICATION_ID = 1002
    }
}
