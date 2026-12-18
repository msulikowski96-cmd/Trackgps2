package com.example.androidauto.screens

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.androidauto.AutoCarDataBridge
import java.util.Locale
import kotlin.math.roundToInt

/** Automatycznie odświeża widoczny ekran Android Auto przy każdej zmianie danych aplikacji. */
fun Screen.bindBridgeLifecycle(bridge: AutoCarDataBridge, onStartExtra: () -> Unit = {}) {
    val listener: () -> Unit = { invalidate() }
    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            bridge.addChangeListener(listener)
            onStartExtra()
            invalidate()
        }

        override fun onStop(owner: LifecycleOwner) {
            bridge.removeChangeListener(listener)
        }
    })
}

/** Bezpiecznie odczytuje poziom API Android Auto (przed zakończeniem handshake zwraca 1). */
fun CarContext.safeCarAppApiLevel(): Int = try {
    carAppApiLevel
} catch (_: IllegalStateException) {
    1
}

/** Maksymalna liczba wierszy listy obsługiwana przez bieżący ekran samochodu. */
fun Screen.safeListLimit(defaultMin: Int = 6): Int {
    if (carContext.safeCarAppApiLevel() < 2) return defaultMin
    return try {
        val mgr = carContext.getCarService(ConstraintManager::class.java)
        mgr.getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST).coerceAtLeast(defaultMin)
    } catch (_: Exception) {
        defaultMin
    }
}

fun carIcon(context: CarContext, drawableRes: Int): CarIcon =
    CarIcon.Builder(IconCompat.createWithResource(context, drawableRes)).build()

fun formatCarDistance(meters: Double): String = when {
    meters < 1000.0 -> "${meters.roundToInt()} m"
    else -> String.format(Locale.getDefault(), "%.1f km", meters / 1000.0)
}

fun formatCarDuration(millis: Long): String {
    val totalMin = (millis / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h > 0) "${h}h ${m}m" else "${m} min"
}

fun backAction(): Action = Action.BACK
