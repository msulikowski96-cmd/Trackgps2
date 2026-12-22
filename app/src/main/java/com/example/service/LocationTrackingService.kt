package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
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
import com.example.data.share.GroupShareRepository
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class LocationTrackingService : Service() {

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val ACTION_SIMULATE_STEP = "ACTION_SIMULATE_STEP"
        const val ACTION_TOGGLE_AUTO_SIMULATION = "ACTION_TOGGLE_AUTO_SIMULATION"
        /** Wznowienie trwającego dnia (po restarcie telefonu lub zamknięciu aplikacji przez system). */
        const val ACTION_RESUME_SESSION = "ACTION_RESUME_SESSION"

        private const val STATE_PREFS = "tracking_state"
        private const val KEY_PAUSED = "paused"

        fun isPausedPersisted(context: android.content.Context): Boolean =
            context.getSharedPreferences(STATE_PREFS, android.content.Context.MODE_PRIVATE).getBoolean(KEY_PAUSED, false)

        internal fun persistPaused(context: android.content.Context, paused: Boolean) {
            context.getSharedPreferences(STATE_PREFS, android.content.Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_PAUSED, paused).apply()
        }

        private const val NOTIFICATION_CHANNEL_ID = "gps_tracking_channel"
        private const val NOTIFICATION_ID = 1001

        private val _liveState = MutableStateFlow(LiveTrackingState())
        val liveState: StateFlow<LiveTrackingState> = _liveState.asStateFlow()

        private val _recentPoints = MutableStateFlow<List<LocationPointEntity>>(emptyList())
        val recentPoints: StateFlow<List<LocationPointEntity>> = _recentPoints.asStateFlow()
    }

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var tickerJob: Job? = null
    private var autoSimulationJob: Job? = null

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private lateinit var repository: TrackingRepository
    private var wakeLock: PowerManager.WakeLock? = null

    private var currentSessionId: Long? = null
    private var isTracking = false
    private var isPaused = false
    private var lastLocation: Location? = null
    private var stationaryAnchor: Location? = null
    private var isStationaryState: Boolean = true
    /** Sekundy postoju (bez odczytów jazdy) – po minucie rzadszy GPS, żeby oszczędzać baterię. */
    private var stationarySeconds = 0
    private var currentIntervalMs = 4000L
    private val motion = MotionTracker()
    private val routeWatcher by lazy { RouteArrivalWatcher(applicationContext, serviceScope) }
    private var lastFixReceivedAt = 0L
    private var simBearing = 45.0

    private var liveGeocodeJob: Job? = null
    private var lastLiveGeocodeLocation: Location? = null
    private var lastLiveGeocodeAt = 0L

    /** Nowy adres pobieramy po przejechaniu ok. 150 m albo co 2 minuty (gdy coś się zmieniło). */
    private fun shouldRefreshLiveAddress(location: Location, now: Long): Boolean {
        if (liveGeocodeJob?.isActive == true) return false
        val last = lastLiveGeocodeLocation ?: return true
        val moved = last.distanceTo(location)
        return moved >= 150f || (now - lastLiveGeocodeAt >= 120_000L && moved >= 20f)
    }

    override fun onCreate() {
        super.onCreate()
        repository = TrackingRepository(applicationContext)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        createNotificationChannel()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    handleNewLocation(location)
                }
            }
        }

        serviceScope.launch {
            _liveState.collect { state ->
                try {
                    TrackingAppWidgetProvider.updateAllWidgets(applicationContext, state)
                } catch (_: Exception) {}
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // Must call startForeground synchronously to satisfy Android 14+ 5-second contract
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
            ACTION_SIMULATE_STEP -> {
                simulateStep()
            }
            ACTION_TOGGLE_AUTO_SIMULATION -> {
                toggleAutoSimulation()
            }
            // null = system uruchomił usługę ponownie po jej zamknięciu (START_STICKY)
            null, ACTION_RESUME_SESSION -> {
                if (!isTracking) {
                    startForegroundNotification("Wznawianie śledzenia", "Przywracanie trwającego dnia…")
                    resumeActiveSession()
                }
            }
        }
        return START_STICKY
    }

    private fun pauseTracking() {
        if (!isTracking || isPaused) return
        isPaused = true
        persistPaused(this, true)
        isStationaryState = true
        val now = System.currentTimeMillis()
        _liveState.update {
            it.copy(
                isPaused = true,
                currentSpeedKmh = 0.0,
                pauseStartTimeMillis = now
            )
        }
        updateNotification(
            distMeters = _liveState.value.totalDistanceMeters,
            durationMillis = _liveState.value.trackingDurationMillis,
            speedKmh = 0.0
        )
    }

    private fun resumeTracking() {
        if (!isTracking || !isPaused) return
        isPaused = false
        persistPaused(this, false)
        stationaryAnchor = lastLocation
        stationarySeconds = 0
        motion.clearDisplay()
        _liveState.update {
            it.copy(
                isPaused = false,
                pauseStartTimeMillis = null
            )
        }
        updateNotification(
            distMeters = _liveState.value.totalDistanceMeters,
            durationMillis = _liveState.value.trackingDurationMillis,
            speedKmh = _liveState.value.currentSpeedKmh
        )
    }

    private fun startTracking() {
        if (isTracking) return
        isTracking = true
        isPaused = false
        CarAutoStart.cancelReminder(this)
        persistPaused(this, false)
        lastLiveGeocodeLocation = null

        acquireWakeLock()

        serviceScope.launch {
            try {
                val unfinished = repository.getActiveSession()
                val session = repository.startNewDaySession()
                if (unfinished != null && unfinished.id != session.id) {
                    launch {
                        try { repository.recalculateSession(unfinished.id) } catch (_: Exception) {}
                    }
                }
                currentSessionId = session.id
                routeWatcher.start(session.id)

                // Dzień kontynuowany po przerwie wraca z dystansem, czasem i śladem
                val savedPoints = repository.getPointsForSessionSync(session.id)
                _recentPoints.value = savedPoints.takeLast(500)
                _liveState.value = LiveTrackingState(
                    isTrackingActive = true,
                    currentSessionId = session.id,
                    // Pozycja pojawi się przy pierwszym odczycie GPS (bez zmyślonego punktu startowego)
                    currentLatitude = null,
                    currentLongitude = null,
                    startTimeMillis = session.startTime,
                    breakMillis = session.breakMillis,
                    trackingDurationMillis = session.durationMillis(),
                    totalDistanceMeters = session.totalDistanceMeters,
                    visitedPlacesCount = session.placeCount,
                    pointsCount = savedPoints.size,
                    lastUpdateMillis = System.currentTimeMillis(),
                    isAutoSimulating = autoSimulationJob?.isActive == true
                )

                // Check last known location
                try {
                    val hasFine = ContextCompat.checkSelfPermission(
                        this@LocationTrackingService,
                        android.Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    val hasCoarse = ContextCompat.checkSelfPermission(
                        this@LocationTrackingService,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasFine || hasCoarse) {
                        fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                            if (loc != null && isTracking) {
                                handleNewLocation(loc)
                            }
                        }
                    }
                } catch (_: Exception) {}

                requestGpsUpdates(intervalMs = 4000L)
                startTicker()
            } catch (e: Exception) {
                Log.e("LocationTrackingService", "Failed to initialize tracking session", e)
            }
        }
    }

    /**
     * Przywraca trwający dzień z bazy (dystans, czas, ślad) i znowu włącza GPS.
     * Gdy nie ma aktywnego dnia, usługa się zamyka.
     */
    private fun resumeActiveSession() {
        serviceScope.launch {
            val session = try { repository.getActiveSession() } catch (_: Exception) { null }
            if (session == null || isTracking) {
                if (!isTracking) {
                    try {
                        ServiceCompat.stopForeground(this@LocationTrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    } catch (_: Exception) {}
                    stopSelf()
                }
                return@launch
            }

            isTracking = true
            isPaused = isPausedPersisted(this@LocationTrackingService)
            currentSessionId = session.id
            routeWatcher.start(session.id)
            lastLiveGeocodeLocation = null
            acquireWakeLock()

            val savedPoints = try { repository.getPointsForSessionSync(session.id) } catch (_: Exception) { emptyList() }
            val last = savedPoints.lastOrNull()
            _recentPoints.value = savedPoints.takeLast(500)
            _liveState.update {
                LiveTrackingState(
                    isTrackingActive = true,
                    isPaused = isPaused,
                    pauseStartTimeMillis = if (isPaused) System.currentTimeMillis() else null,
                    currentSessionId = session.id,
                    currentLatitude = last?.latitude,
                    currentLongitude = last?.longitude,
                    startTimeMillis = session.startTime,
                    breakMillis = session.breakMillis,
                    lastUpdateMillis = last?.timestamp,
                    totalDistanceMeters = session.totalDistanceMeters,
                    visitedPlacesCount = session.placeCount,
                    pointsCount = savedPoints.size,
                    trackingDurationMillis = session.durationMillis()
                )
            }
            Log.i("LocationTrackingService", "Wznowiono dzień ${session.id} (${savedPoints.size} punktów)")

            requestGpsUpdates(intervalMs = 4000L)
            startTicker()
        }
    }

    private fun stopTracking() {
        persistPaused(this, false)
        if (!isTracking && currentSessionId == null) {
            stopSelf()
            return
        }

        isTracking = false
        autoSimulationJob?.cancel()
        autoSimulationJob = null
        tickerJob?.cancel()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        releaseWakeLock()
        routeWatcher.stop()

        val sessionId = currentSessionId
        currentSessionId = null
        serviceScope.launch {
            // Najpierw zamykamy dzień, żeby zamknięcie aplikacji w trakcie liczenia nie wznowiło śledzenia
            if (sessionId != null) repository.closeDaySession(sessionId)
            if (!isTracking) {
                _liveState.update {
                    it.copy(
                        isTrackingActive = false,
                        isPaused = false,
                        pauseStartTimeMillis = null,
                        isAutoSimulating = false,
                        currentSpeedKmh = 0.0
                    )
                }
            }
            try {
                if (sessionId != null) repository.recalculateSession(sessionId)
            } catch (e: Exception) {
                Log.e("LocationTrackingService", "Nie udało się wyliczyć przejazdów dnia", e)
            }

            // W trakcie liczenia można było znowu nacisnąć START – wtedy usługa działa dalej
            if (!isTracking) {
                try {
                    ServiceCompat.stopForeground(this@LocationTrackingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {}
                stopSelf()
            }
        }
    }

    private fun toggleAutoSimulation() {
        if (!isTracking) {
            startForegroundNotification("Śledzenie rozpoczęte", "Tryb symulacji trasy aktywny")
            startTracking()
        }

        if (autoSimulationJob?.isActive == true) {
            autoSimulationJob?.cancel()
            autoSimulationJob = null
            _liveState.update { it.copy(isAutoSimulating = false) }
        } else {
            _liveState.update { it.copy(isAutoSimulating = true) }
            autoSimulationJob = serviceScope.launch {
                while (isActive && isTracking) {
                    simulateStep()
                    delay(2000L)
                }
                _liveState.update { it.copy(isAutoSimulating = false) }
            }
        }
    }

    /** Co 30 s sprawdza grupę i pokazuje powiadomienie, gdy ktoś wyśle SOS. */
    private var sosWatchJob: Job? = null

    private fun startSosWatch() {
        sosWatchJob?.cancel()
        sosWatchJob = serviceScope.launch(Dispatchers.IO) {
            val repo = GroupShareRepository.get(applicationContext)
            while (isActive && isTracking) {
                if (repo.currentGroup != null) {
                    try {
                        repo.fetchGroup()?.let { com.example.data.share.GroupNotifier.process(applicationContext, it) }
                    } catch (_: Exception) {
                    }
                }
                delay(30_000L)
            }
        }
    }

    private fun startTicker() {
        startSosWatch()
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive && isTracking) {
                delay(1000L)
                if (!isPaused) {
                    val start = _liveState.value.startTimeMillis ?: System.currentTimeMillis()
                    val duration = (System.currentTimeMillis() - start - _liveState.value.breakMillis).coerceAtLeast(0L)

                    _liveState.update {
                        it.copy(trackingDurationMillis = duration)
                    }

                    // Periodically update notification text every few seconds
                    if ((duration / 1000) % 3 == 0L) {
                        updateNotification(
                            distMeters = _liveState.value.totalDistanceMeters,
                            durationMillis = duration,
                            speedKmh = _liveState.value.currentSpeedKmh
                        )
                    }
                } else {
                    // Trasa wstrzymana
                    updateNotification(
                        distMeters = _liveState.value.totalDistanceMeters,
                        durationMillis = _liveState.value.trackingDurationMillis,
                        speedKmh = 0.0
                    )
                }

                val now = System.currentTimeMillis()
                val gpsSilent = lastFixReceivedAt > 0 && now - lastFixReceivedAt >= MotionTracker.STALE_FIX_MS

                // W jeździe GPS przestał wysyłać odczyty (auto stoi, np. na światłach) – licznik pokazuje 0
                if (!isPaused && !isStationaryState && gpsSilent && _liveState.value.currentSpeedKmh > 0.0) {
                    motion.clearDisplay()
                    _liveState.update { it.copy(currentSpeedKmh = 0.0) }
                }

                // Oszczędzanie baterii: po minucie postoju rzadszy GPS (wraca do 4 s po ruszeniu)
                if (isPaused || isStationaryState || gpsSilent) stationarySeconds++ else stationarySeconds = 0
                if (stationarySeconds >= 60 && currentIntervalMs < 15000L) {
                    requestGpsUpdates(intervalMs = 15000L)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestGpsUpdates(intervalMs: Long) {
        currentIntervalMs = intervalMs

        val hasFine = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            Log.w("LocationTrackingService", "Missing location permissions")
            return
        }

        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)

            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY,
                intervalMs
            ).apply {
                setMinUpdateDistanceMeters(4.0f)
                setMinUpdateIntervalMillis((intervalMs / 2).coerceAtLeast(1500L))
                setWaitForAccurateLocation(false)
            }.build()

            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (e: Exception) {
            Log.e("LocationTrackingService", "Error requesting location updates", e)
        }
    }

    private fun handleNewLocation(location: Location) {
        val sessionId = currentSessionId ?: return
        val now = System.currentTimeMillis()

        // Udostępnianie pozycji grupie (najwyżej co 15 s, także w czasie pauzy)
        serviceScope.launch(Dispatchers.IO) {
            try {
                GroupShareRepository.get(applicationContext).maybePushLocation(location)
            } catch (_: Exception) {}
        }

        // 0. Gdy trasa jest wstrzymana (pauza): aktualizujemy jedynie pozycję dla mapy, bez zapisu do bazy i bez naliczania km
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

        // 1. Filtr dokładności GPS: odrzucenie punktów o niepewności > 35m (np. skoki sieci komórkowej/WiFi)
        if (location.hasAccuracy() && location.accuracy > 35.0f) {
            Log.d("LocationTrackingService", "Pominięto punkt GPS o niskiej dokładności: ${location.accuracy}m")
            return
        }

        lastFixReceivedAt = now
        val fix = MotionTracker.Fix(
            latitude = location.latitude,
            longitude = location.longitude,
            timeMillis = if (location.time > 0) location.time else now,
            reportedSpeedKmh = if (location.hasSpeed()) location.speed * 3.6 else null,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else null
        )
        val speedKmh = motion.speedOf(fix)

        // Trasa na dziś: zaliczenie punktu po podjechaniu na kilkanaście metrów (bez dotykania telefonu)
        routeWatcher.onLocation(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracy = if (location.hasAccuracy()) location.accuracy else null,
            speedKmh = speedKmh
        )

        // Jazda po postoju: wracamy do częstych odczytów GPS
        if (speedKmh >= 5.0 && currentIntervalMs > 4000L) {
            stationarySeconds = 0
            requestGpsUpdates(intervalMs = 4000L)
        }

        // 2. Obsługa kotwicy postojowej (Stationary Anchor / Deadband Filter):
        val anchor = stationaryAnchor
        if (anchor == null) {
            stationaryAnchor = location
            lastLocation = location
            isStationaryState = true
        } else {
            val distFromAnchor = TripAndPlaceDetector.calculateDistance(
                anchor.latitude, anchor.longitude,
                location.latitude, location.longitude
            )

            if (isStationaryState) {
                // Jeśli jesteśmy na postoju (w domu, biurze, na parkingu) i nowy punkt jest w obrębie 25m lub ma małą prędkość:
                if (distFromAnchor < 25.0 && speedKmh < 3.0) {
                    // Pływanie GPS na postoju – aktualizujemy tylko bieżący znacznik na żywo, BEZ naliczania dystansu i BEZ zapisywania zygzaka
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
                } else if (distFromAnchor >= 25.0 && (speedKmh >= 2.5 || distFromAnchor >= 40.0)) {
                    // Wykryto rzeczywiste ruszenie w trasę!
                    isStationaryState = false
                    stationaryAnchor = null
                    lastLocation = location
                    stationarySeconds = 0
                    motion.startMoving(fix.timeMillis)
                    if (currentIntervalMs > 4000L) requestGpsUpdates(intervalMs = 4000L)
                } else {
                    // Niejednoznaczny szum na granicy – ignoruj
                    return
                }
            } else {
                // Aktualnie w ruchu: postój dopiero, gdy przez 15 s nie było ani jednego szybszego odczytu
                if (motion.isStopConfirmed(fix, speedKmh)) {
                    isStationaryState = true
                    stationaryAnchor = location
                }
            }
        }

        var distanceDelta = 0.0
        val last = lastLocation
        if (last != null && !isStationaryState) {
            distanceDelta = TripAndPlaceDetector.calculateDistance(
                last.latitude, last.longitude,
                location.latitude, location.longitude
            )

            // 3. Filtr anomalnych skoków (teleportacji GPS): odrzucenie punktów o nierealnej prędkości (> 180 km/h)
            val timeDeltaSec = ((location.time - last.time) / 1000.0).coerceAtLeast(0.5)
            val calculatedSpeedKmh = (distanceDelta / timeDeltaSec) * 3.6
            if (calculatedSpeedKmh > 180.0 && distanceDelta > 120.0) {
                Log.w("LocationTrackingService", "Odrzucono anomalię/odskok GPS: prędkość $calculatedSpeedKmh km/h, skok: ${distanceDelta}m")
                return
            }

            // 4. Filtr mikroszumu: ignoruj skoki < 3.0m przy znikomej prędkości
            if (distanceDelta < 3.0 && speedKmh < 1.0) {
                return
            }
        }
        lastLocation = location
        val shownSpeedKmh = if (isStationaryState) 0.0 else motion.displaySpeed(speedKmh)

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

            // Update recent points buffer IMMEDIATELY for UI map
            _recentPoints.update { currentList ->
                (currentList + point).takeLast(500)
            }

            // Update live metrics IMMEDIATELY (no delay for network reverse geocoding)
            _liveState.update { current ->
                current.copy(
                    currentLatitude = location.latitude,
                    currentLongitude = location.longitude,
                    currentAccuracy = location.accuracy,
                    currentSpeedKmh = shownSpeedKmh,
                    currentBearing = location.bearing,
                    currentAltitude = if (location.hasAltitude()) location.altitude else null,
                    totalDistanceMeters = current.totalDistanceMeters + distanceDelta,
                    lastUpdateMillis = now,
                    pointsCount = current.pointsCount + 1
                )
            }

            // Adres bieżący: pytamy Nominatim tylko co jakiś czas (zasady OSM: maks. 1 zapytanie/s),
            // a nie przy każdym odczycie GPS.
            if (shouldRefreshLiveAddress(location, now)) {
                lastLiveGeocodeLocation = location
                lastLiveGeocodeAt = now
                liveGeocodeJob = launch(Dispatchers.IO) {
                    try {
                        val addressName = repository.geocoder.getPlaceName(location.latitude, location.longitude)
                        _liveState.update { it.copy(currentAddress = addressName) }
                    } catch (_: Exception) {}
                }
            }
        }
    }

    // Warsaw street nodes for realistic driving simulation along actual streets
    private val streetNodes = listOf(
        Pair(52.2297, 21.0122), // Al. Jerozolimskie / Marszałkowska (Rotunda)
        Pair(52.2315, 21.0115), // Marszałkowska / Widok
        Pair(52.2352, 21.0084), // Marszałkowska / Świętokrzyska
        Pair(52.2398, 21.0041), // Marszałkowska / Królewska
        Pair(52.2435, 21.0006), // Plac Bankowy
        Pair(52.2415, 20.9950), // Al. Solidarności / Al. Jana Pawła II (Kino Femina)
        Pair(52.2370, 20.9965), // Al. Jana Pawła II / Grzybowska
        Pair(52.2325, 20.9982), // Al. Jana Pawła II / Rondo ONZ
        Pair(52.2320, 20.9850), // Prosta / Rondo Daszyńskiego
        Pair(52.2280, 20.9870), // Towarowa / Plac Zawiszy
        Pair(52.2275, 20.9990), // Al. Jerozolimskie / Dworzec Centralny
        Pair(52.2297, 21.0122)  // Powrót do Rotundy
    )
    private var currentStreetNodeIndex = 0
    private var streetSegmentProgress = 0.0

    private fun simulateStep() {
        if (isPaused) return
        val sessionId = currentSessionId
        if (sessionId == null) {
            startTracking()
            return
        }

        val fromNode = streetNodes[currentStreetNodeIndex]
        val nextIndex = (currentStreetNodeIndex + 1) % streetNodes.size
        val toNode = streetNodes[nextIndex]

        // Progress along the street segment (~30-40m per step)
        streetSegmentProgress += 0.12
        if (streetSegmentProgress >= 1.0) {
            streetSegmentProgress = 0.0
            currentStreetNodeIndex = nextIndex
        }

        val curLat = fromNode.first + (toNode.first - fromNode.first) * streetSegmentProgress
        val curLon = fromNode.second + (toNode.second - fromNode.second) * streetSegmentProgress

        val dLat = toNode.first - fromNode.first
        val dLon = (toNode.second - fromNode.second) * Math.cos(Math.toRadians(curLat))
        val targetBearing = Math.toDegrees(Math.atan2(dLon, dLat)).toFloat()
        val bearingNorm = if (targetBearing < 0) targetBearing + 360f else targetBearing

        val loc = Location("simulation").apply {
            latitude = curLat
            longitude = curLon
            accuracy = 3.0f
            speed = 11.5f + (Math.random() * 2.0f).toFloat() // ~45 km/h driving speed
            bearing = bearingNorm
            altitude = 112.0
            time = System.currentTimeMillis()
        }
        handleNewLocation(loc)
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "GeoTracker::LocationTrackingWakeLock"
                ).apply {
                    setReferenceCounted(false)
                    acquire(24 * 60 * 60 * 1000L)
                }
            }
        } catch (e: Exception) {
            Log.w("LocationTrackingService", "Failed to acquire wake lock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
            wakeLock = null
        } catch (e: Exception) {
            Log.w("LocationTrackingService", "Failed to release wake lock", e)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Śledzenie lokalizacji GPS",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Informuje o aktywnym całodziennym rejestrowaniu trasy GPS"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun startForegroundNotification(title: String, text: String) {
        val notification = buildNotification(title, text)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val hasFine = ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val hasCoarse = ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (hasFine || hasCoarse) {
                    try {
                        ServiceCompat.startForeground(
                            this,
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                        )
                    } catch (sec: SecurityException) {
                        Log.w("LocationTrackingService", "SecurityException starting FGS with type location, falling back to standard startForeground", sec)
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (inner: Exception) {
                Log.e("LocationTrackingService", "Failed to start foreground service", inner)
            }
        }
    }

    private fun updateNotification(distMeters: Double, durationMillis: Long, speedKmh: Double) {
        try {
            val distKm = distMeters / 1000.0
            val seconds = (durationMillis / 1000) % 60
            val minutes = (durationMillis / (1000 * 60)) % 60
            val hours = durationMillis / (1000 * 60 * 60)
            val timeFormatted = String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
            val distFormatted = String.format(Locale.getDefault(), "%.2f km", distKm)
            val speedFormatted = String.format(Locale.getDefault(), "%.1f km/h", speedKmh)

            val text = "$distFormatted • $timeFormatted • $speedFormatted"
            val notification = buildNotification("Śledzenie aktywne", text)

            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {}
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, LocationTrackingService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseOrResumeIntent = Intent(this, LocationTrackingService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val pauseOrResumePendingIntent = PendingIntent.getService(
            this,
            2,
            pauseOrResumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val displayTitle = if (isPaused) "Trasa wstrzymana (PAUZA)" else title
        val displayText = if (isPaused) "Pauza • $text" else text

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(displayTitle)
            .setContentText(displayText)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                if (isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (isPaused) "Wznów" else "Pauza",
                pauseOrResumePendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Zatrzymaj",
                stopPendingIntent
            )
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopTracking()
        super.onDestroy()
    }
}
