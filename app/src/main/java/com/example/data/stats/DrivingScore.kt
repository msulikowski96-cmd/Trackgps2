package com.example.data.stats

import com.example.data.model.LocationPointEntity
import java.util.Calendar
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Wynik oceny stylu jazdy jednego dnia (albo kilku dni razem). */
data class DrivingScore(
    /** 0–100, im więcej tym spokojniej i bezpieczniej. */
    val score: Int,
    /** Kilometry przejechane w ruchu (bez postojów i odskoków GPS). */
    val drivenKm: Double,
    val harshBrakings: Int,
    val harshAccelerations: Int,
    /** Sekundy jazdy powyżej [DrivingScoreCalculator.VERY_HIGH_SPEED_KMH]. */
    val highSpeedSeconds: Long,
    /** Sekundy jazdy w ruchu. */
    val drivingSeconds: Long,
    /** Sekundy jazdy nocą (22:00–5:00) – tylko informacja, bez kary. */
    val nightSeconds: Long,
    val maxSpeedKmh: Double,
) {
    val label: String
        get() = when {
            score >= 90 -> "Wzorowo"
            score >= 75 -> "Dobrze"
            score >= 60 -> "Może być płynniej"
            else -> "Ryzykownie"
        }

    val highSpeedShare: Double get() = if (drivingSeconds == 0L) 0.0 else highSpeedSeconds.toDouble() / drivingSeconds

    /** Najważniejsza podpowiedź – od tego, co najbardziej obniżyło wynik. */
    val tip: String
        get() {
            val perBrake = DrivingScoreCalculator.eventsPer100Km(harshBrakings, drivenKm)
            val perAccel = DrivingScoreCalculator.eventsPer100Km(harshAccelerations, drivenKm)
            return when {
                score >= 90 -> "Płynna, spokojna jazda – tak trzymaj!"
                highSpeedShare > 0.05 && highSpeedShare * 150 > max(perBrake, perAccel) * 3 ->
                    "Sporo jazdy powyżej ${DrivingScoreCalculator.VERY_HIGH_SPEED_KMH} km/h – zwolnij, oszczędzisz też paliwo."
                perBrake >= perAccel -> "Gwałtowne hamowania – zostawiaj większy odstęp i wcześniej zdejmuj nogę z gazu."
                else -> "Gwałtowne przyspieszenia – ruszaj łagodniej, spalisz mniej paliwa."
            }
        }
}

/**
 * Ocena stylu jazdy z zapisanych punktów GPS.
 *
 * - gwałtowne hamowanie: opóźnienie ≥ 3,5 m/s² (ok. 0,36 g),
 * - gwałtowne przyspieszenie: ≥ 3,0 m/s²,
 * - bardzo duża prędkość: powyżej 140 km/h (aplikacja nie zna ograniczeń na drodze),
 * - pomiary z kilku kolejnych punktów liczą się jako jedno zdarzenie.
 * Punkty niedokładne (> 30 m) i z dużą przerwą w czasie są pomijane.
 */
object DrivingScoreCalculator {

    const val HARSH_BRAKE_MS2 = 3.5
    const val HARSH_ACCEL_MS2 = 3.0
    const val VERY_HIGH_SPEED_KMH = 140

    private const val MAX_ACCURACY_M = 30f
    private const val MIN_DT_S = 0.8
    private const val MAX_DT_S = 10.0
    /** Poniżej tej prędkości (m/s) uznajemy, że auto stoi. */
    private const val MOVING_MS = 2.0
    /** Niemożliwe dla auta – to odskok GPS, pomijamy. */
    private const val MAX_PLAUSIBLE_ACCEL = 12.0
    private const val EVENT_GAP_MS = 5_000L
    private const val MIN_KM_FOR_SCORE = 1.0

    fun eventsPer100Km(events: Int, km: Double): Double = events * 100.0 / max(km, 10.0)

    /** null, gdy przejechano za mało, żeby ocena miała sens. */
    fun calculate(points: List<LocationPointEntity>): DrivingScore? {
        val pts = points.filter { it.accuracy <= MAX_ACCURACY_M }.sortedBy { it.timestamp }
        if (pts.size < 3) return null

        var km = 0.0
        var drivingS = 0.0
        var highS = 0.0
        var nightS = 0.0
        var maxKmh = 0.0
        var brakes = 0
        var accels = 0
        var lastBrakeAt = Long.MIN_VALUE / 2
        var lastAccelAt = Long.MIN_VALUE / 2
        val cal = Calendar.getInstance()

        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val dt = (b.timestamp - a.timestamp) / 1000.0
            if (dt < MIN_DT_S || dt > MAX_DT_S) continue
            val distM = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)
            // Prędkość z GPS, a gdy jej brak – z odległości między punktami
            val v1 = if (a.speed > 0f) a.speed.toDouble() else distM / dt
            val v2 = if (b.speed > 0f) b.speed.toDouble() else distM / dt
            if (max(v1, v2) < MOVING_MS) continue

            val accel = (v2 - v1) / dt
            if (kotlin.math.abs(accel) > MAX_PLAUSIBLE_ACCEL) continue

            km += distM / 1000.0
            drivingS += dt
            val kmh = v2 * 3.6
            maxKmh = max(maxKmh, kmh)
            if (kmh > VERY_HIGH_SPEED_KMH) highS += dt
            cal.timeInMillis = b.timestamp
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            if (hour >= 22 || hour < 5) nightS += dt

            if (accel <= -HARSH_BRAKE_MS2 && b.timestamp - lastBrakeAt > EVENT_GAP_MS) {
                brakes++
                lastBrakeAt = b.timestamp
            } else if (accel <= -HARSH_BRAKE_MS2) {
                lastBrakeAt = b.timestamp
            }
            if (accel >= HARSH_ACCEL_MS2 && b.timestamp - lastAccelAt > EVENT_GAP_MS) {
                accels++
                lastAccelAt = b.timestamp
            } else if (accel >= HARSH_ACCEL_MS2) {
                lastAccelAt = b.timestamp
            }
        }
        if (km < MIN_KM_FOR_SCORE) return null

        val eventPenalty = min(50.0, (eventsPer100Km(brakes, km) + 0.7 * eventsPer100Km(accels, km)) * 3.0)
        val speedPenalty = min(30.0, (if (drivingS > 0) highS / drivingS else 0.0) * 150.0)
        val score = (100.0 - eventPenalty - speedPenalty).coerceIn(0.0, 100.0).roundToInt()

        return DrivingScore(
            score = score,
            drivenKm = km,
            harshBrakings = brakes,
            harshAccelerations = accels,
            highSpeedSeconds = highS.toLong(),
            drivingSeconds = drivingS.toLong(),
            nightSeconds = nightS.toLong(),
            maxSpeedKmh = maxKmh,
        )
    }

    /** Średnia ważona kilometrami (np. tydzień z kilku dni). */
    fun combine(scores: List<DrivingScore>): DrivingScore? {
        if (scores.isEmpty()) return null
        val km = scores.sumOf { it.drivenKm }
        if (km <= 0) return null
        return DrivingScore(
            score = (scores.sumOf { it.score * it.drivenKm } / km).roundToInt(),
            drivenKm = km,
            harshBrakings = scores.sumOf { it.harshBrakings },
            harshAccelerations = scores.sumOf { it.harshAccelerations },
            highSpeedSeconds = scores.sumOf { it.highSpeedSeconds },
            drivingSeconds = scores.sumOf { it.drivingSeconds },
            nightSeconds = scores.sumOf { it.nightSeconds },
            maxSpeedKmh = scores.maxOf { it.maxSpeedKmh },
        )
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(h))
    }
}
