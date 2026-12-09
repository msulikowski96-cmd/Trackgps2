package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Sparowane urządzenie Bluetooth (np. radio samochodu). */
data class PairedDevice(val address: String, val name: String, val looksLikeCar: Boolean)

/**
 * Automatyczny start dnia, gdy telefon połączy się z Bluetooth wybranego samochodu.
 *
 * - śledzenie już trwa → nic (a pauza jest wznawiana),
 * - dzień trwał, ale usługa została zamknięta → wznowienie dnia,
 * - dziś nie było jeszcze dnia → nowy dzień,
 * - dzisiejszy dzień został już zakończony przyciskiem STOP → tylko powiadomienie z przyciskiem
 *   „Zacznij dzień” (żeby np. wieczorny prywatny przejazd nie zaczynał nowego dnia pracy sam).
 */
object CarAutoStart {

    private const val TAG = "CarAutoStart"
    private const val PREFS = "car_autostart"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DEVICES = "devices" // "adres|nazwa"
    private const val CHANNEL_ID = "car_autostart"
    private const val NOTIFICATION_ID = 1003

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) = prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()

    /** Wybrane samochody: adres → nazwa. */
    fun selectedDevices(context: Context): Map<String, String> =
        prefs(context).getStringSet(KEY_DEVICES, emptySet()).orEmpty().associate { entry ->
            val address = entry.substringBefore('|')
            address to entry.substringAfter('|', address)
        }

    fun setSelectedDevices(context: Context, devices: Map<String, String>) {
        prefs(context).edit().putStringSet(KEY_DEVICES, devices.map { (a, n) -> "$a|$n" }.toSet()).apply()
    }

    /** Czy aplikacja może odbierać zdarzenia Bluetooth (Android 12+ wymaga zgody „Urządzenia w pobliżu”). */
    fun hasBluetoothPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Lokalizacja „zawsze” – potrzebna, żeby zapis trasy mógł ruszyć, gdy aplikacja jest zamknięta. */
    fun hasBackgroundLocation(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Bez oszczędzania baterii Android pozwala aplikacji samej uruchomić śledzenie w tle. */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Sparowane urządzenia, najpierw te, które wyglądają na samochód (zestaw głośnomówiący / radio). */
    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<PairedDevice> {
        if (!hasBluetoothPermission(context)) return emptyList()
        return try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
            adapter.bondedDevices.orEmpty()
                .map { d -> PairedDevice(d.address, d.name ?: d.address, looksLikeCar(d)) }
                .sortedWith(compareByDescending<PairedDevice> { it.looksLikeCar }.thenBy { it.name.lowercase() })
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    private fun looksLikeCar(d: BluetoothDevice): Boolean {
        val cls = try { d.bluetoothClass } catch (_: SecurityException) { null } ?: return false
        return cls.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO ||
            cls.deviceClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
    }

    /** Wywoływane po połączeniu z urządzeniem Bluetooth. */
    suspend fun onDeviceConnected(context: Context, address: String, deviceName: String?) {
        if (!isEnabled(context)) return
        val cars = selectedDevices(context)
        val carName = cars[address] ?: return
        val name = deviceName ?: carName
        Log.i(TAG, "Połączono z samochodem: $name")

        val live = LocationTrackingService.liveState.value
        if (live.isTrackingActive) {
            // Śledzenie trwa – najwyżej wznawiamy pauzę
            if (live.isPaused) TrackingServiceController.resumeService(context)
            return
        }

        val hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasLocation) {
            notifyTapToStart(context, name, "Brak zgody na lokalizację – dotknij, aby otworzyć aplikację.", withAction = false)
            return
        }

        try {
            val dao = AppDatabase.getDatabase(context).trackingDao()
            val active = dao.getActiveSession()
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            when {
                active != null -> {
                    // Dzień trwa, ale usługa została zamknięta – wznawiamy (bez pauzy, bo ruszamy w trasę)
                    LocationTrackingService.persistPaused(context, false)
                    startOrNotify(context, name) { TrackingServiceController.resumeSession(context) }
                }
                dao.getSessionByDate(today) != null -> {
                    notifyTapToStart(context, name, "Dzisiejszy dzień jest już zakończony. Zacząć nowy?", withAction = true)
                }
                else -> startOrNotify(context, name) { startDayInForeground(context) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Automatyczny start nie powiódł się: ${e.message}")
            notifyTapToStart(context, name, "Dotknij, aby zacząć zapis dnia.", withAction = true)
        }
    }

    /** Rozłączenie z Bluetooth wybranego auta = kierowca wysiada: zapisujemy, gdzie zostało auto. */
    suspend fun onDeviceDisconnected(context: Context, address: String) {
        if (address !in selectedDevices(context)) return
        val car = com.example.data.parking.ParkingStore.saveCurrentPosition(context, automatic = true)
        Log.i(TAG, if (car != null) "Zapisano miejsce parkowania" else "Brak pozycji – nie zapisano parkowania")
    }

    private fun startDayInForeground(context: Context) {
        val intent = Intent(context, LocationTrackingService::class.java).setAction(LocationTrackingService.ACTION_START)
        ContextCompat.startForegroundService(context, intent)
    }

    private inline fun startOrNotify(context: Context, carName: String, start: () -> Unit) {
        try {
            start()
            Log.i(TAG, "Automatycznie uruchomiono śledzenie ($carName)")
        } catch (e: Exception) {
            // Android 12+ może zabronić startu w tle (np. przy włączonym oszczędzaniu baterii)
            Log.w(TAG, "Android nie pozwolił uruchomić śledzenia w tle: ${e.message}")
            notifyTapToStart(context, carName, "Dotknij „Zacznij dzień”, aby włączyć zapis trasy.", withAction = true)
        }
    }

    /** Powiadomienie z przyciskiem „Zacznij dzień” (dotknięcie pozwala uruchomić śledzenie). */
    private fun notifyTapToStart(context: Context, carName: String, text: String, withAction: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Start z samochodem", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Przypomnienie o starcie dnia po połączeniu z Bluetooth auta"
                }
            )
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Połączono z autem: $carName")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (withAction) {
            // Dotknięcie przycisku w powiadomieniu pozwala uruchomić śledzenie nawet z tła
            val startIntent = Intent(context, LocationTrackingService::class.java).setAction(LocationTrackingService.ACTION_START)
            val start = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(context, 1, startIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            } else {
                PendingIntent.getService(context, 1, startIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }
            builder.addAction(android.R.drawable.ic_media_play, "Zacznij dzień", start)
        }
        try {
            nm.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    /** Chowa przypomnienie (np. gdy śledzenie wystartowało). */
    fun cancelReminder(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }
}

/** Odbiera połączenie telefonu z urządzeniem Bluetooth (działa także, gdy aplikacja jest zamknięta). */
class CarBluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val connected = intent.action == BluetoothDevice.ACTION_ACL_CONNECTED
        if (!connected && intent.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        val address = device?.address ?: return
        val name = try {
            @SuppressLint("MissingPermission")
            val n = device.name
            n
        } catch (_: SecurityException) {
            null
        }
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (connected) CarAutoStart.onDeviceConnected(appContext, address, name)
                else CarAutoStart.onDeviceDisconnected(appContext, address)
            } finally {
                pending.finish()
            }
        }
    }
}
