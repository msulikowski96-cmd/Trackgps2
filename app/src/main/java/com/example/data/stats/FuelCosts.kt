package com.example.data.stats

import android.content.Context

/** Spalanie i cena paliwa ustawione przez kierowcę. */
data class FuelSettings(val litersPer100Km: Double, val pricePerLiter: Double) {
    val isValid: Boolean get() = litersPer100Km in 1.0..40.0 && pricePerLiter in 0.5..30.0
}

/** Koszt paliwa dla przejechanego dystansu. */
data class FuelCost(val km: Double, val liters: Double, val cost: Double) {
    val costPerKm: Double get() = if (km > 0) cost / km else 0.0
}

object FuelCosts {
    private const val PREFS = "fuel_settings"

    fun load(context: Context): FuelSettings? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains("l100")) return null
        return FuelSettings(p.getFloat("l100", 0f).toDouble(), p.getFloat("price", 0f).toDouble()).takeIf { it.isValid }
    }

    fun save(context: Context, settings: FuelSettings?) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (settings == null) p.clear() else p.putFloat("l100", settings.litersPer100Km.toFloat()).putFloat("price", settings.pricePerLiter.toFloat())
        p.apply()
    }

    fun cost(km: Double, settings: FuelSettings): FuelCost {
        val liters = km * settings.litersPer100Km / 100.0
        return FuelCost(km, liters, liters * settings.pricePerLiter)
    }

    /**
     * Kilometry samochodem z okresu: przejazdy rozpoznane jako jazda autem, a gdy ich nie ma
     * (np. stare dni bez rozpoznania), cały dystans.
     */
    fun carKm(stats: PeriodStats): Double =
        stats.kmByMode.firstOrNull { it.first == "CAR" }?.second?.takeIf { it > 0.05 } ?: stats.totalKm

    /** „6,5” albo „6.5” → 6.5. */
    fun parse(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
}
