package com.example.service

import android.app.NotificationChannel
import android.content.Context
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.LiveTrackingState
import com.example.data.model.LocationPointEntity
import com.example.data.repository.TrackingRepository
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

class LocationTrackingService : Service() {

    companion object {
        const val ACTION_START = "ACTION_START_TRACKING"
        const val ACTION_STOP = "ACTION_STOP_TRACKING"
        const val ACTION_PAUSE = "ACTION_PAUSE_TRACKING"
        const val ACTION_RESUME = "ACTION_RESUME_TRACKING"
        const val ACTION_SIMULATE_STEP = "ACTION_SIMULATE_STEP"
        const val ACTION_TOGGLE_AUTO_SIMULATION = "ACTION_TOGGLE_AUTO_SIMULATION"

        private const val CHANNEL_ID = "gps_tracking_channel_v2"
        private const val NOTIFICATION_ID = 1001

        private val _liveState = MutableStateFlow(LiveTrackingState())
        val liveState: StateFlow<LiveTrackingState> = _liveState.asStateFlow()

        private val _recentPoints = MutableStateFlow<List<LocationPointEntity>>(emptyList())
        val recentPoints: StateFlow<List<LocationPointEntity>> = _recentPoints.asStateFlow()
    }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var repository: TrackingRepository
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    private var locationCallback: LocationCallback? = null
    private var isTracking = false
    private var isPaused = false
    private var currentSessionId: Long? = null

    private var lastLocation: Location? = null
    private var stationaryAnchor: Location? = null
    private var isStationaryState = true
    private var stationaryCounterSeconds = 0

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        repository = TrackingRepository(applicationContext)
        createNotificationChannel()

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GeoTracker::LocationLock")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundNotification("Śledzenie rozpoczęte", "Oczekiwanie na sygnał GPS...")
                startTracking()
            }
            ACTION_STOP -> {
                stopTracking()
            }
            ACTION_PAUSE -> {
                pauseTracking()
            }
            ACTION_RESUME -> {
                resumeTracking()
            }
        }
        return START_STICKY
    }

    private fun startTracking() {
        if (isTracking) return
        isTracking = true
        isPaused = false
        stationaryAnchor = null
        isStationaryState = true

        try {
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(8 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {}

        serviceScope.launch {
            val session = repository.getTodaySession()
            currentSessionId = session.id
            _liveState.update {
                it.copy(
                    isTrackingActive = true,
                    isPaused = false,
                    activeSessionId = session.id,
                    totalDistanceMeters = session.totalDistanceMeters,
                    pointsCount = 0
                )
            }
            requestLocationUpdates()
        }
    }

    private fun pauseTracking() {
        if (!isTracking || isPaused) return
        isPaused = true
        _liveState.update { it.copy(isPaused = true) }
        updateNotificationText("Pauza", "Śledzenie wstrzymane")
    }

    private fun resumeTracking() {
        if (!isTracking || !isPaused) return
        isPaused = false
        _liveState.update { it.copy(isPaused = false) }
        updateNotificationText("Śledzenie aktywne", "Naliczanie tras GPS")
    }

    private fun stopTracking() {
        isTracking = false
        isPaused = false
        val sid = currentSessionId
        currentSessionId = null

        if (locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback!!)
            locationCallback = null
        }

        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {}

        serviceScope.launch {
            if (sid != null) {
                repository.stopSession(sid)
            }
            _liveState.update {
                LiveTrackingState(isTrackingActive = false, isPaused = false)
            }
            _recentPoints.value = emptyList()
            ServiceCompat.stopForeground(this@LocationTrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun requestLocationUpdates() {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateIntervalMillis(1500L)
            .setMinUpdateDistanceMeters(2.0f)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                handleNewLocation(loc)
            }
        }

        val hasFine = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (hasFine) {
            try {
                fusedLocationClient.requestLocationUpdates(
                    locationRequest,
                    locationCallback!!,
                    Looper.getMainLooper()
                )
            } catch (e: Exception) {
                Log.e("LocationTrackingService", "Error requesting location updates", e)
            }
        }
    }

    private fun handleNewLocation(location: Location) {
        val sessionId = currentSessionId ?: return
        val now = System.currentTimeMillis()

        if (isPaused) {
            _liveState.update { current ->
                current.copy(
                    currentLatitude = location.latitude,
                    currentLongitude = location.longitude,
                    currentAccuracy = location.accuracy,
                    currentSpeedKmh = 0.0,
                    currentBearing = location.bearing,
                    currentAltitude = if (location.hasAltitude()) location.altitude else null,
                    lastUpdateMillis = now
                )
            }
            return
        }

        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6).toDouble() else 0.0

        var distanceDelta = 0.0
        val last = lastLocation
        if (last != null) {
            distanceDelta = TripAndPlaceDetector.calculateDistance(
                last.latitude, last.longitude,
                location.latitude, location.longitude
            )
        }
        lastLocation = location

        serviceScope.launch {
            val point = repository.recordLocationPoint(
                sessionId = sessionId,
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracy,
                speed = location.speed,
                bearing = location.bearing,
                altitude = if (location.hasAltitude()) location.altitude else null
            )

            _recentPoints.update { currentList ->
                (currentList + point).takeLast(500)
            }

            _liveState.update { current ->
                current.copy(
                    currentLatitude = location.latitude,
                    currentLongitude = location.longitude,
                    currentAccuracy = location.accuracy,
                    currentSpeedKmh = speedKmh,
                    currentBearing = location.bearing,
                    currentAltitude = if (location.hasAltitude()) location.altitude else null,
                    totalDistanceMeters = current.totalDistanceMeters + distanceDelta,
                    lastUpdateMillis = now,
                    pointsCount = current.pointsCount + 1
                )
            }

            com.example.data.sync.LiveTrackingSync.updateLiveLocation(
                sessionId = sessionId,
                latitude = location.latitude,
                longitude = location.longitude,
                speedKmh = speedKmh,
                bearing = location.bearing,
                routeName = "Trasa GPS"
            )

            launch(Dispatchers.IO) {
                try {
                    val addressName = repository.geocoder.getPlaceName(location.latitude, location.longitude)
                    _liveState.update { it.copy(currentAddress = addressName) }
                } catch (_: Exception) {}
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Lokalizator GPS w Tle",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Powiadomienie o aktywnym rejestrowaniu tras w tle"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, text: String): android.app.Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun startForegroundNotification(title: String, text: String) {
        val notification = buildNotification(title, text)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                    )
                } catch (sec: SecurityException) {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (_: Exception) {}
        }
    }

    private fun updateNotificationText(title: String, text: String) {
        val notification = buildNotification(title, text)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
