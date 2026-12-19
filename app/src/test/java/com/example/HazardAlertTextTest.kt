package com.example

import com.example.data.model.RoadHazardEntity
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class HazardAlertTextTest {

    private fun alert(type: String, limit: Int = 50) = ActiveCameraAlert(
        hazard = RoadHazardEntity(type = type, latitude = 0.0, longitude = 0.0, description = "x", timestampMillis = 0L),
        distanceMeters = 300.0,
        isAhead = true,
        speedLimit = limit,
        currentSpeedKmh = 40.0,
        isSpeeding = false,
        alertLevel = AlertLevel.WARNING
    )

    @Test fun cameraHeadlineShowsSpeedLimit() {
        assertEquals("Limit 70 km/h za 300 m", alert("SPEED_CAMERA", 70).headline("300 m"))
    }

    @Test fun otherHazardsShowTheirOwnName() {
        assertEquals("Kontrola drogowa za 300 m", alert("POLICE_CHECK").headline("300 m"))
        assertEquals("Wypadek / Kolizja za 300 m", alert("ACCIDENT").headline("300 m"))
        assertEquals("Zator / Korek za 300 m", alert("TRAFFIC_JAM").headline("300 m"))
    }

    @Test fun oldCarReportsTypedPoliceStillRecognised() {
        assertEquals("Kontrola drogowa za 1 km", alert("POLICE").headline("1 km"))
        assertEquals("KONTROLA", alert("POLICE").hazard.shortLabel)
    }

    @Test fun mapGlyphsDifferByType() {
        assertEquals("K", alert("POLICE_CHECK").hazard.mapGlyph)
        assertEquals("W", alert("ACCIDENT").hazard.mapGlyph)
        assertEquals("Z", alert("TRAFFIC_JAM").hazard.mapGlyph)
    }
}
