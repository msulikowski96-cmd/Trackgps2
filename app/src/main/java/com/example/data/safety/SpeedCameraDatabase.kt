package com.example.data.safety

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import com.example.data.model.RoadHazardEntity
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class ActiveCameraAlert(
    val hazard: RoadHazardEntity,
    val distanceMeters: Double,
    val isAhead: Boolean,
    val speedLimit: Int,
    val currentSpeedKmh: Double,
    val isSpeeding: Boolean,
    val alertLevel: AlertLevel
) {
    /** Opis ostrzeżenia zależny od typu: fotoradar z limitem albo np. „Kontrola drogowa”. */
    fun headline(distanceText: String): String =
        if (hazard.isSpeedCamera) "Limit $speedLimit km/h za $distanceText"
        else "${hazard.displayLabel} za $distanceText"
}

enum class AlertLevel {
    INFO,    // 600m - 1000m
    WARNING, // 200m - 600m
    CRITICAL // < 200m or speeding near camera
}

object SpeedCameraDatabase {

    /**
     * Baza stacjonarnych fotoradarów CANARD, odcinkowych pomiarów prędkości (OPP)
     * oraz kamer na czerwonym świetle w Polsce.
     */
    val BUILT_IN_CAMERAS: List<RoadHazardEntity> = listOf(
        // --- WARSZAWA I OKOLICE ---
        RoadHazardEntity(101, "AVERAGE_SPEED_ZONE", 52.1462, 21.0503, 80, "Odcinkowy pomiar prędkości – Tunel S2 Ursynów", 0),
        RoadHazardEntity(102, "AVERAGE_SPEED_ZONE", 52.2612, 20.9312, 120, "Odcinkowy pomiar prędkości – S8 Konotopa - Bemowo", 0),
        RoadHazardEntity(103, "SPEED_CAMERA", 52.2690, 21.0010, 80, "Fotoradar CANARD – Trasa Toruńska S8", 0),
        RoadHazardEntity(104, "SPEED_CAMERA", 52.2356, 21.0425, 50, "Fotoradar CANARD – Wybrzeże Szczecińskie", 0),
        RoadHazardEntity(105, "SPEED_CAMERA", 52.2023, 20.9421, 60, "Fotoradar CANARD – Al. Krakowska", 0),
        RoadHazardEntity(106, "SPEED_CAMERA", 52.2155, 20.9922, 50, "Fotoradar CANARD – Al. Niepodległości / Batorego", 0),
        RoadHazardEntity(107, "SPEED_CAMERA", 52.2851, 20.9620, 50, "Fotoradar CANARD – Wisłostrada (Pułkowa)", 0),
        RoadHazardEntity(108, "RED_LIGHT_CAMERA", 52.2380, 21.0020, 50, "Kamera na czerwone światło – Pl. Bankowy", 0),
        RoadHazardEntity(109, "SPEED_CAMERA", 52.1790, 21.0250, 50, "Fotoradar CANARD – ul. Sobieskiego", 0),
        RoadHazardEntity(110, "SPEED_CAMERA", 52.2280, 21.2320, 50, "Fotoradar CANARD – Zakręt DK17", 0),
        RoadHazardEntity(111, "SPEED_CAMERA", 52.0230, 21.3520, 50, "Fotoradar CANARD – Człekówka DK50", 0),
        RoadHazardEntity(112, "SPEED_CAMERA", 52.0620, 21.4920, 50, "Fotoradar CANARD – Kołbiel DK50", 0),
        RoadHazardEntity(113, "AVERAGE_SPEED_ZONE", 51.9820, 20.8520, 120, "Odcinkowy pomiar prędkości – S7 Tarczyn", 0),
        RoadHazardEntity(114, "SPEED_CAMERA", 52.3420, 20.9120, 50, "Fotoradar CANARD – Łomianki DK7", 0),
        RoadHazardEntity(115, "SPEED_CAMERA", 52.6280, 20.3720, 50, "Fotoradar CANARD – Płońsk DK7", 0),

        // --- KRAKÓW I MAŁOPOLSKA ---
        RoadHazardEntity(201, "AVERAGE_SPEED_ZONE", 49.6820, 19.9620, 100, "Odcinkowy pomiar – Tunel S7 Zakopianka", 0),
        RoadHazardEntity(202, "SPEED_CAMERA", 50.0820, 19.9820, 50, "Fotoradar CANARD – Al. Andersa Kraków", 0),
        RoadHazardEntity(203, "SPEED_CAMERA", 50.0150, 19.9230, 70, "Fotoradar CANARD – ul. Zakopiańska Kraków", 0),
        RoadHazardEntity(204, "SPEED_CAMERA", 50.0910, 19.9320, 50, "Fotoradar CANARD – ul. Opolska Kraków", 0),
        RoadHazardEntity(205, "SPEED_CAMERA", 50.1520, 19.9720, 50, "Fotoradar CANARD – Michałowice DK7", 0),
        RoadHazardEntity(206, "RED_LIGHT_CAMERA", 50.0630, 19.9540, 50, "Kamera na czerwone światło – Rondo Mogilskie", 0),
        RoadHazardEntity(207, "SPEED_CAMERA", 49.9920, 20.0620, 70, "Fotoradar CANARD – Wieliczka DK94", 0),
        RoadHazardEntity(208, "SPEED_CAMERA", 49.5820, 19.9520, 70, "Fotoradar CANARD – Rabka-Zdrój DK7", 0),

        // --- ŚLĄSK, KATOWICE I AUTOSTRADA A4 ---
        RoadHazardEntity(301, "AVERAGE_SPEED_ZONE", 51.0520, 16.7120, 110, "Odcinkowy pomiar prędkości – A4 Kostomłoty - Kąty Wr.", 0),
        RoadHazardEntity(302, "SPEED_CAMERA", 50.2720, 18.9620, 80, "Fotoradar CANARD – DTŚ Katowice", 0),
        RoadHazardEntity(303, "SPEED_CAMERA", 50.1120, 18.9920, 70, "Fotoradar CANARD – Tychy DK86", 0),
        RoadHazardEntity(304, "SPEED_CAMERA", 49.9820, 18.9520, 70, "Fotoradar CANARD – Pszczyna DK1", 0),
        RoadHazardEntity(305, "AVERAGE_SPEED_ZONE", 50.4720, 19.0820, 100, "Odcinkowy pomiar – S1 Pyrzowice", 0),
        RoadHazardEntity(306, "SPEED_CAMERA", 50.3120, 19.1620, 70, "Fotoradar CANARD – Dąbrowa Górnicza DK94", 0),

        // --- DOLNY ŚLĄSK I WROCŁAW ---
        RoadHazardEntity(401, "SPEED_CAMERA", 51.1320, 17.0920, 50, "Fotoradar CANARD – Al. Sobieskiego Wrocław", 0),
        RoadHazardEntity(402, "SPEED_CAMERA", 51.0820, 17.0220, 50, "Fotoradar CANARD – ul. Ślężna Wrocław", 0),
        RoadHazardEntity(403, "SPEED_CAMERA", 51.0620, 16.9820, 50, "Fotoradar CANARD – Al. Karkonoska Wrocław", 0),
        RoadHazardEntity(404, "RED_LIGHT_CAMERA", 51.1120, 17.0220, 50, "Kamera na czerwone światło – Pl. Dominikański", 0),

        // --- WIELKOPOLSKA I POZNAŃ ---
        RoadHazardEntity(501, "AVERAGE_SPEED_ZONE", 52.3820, 16.7520, 120, "Odcinkowy pomiar prędkości – S11 Dąbrówka", 0),
        RoadHazardEntity(502, "SPEED_CAMERA", 52.3840, 16.9210, 50, "Fotoradar CANARD – ul. Hetmańska Poznań", 0),
        RoadHazardEntity(503, "SPEED_CAMERA", 52.4220, 16.8520, 50, "Fotoradar CANARD – ul. Dąbrowskiego Poznań", 0),
        RoadHazardEntity(504, "SPEED_CAMERA", 52.4620, 16.6620, 70, "Fotoradar CANARD – Tarnowo Podgórne DK92", 0),

        // --- TRÓJMIASTO (GDAŃSK, GDYNIA) ---
        RoadHazardEntity(601, "AVERAGE_SPEED_ZONE", 54.3620, 18.6820, 70, "Odcinkowy pomiar – Tunel pod Martwą Wisłą Gdańsk", 0),
        RoadHazardEntity(602, "SPEED_CAMERA", 54.3920, 18.5820, 50, "Fotoradar CANARD – Al. Grunwaldzka Gdańsk", 0),
        RoadHazardEntity(603, "SPEED_CAMERA", 54.5220, 18.4920, 50, "Fotoradar CANARD – ul. Morska Gdynia", 0),
        RoadHazardEntity(604, "SPEED_CAMERA", 54.3220, 18.5420, 70, "Fotoradar CANARD – Al. Armii Krajowej Gdańsk", 0),

        // --- ŁÓDŹ I AUTOSTRADA A1 ---
        RoadHazardEntity(701, "AVERAGE_SPEED_ZONE", 51.2120, 19.5120, 140, "Odcinkowy pomiar – A1 Kamieńsk - Radomsko", 0),
        RoadHazardEntity(702, "AVERAGE_SPEED_ZONE", 51.6120, 19.6120, 140, "Odcinkowy pomiar – A1 Tuszyn - Piotrków Tryb.", 0),
        RoadHazardEntity(703, "SPEED_CAMERA", 51.7820, 19.4320, 50, "Fotoradar CANARD – Al. Włókniarzy Łódź", 0),
        RoadHazardEntity(704, "SPEED_CAMERA", 51.7220, 19.4520, 50, "Fotoradar CANARD – ul. Pabianicka Łódź", 0),

        // --- INNE DUŻE MIASTA ---
        RoadHazardEntity(801, "SPEED_CAMERA", 51.2420, 22.5620, 50, "Fotoradar CANARD – Al. Solidarności Lublin", 0),
        RoadHazardEntity(802, "SPEED_CAMERA", 53.1320, 23.1620, 50, "Fotoradar CANARD – Al. Jana Pawła II Białystok", 0),
        RoadHazardEntity(803, "SPEED_CAMERA", 50.0420, 21.9920, 50, "Fotoradar CANARD – Al. Powstańców Warszawy Rzeszów", 0),
        RoadHazardEntity(804, "SPEED_CAMERA", 53.4220, 14.5520, 50, "Fotoradar CANARD – ul. Gdańska Szczecin", 0),
        RoadHazardEntity(805, "SPEED_CAMERA", 53.1220, 18.0120, 50, "Fotoradar CANARD – ul. Fordońska Bydgoszcz", 0),
        RoadHazardEntity(806, "SPEED_CAMERA", 53.0220, 18.6120, 50, "Fotoradar CANARD – Szosa Lubicka Toruń", 0),
        RoadHazardEntity(807, "SPEED_CAMERA", 50.8720, 20.6320, 50, "Fotoradar CANARD – ul. Krakowska Kielce", 0)
    )

