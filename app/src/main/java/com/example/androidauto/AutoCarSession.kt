package com.example.androidauto

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.model.Action
import androidx.car.app.model.Alert
import androidx.car.app.model.CarText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.androidauto.screens.AutoNavigationHomeScreen
import com.example.androidauto.screens.AutoPermissionsScreen
import com.example.data.safety.AlertLevel
import com.example.ui.theme.HazardColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Sesja Android Auto: zarządza cyklem życia ekranu samochodu, powierzchnią mapy,
 * uprawnieniami GPS oraz alertami radarowymi na ekranie nawigacji.
 */
class AutoCarSession : Session() {

    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var bridge: AutoCarDataBridge
    private lateinit var surfaceRenderer: AutoMapSurfaceRenderer
    private var lastAlertHazardId: Long? = null
    private var nextAlertId: Int = 100

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                bridge = AutoCarDataBridge(carContext, sessionScope)
                surfaceRenderer = AutoMapSurfaceRenderer(carContext, bridge)
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceRenderer)
                observeCameraPopupAlerts()
            }

            override fun onDestroy(owner: LifecycleOwner) {
                if (::surfaceRenderer.isInitialized) {
                    surfaceRenderer.destroy()
                }
                bridge.destroy()
                sessionScope.cancel()
            }
        })
    }

    override fun onCreateScreen(intent: Intent): Screen {
        handleGeoIntent(intent)
        val home = AutoNavigationHomeScreen(carContext, bridge, surfaceRenderer)
        val hasFine = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            carContext.getCarService(ScreenManager::class.java).push(home)
            return AutoPermissionsScreen(carContext, bridge)
        }
        return home
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleGeoIntent(intent)
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        super.onCarConfigurationChanged(newConfiguration)
        if (::surfaceRenderer.isInitialized) {
            surfaceRenderer.redraw()
        }
    }

    private fun handleGeoIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "geo") return
        val coords = uri.schemeSpecificPart.substringBefore('?').split(',')
        if (coords.size < 2) return
        val lat = coords[0].toDoubleOrNull() ?: return
        val lon = coords[1].toDoubleOrNull() ?: return
        val label = uri.getQueryParameter("q")?.takeIf { it.isNotBlank() } ?: "Cel z mapy"
        if (::bridge.isInitialized) {
            bridge.startNavigation(
                AutoNavTarget(
                    title = label,
                    subtitle = String.format("%.5f, %.5f", lat, lon),
                    latitude = lat,
                    longitude = lon
                )
            )
        }
    }

    private fun observeCameraPopupAlerts() {
        sessionScope.launch {
            bridge.snapshot.collect { snap ->
                val alert = snap.activeCameraAlert
                if (alert == null) {
                    lastAlertHazardId = null
                    return@collect
                }
                if (alert.alertLevel == AlertLevel.INFO) return@collect
                if (lastAlertHazardId == alert.hazard.id) return@collect

                lastAlertHazardId = alert.hazard.id
                val id = nextAlertId++
                val title = "Uwaga: " + alert.headline("${alert.distanceMeters.roundToInt()} m")
                val carAlert = Alert.Builder(id, CarText.create(title), 8_000L)
                    .setSubtitle(CarText.create(alert.hazard.description))
                    .setIcon(
                        AutoDesign.badge(
                            if (alert.hazard.isSpeedCamera) Icons.Default.CameraAlt else AutoDashboardPainter.hazardIcon(alert.hazard.type),
                            background = HazardColors.forType(alert.hazard.type)
                        )
                    )
                    .addAction(
                        Action.Builder()
                            .setTitle("OK")
                            .setOnClickListener {
                                try {
                                    carContext.getCarService(AppManager::class.java).dismissAlert(id)
                                } catch (_: Exception) {
                                }
                            }
                            .build()
                    )
                    .build()
                try {
                    carContext.getCarService(AppManager::class.java).showAlert(carAlert)
                } catch (_: Exception) {
                }
            }
        }
    }
}