    /** Oblicza odległość w metrach między dwoma punktami GPS (Haversine). */
    fun calculateDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0 // promień Ziemi w metrach
        val dLat = (lat2 - lat1) * PI / 180.0
        val dLon = (lon2 - lon1) * PI / 180.0
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }

    /** Oblicza azymut (bearing w stopniach 0..360) z punktu 1 do punktu 2. */
    fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val phi1 = lat1 * PI / 180.0
        val phi2 = lat2 * PI / 180.0
        val deltaLambda = (lon2 - lon1) * PI / 180.0
        val y = sin(deltaLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
        val theta = atan2(y, x)
        return ((theta * 180.0 / PI + 360.0) % 360.0).toFloat()
    }

    /** Sprawdza, czy przeszkoda znajduje się przed kierowcą (z tolerancją kąta). */
    fun isAhead(driverBearing: Float, hazardBearing: Float, maxAngleDiff: Float = 75f): Boolean {
        if (driverBearing < 0f) return true // ujemny = brak kierunku (np. niska prędkość) - ostrzegaj dookólnie
        var diff = Math.abs(driverBearing - hazardBearing)
        if (diff > 180f) diff = 360f - diff
        return diff <= maxAngleDiff
    }

    /**
     * Wyszukuje najbliższy fotoradar lub zgłoszone zagrożenie w odległości do maxDistanceMeters (domyślnie 1000m).
     */
    fun findNearestHazard(
        currentLat: Double?,
        currentLon: Double?,
        currentBearing: Float,
        currentSpeedKmh: Double,
        allHazards: List<RoadHazardEntity>,
        maxDistanceMeters: Double = 1000.0
    ): ActiveCameraAlert? {
        if (currentLat == null || currentLon == null) return null

        var bestAlert: ActiveCameraAlert? = null
        var minDistance = maxDistanceMeters

        for (hazard in allHazards) {
            val dist = calculateDistanceMeters(currentLat, currentLon, hazard.latitude, hazard.longitude)
            if (dist < minDistance) {
                val hazardBearing = calculateBearing(currentLat, currentLon, hazard.latitude, hazard.longitude)
                val ahead = isAhead(currentBearing, hazardBearing)

                // Jeśli jedziemy szybciej niż 15 km/h, bierzemy pod uwagę tylko obiekty przed nami
                if (currentSpeedKmh > 15.0 && !ahead && dist > 150.0) {
                    continue
                }

                val limit = hazard.speedLimit ?: 50
                val speeding = currentSpeedKmh > (limit + 3.0)

                val level = when {
                    dist < 200.0 || (dist < 400.0 && speeding) -> AlertLevel.CRITICAL
                    dist < 600.0 -> AlertLevel.WARNING
                    else -> AlertLevel.INFO
                }

                minDistance = dist
                bestAlert = ActiveCameraAlert(
                    hazard = hazard,
                    distanceMeters = dist,
                    isAhead = ahead,
                    speedLimit = limit,
                    currentSpeedKmh = currentSpeedKmh,
                    isSpeeding = speeding,
                    alertLevel = level
                )
            }
        }

        return bestAlert
    }
}

/**
 * Dźwiękowy sygnalizator ostrzeżeń radarowych (wykorzystuje wbudowany systemowy ToneGenerator).
 */
class RadarAudioAlerter {
    private var toneGenerator: ToneGenerator? = null
    private var lastToneTime: Long = 0L

    init {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
        } catch (_: Exception) {
            // Ignoruj błędy audio na nietypowych urządzeniach
        }
    }

    fun playWarningBeep(isCritical: Boolean) {
        val now = System.currentTimeMillis()
        val cooldown = if (isCritical) 2500L else 5000L
        if (now - lastToneTime < cooldown) return

        try {
            lastToneTime = now
            if (isCritical) {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 280)
            } else {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
            }
        } catch (_: Exception) {
            // Bezpieczny fallback
        }
    }

    fun release() {
        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (_: Exception) {}
    }
}
