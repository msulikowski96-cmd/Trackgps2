package com.example.data.export

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.data.db.AppDatabase
import com.example.data.location.TripAndPlaceDetector
import com.example.data.model.DaySessionEntity
import com.example.data.model.FuelRefillEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.StopVisitEntity
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.data.model.VehicleEntity
import com.example.data.parking.ParkedCar
import com.example.data.parking.ParkingStore
import com.example.data.routes.RoutePlanStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pełny eksport i import kopii zapasowej (.json) oraz import śladów .gpx ze starszych wersji aplikacji.
 */
class FullBackupManager(private val appContext: Context) {

    private val db = AppDatabase.getDatabase(appContext)
    private val trackingDao = db.trackingDao()
    private val routeDao = db.routeDao()
    private val garageDao = db.garageAndHazardDao()

    data class BackupImportResult(
        val routeGroupsAdded: Int = 0,
        val routeStopsAdded: Int = 0,
        val daySessionsAdded: Int = 0,
        val vehiclesAdded: Int = 0,
        val sourceFormat: String = "JSON"
    )

    suspend fun exportFullBackupJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("format", "gps4_full_backup")
        root.put("version", 1)
        root.put("exportedAtMillis", System.currentTimeMillis())

        val groups = routeDao.getGroups()
        val stops = routeDao.observeAllStops().first()
        val sessions = trackingDao.getAllSessions().first()
        val vehicles = garageDao.getAllVehicles().first()
        val userHazards = garageDao.getAllHazardsSync().filter { it.isUserReported }

        root.put("routeGroups", JSONArray().apply {
            groups.forEach { g ->
                put(JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("createdAt", g.createdAt)
                })
            }
        })

        root.put("routeStops", JSONArray().apply {
            stops.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("groupId", s.groupId)
                    put("name", s.name)
                    put("address", s.address)
                    s.latitude?.let { put("latitude", it) }
                    s.longitude?.let { put("longitude", it) }
                    put("orderIndex", s.orderIndex)
                    s.note?.let { put("note", it) }
                    put("geocodeFailed", s.geocodeFailed)
                })
            }
        })

        root.put("daySessions", JSONArray().apply {
            sessions.forEach { sess ->
                val trips = trackingDao.getTripsForSessionSync(sess.id)
                val places = trackingDao.getPlacesForSessionSync(sess.id)
                val points = trackingDao.getPointsForSessionSync(sess.id)
                val visits = routeDao.observeVisitsForSession(sess.id).first()

                put(JSONObject().apply {
                    put("id", sess.id)
                    put("dateString", sess.dateString)
                    put("formattedDate", sess.formattedDate)
                    put("startTime", sess.startTime)
                    sess.endTime?.let { put("endTime", it) }
                    put("breakMillis", sess.breakMillis)
                    put("totalDistanceMeters", sess.totalDistanceMeters)
                    put("isActive", sess.isActive)
                    put("tripCount", sess.tripCount)
                    put("placeCount", sess.placeCount)
                    sess.startOdometerKm?.let { put("startOdometerKm", it) }
                    sess.endOdometerKm?.let { put("endOdometerKm", it) }

                    put("trips", JSONArray().apply {
                        trips.forEach { t ->
                            put(JSONObject().apply {
                                put("startTime", t.startTime)
                                put("endTime", t.endTime)
                                put("distanceMeters", t.distanceMeters)
                                put("avgSpeedKmh", t.avgSpeedKmh)
                                put("maxSpeedKmh", t.maxSpeedKmh)
                                put("transportMode", t.transportMode)
                                put("startLatitude", t.startLatitude)
                                put("startLongitude", t.startLongitude)
                                put("endLatitude", t.endLatitude)
                                put("endLongitude", t.endLongitude)
                            })
                        }
                    })

                    put("places", JSONArray().apply {
                        places.forEach { p ->
                            put(JSONObject().apply {
                                put("latitude", p.latitude)
                                put("longitude", p.longitude)
                                put("arrivalTimestamp", p.arrivalTimestamp)
                                put("departureTimestamp", p.departureTimestamp)
                                put("durationMinutes", p.durationMinutes)
                                put("placeName", p.placeName)
                                p.addressDetails?.let { put("addressDetails", it) }
                            })
                        }
                    })

                    put("points", JSONArray().apply {
                        points.forEach { pt ->
                            put(JSONObject().apply {
                                put("latitude", pt.latitude)
                                put("longitude", pt.longitude)
                                put("timestamp", pt.timestamp)
                                put("accuracy", pt.accuracy.toDouble())
                                put("speed", pt.speed.toDouble())
                                put("bearing", pt.bearing.toDouble())
                                pt.altitude?.let { put("altitude", it) }
                            })
                        }
                    })

                    put("stopVisits", JSONArray().apply {
                        visits.forEach { v ->
                            val matchingStop = stops.firstOrNull { it.id == v.stopId }
                            put(JSONObject().apply {
                                put("stopId", v.stopId)
                                put("groupId", v.groupId)
                                matchingStop?.let {
                                    put("stopName", it.name)
                                    put("stopAddress", it.address)
                                }
                                put("timestamp", v.timestamp)
                                put("latitude", v.latitude)
                                put("longitude", v.longitude)
                                put("distanceMeters", v.distanceMeters)
                                put("automatic", v.automatic)
                                put("missed", v.missed)
                            })
                        }
                    })
                })
            }
        })

        root.put("vehicles", JSONArray().apply {
            vehicles.forEach { v ->
                val refills = garageDao.getRefillsForVehicleOrderedByKm(v.id)
                val services = garageDao.getServiceEntriesForVehicleSync(v.id)
                put(JSONObject().apply {
                    put("id", v.id)
                    put("name", v.name)
                    put("licensePlate", v.licensePlate)
                    put("odometerKm", v.odometerKm)
                    put("fuelType", v.fuelType)
                    v.inspectionExpiryMillis?.let { put("inspectionExpiryMillis", it) }
                    v.insuranceExpiryMillis?.let { put("insuranceExpiryMillis", it) }
                    v.nextOilChangeKm?.let { put("nextOilChangeKm", it) }
                    put("isDefault", v.isDefault)
                    put("refills", JSONArray().apply {
                        refills.forEach { r ->
                            put(JSONObject().apply {
                                put("dateMillis", r.dateMillis)
                                put("liters", r.liters)
                                put("pricePerLiter", r.pricePerLiter)
                                put("totalCost", r.totalCost)
                                put("odometerKm", r.odometerKm)
                                put("isFullTank", r.isFullTank)
                            })
                        }
                    })
                    put("services", JSONArray().apply {
                        services.forEach { s ->
                            put(JSONObject().apply {
                                put("dateMillis", s.dateMillis)
                                put("title", s.title)
                                put("cost", s.cost)
                                s.odometerKm?.let { put("odometerKm", it) }
                                put("category", s.category)
                                s.notes?.let { put("notes", it) }
                            })
                        }
                    })
                })
            }
        })

        root.put("userHazards", JSONArray().apply {
            userHazards.forEach { h ->
                put(JSONObject().apply {
                    put("type", h.type)
                    put("latitude", h.latitude)
                    put("longitude", h.longitude)
                    h.speedLimit?.let { put("speedLimit", it) }
                    put("description", h.description)
                    put("timestampMillis", h.timestampMillis)
                })
            }
        })

        ParkingStore.load(appContext)?.let { car ->
            root.put("parkedCar", JSONObject().apply {
                put("latitude", car.latitude)
                put("longitude", car.longitude)
                put("savedAt", car.savedAt)
                car.address?.let { put("address", it) }
                put("automatic", car.automatic)
            })
        }

        val plan = RoutePlanStore.current(appContext)
        root.put("routePlan", JSONObject().apply {
            put("radiusMeters", plan.radiusMeters)
            put("requireStop", plan.requireStop)
        })

        root.toString(2)
    }

    suspend fun importFromUri(uri: Uri): Result<BackupImportResult> = withContext(Dispatchers.IO) {
        try {
            val content = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: return@withContext Result.failure(IllegalArgumentException("Nie udało się odczytać pliku"))

            val trimmed = content.trim()
            val result = when {
                trimmed.startsWith("{") -> importJsonBackup(trimmed)
                trimmed.startsWith("<") -> importGpxAsSession(trimmed)
                else -> throw IllegalArgumentException("Obsługiwane formaty: pełna kopia .json lub trasa .gpx")
            }
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun importJsonBackup(jsonText: String): BackupImportResult {
        val root = JSONObject(jsonText)
        var groupsAdded = 0
        var stopsAdded = 0
        var sessionsAdded = 0
        var vehiclesAdded = 0

        val oldGroupIdToNewId = mutableMapOf<Long, Long>()
        val existingGroups = routeDao.getGroups().toMutableList()
        val existingStops = routeDao.observeAllStops().first().toMutableList()

        val groupsArr = root.optJSONArray("routeGroups")
        if (groupsArr != null) {
            for (i in 0 until groupsArr.length()) {
                val obj = groupsArr.getJSONObject(i)
                val oldId = obj.optLong("id", i.toLong() + 1L)
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val createdAt = obj.optLong("createdAt", System.currentTimeMillis())

                val existing = existingGroups.firstOrNull {
                    it.name.equals(name, ignoreCase = true)
                }
                val newId = if (existing != null) {
                    existing.id
                } else {
                    val inserted = routeDao.insertGroup(RouteGroupEntity(name = name, createdAt = createdAt))
                    existingGroups.add(RouteGroupEntity(id = inserted, name = name, createdAt = createdAt))
                    groupsAdded++
                    inserted
                }
                oldGroupIdToNewId[oldId] = newId
            }
        }

        val stopsArr = root.optJSONArray("routeStops")
        if (stopsArr != null) {
            val toInsert = mutableListOf<RouteStopEntity>()
            for (i in 0 until stopsArr.length()) {
                val obj = stopsArr.getJSONObject(i)
                val oldGroupId = obj.optLong("groupId", 0L)
                val targetGroupId = oldGroupIdToNewId[oldGroupId] ?: continue
                val name = obj.optString("name").trim()
                val address = obj.optString("address").trim()
                if (name.isEmpty()) continue

                val duplicate = existingStops.any {
                    it.groupId == targetGroupId && it.name.equals(name, ignoreCase = true) && it.address == address
                }
                if (duplicate) continue

                val lat = if (obj.has("latitude") && !obj.isNull("latitude")) obj.optDouble("latitude") else null
                val lon = if (obj.has("longitude") && !obj.isNull("longitude")) obj.optDouble("longitude") else null
                val note = if (obj.has("note") && !obj.isNull("note")) obj.optString("note").takeIf { it.isNotBlank() } else null
                toInsert.add(
                    RouteStopEntity(
                        groupId = targetGroupId,
                        name = name,
                        address = address,
                        latitude = lat,
                        longitude = lon,
                        orderIndex = obj.optInt("orderIndex", i),
                        note = note,
                        geocodeFailed = obj.optBoolean("geocodeFailed", false)
                    )
                )
            }
            if (toInsert.isNotEmpty()) {
                routeDao.insertStops(toInsert)
                stopsAdded = toInsert.size
            }
        }

        val refreshedStops = routeDao.observeAllStops().first()
        val existingSessions = trackingDao.getAllSessions().first()
        val sessionsArr = root.optJSONArray("daySessions")
        if (sessionsArr != null) {
            for (i in 0 until sessionsArr.length()) {
                val obj = sessionsArr.getJSONObject(i)
                val dateString = obj.optString("dateString")
                val formattedDate = obj.optString("formattedDate")
                val startTime = obj.optLong("startTime")
                if (dateString.isBlank() || formattedDate.isBlank() || startTime <= 0L) continue

                val exists = existingSessions.any {
                    it.containsStart(dateString, startTime)
                }
                if (exists) continue

                val newSessionId = trackingDao.insertSession(
                    DaySessionEntity(
                        dateString = dateString,
                        formattedDate = formattedDate,
                        startTime = startTime,
                        endTime = if (obj.has("endTime") && !obj.isNull("endTime")) obj.optLong("endTime") else null,
                        totalDistanceMeters = obj.optDouble("totalDistanceMeters", 0.0),
                        isActive = false,
                        tripCount = obj.optInt("tripCount", 0),
                        placeCount = obj.optInt("placeCount", 0),
                        startOdometerKm = if (obj.has("startOdometerKm") && !obj.isNull("startOdometerKm")) obj.optDouble("startOdometerKm") else null,
                        endOdometerKm = if (obj.has("endOdometerKm") && !obj.isNull("endOdometerKm")) obj.optDouble("endOdometerKm") else null,
                        breakMillis = obj.optLong("breakMillis", 0L)
                    )
                )
                sessionsAdded++

                obj.optJSONArray("trips")?.let { tripsArr ->
                    val list = (0 until tripsArr.length()).map { idx ->
                        val t = tripsArr.getJSONObject(idx)
                        TripEntity(
                            sessionId = newSessionId,
                            startTime = t.optLong("startTime"),
                            endTime = t.optLong("endTime"),
                            distanceMeters = t.optDouble("distanceMeters", 0.0),
                            avgSpeedKmh = t.optDouble("avgSpeedKmh", 0.0),
                            maxSpeedKmh = t.optDouble("maxSpeedKmh", 0.0),
                            transportMode = t.optString("transportMode", TransportMode.CAR.name),
                            startLatitude = t.optDouble("startLatitude", 0.0),
                            startLongitude = t.optDouble("startLongitude", 0.0),
                            endLatitude = t.optDouble("endLatitude", 0.0),
                            endLongitude = t.optDouble("endLongitude", 0.0)
                        )
                    }
                    if (list.isNotEmpty()) trackingDao.insertTrips(list)
                }

                obj.optJSONArray("places")?.let { placesArr ->
                    val list = (0 until placesArr.length()).map { idx ->
                        val p = placesArr.getJSONObject(idx)
                        PlaceEntity(
                            sessionId = newSessionId,
                            latitude = p.optDouble("latitude", 0.0),
                            longitude = p.optDouble("longitude", 0.0),
                            arrivalTimestamp = p.optLong("arrivalTimestamp"),
                            departureTimestamp = p.optLong("departureTimestamp"),
                            durationMinutes = p.optLong("durationMinutes", 0L),
                            placeName = p.optString("placeName", "Punkt"),
                            addressDetails = if (p.has("addressDetails") && !p.isNull("addressDetails")) p.optString("addressDetails") else null
                        )
                    }
                    if (list.isNotEmpty()) trackingDao.insertPlaces(list)
                }

                obj.optJSONArray("points")?.let { ptsArr ->
                    val list = (0 until ptsArr.length()).map { idx ->
                        val pt = ptsArr.getJSONObject(idx)
                        LocationPointEntity(
                            sessionId = newSessionId,
                            latitude = pt.optDouble("latitude", 0.0),
                            longitude = pt.optDouble("longitude", 0.0),
                            timestamp = pt.optLong("timestamp"),
                            accuracy = pt.optDouble("accuracy", 10.0).toFloat(),
                            speed = pt.optDouble("speed", 0.0).toFloat(),
                            bearing = pt.optDouble("bearing", 0.0).toFloat(),
                            altitude = if (pt.has("altitude") && !pt.isNull("altitude")) pt.optDouble("altitude") else null
                        )
                    }
                    if (list.isNotEmpty()) trackingDao.insertPoints(list)
                }

                obj.optJSONArray("stopVisits")?.let { visitsArr ->
                    for (idx in 0 until visitsArr.length()) {
                        val v = visitsArr.getJSONObject(idx)
                        val oldGrpId = v.optLong("groupId", 0L)
                        val mappedGroupId = oldGroupIdToNewId[oldGrpId] ?: oldGrpId
                        val stopName = v.optString("stopName")
                        val stopAddress = v.optString("stopAddress")
                        val matchedStop = refreshedStops.firstOrNull {
                            it.groupId == mappedGroupId &&
                                (stopName.isNotBlank() && it.name == stopName && it.address == stopAddress)
                        } ?: continue
                        routeDao.insertVisit(
                            StopVisitEntity(
                                stopId = matchedStop.id,
                                groupId = matchedStop.groupId,
                                sessionId = newSessionId,
                                timestamp = v.optLong("timestamp"),
                                latitude = v.optDouble("latitude", 0.0),
                                longitude = v.optDouble("longitude", 0.0),
                                distanceMeters = v.optDouble("distanceMeters", 0.0),
                                automatic = v.optBoolean("automatic", true),
                                missed = v.optBoolean("missed", false)
                            )
                        )
                    }
                }
            }
        }

        val existingVehicles = garageDao.getAllVehicles().first().toMutableList()
        val vehiclesArr = root.optJSONArray("vehicles")
        if (vehiclesArr != null) {
            for (i in 0 until vehiclesArr.length()) {
                val obj = vehiclesArr.getJSONObject(i)
                val name = obj.optString("name").trim()
                val plate = obj.optString("licensePlate").trim()
                if (name.isEmpty()) continue

                val existing = existingVehicles.firstOrNull {
                    it.name.equals(name, ignoreCase = true) && it.licensePlate.equals(plate, ignoreCase = true)
                }
                val vehicleId = if (existing != null) {
                    existing.id
                } else {
                    val makeDefault = existingVehicles.isEmpty() && obj.optBoolean("isDefault", false)
                    val newId = garageDao.insertVehicle(
                        VehicleEntity(
                            name = name,
                            licensePlate = plate,
                            odometerKm = obj.optDouble("odometerKm", 0.0),
                            fuelType = obj.optString("fuelType", "PETROL"),
                            inspectionExpiryMillis = if (obj.has("inspectionExpiryMillis") && !obj.isNull("inspectionExpiryMillis")) obj.optLong("inspectionExpiryMillis") else null,
                            insuranceExpiryMillis = if (obj.has("insuranceExpiryMillis") && !obj.isNull("insuranceExpiryMillis")) obj.optLong("insuranceExpiryMillis") else null,
                            nextOilChangeKm = if (obj.has("nextOilChangeKm") && !obj.isNull("nextOilChangeKm")) obj.optDouble("nextOilChangeKm") else null,
                            isDefault = makeDefault
                        )
                    )
                    existingVehicles.add(VehicleEntity(id = newId, name = name, licensePlate = plate, odometerKm = 0.0))
                    vehiclesAdded++
                    newId
                }

                val existingRefills = garageDao.getRefillsForVehicleOrderedByKm(vehicleId)
                obj.optJSONArray("refills")?.let { refillsArr ->
                    for (j in 0 until refillsArr.length()) {
                        val r = refillsArr.getJSONObject(j)
                        val dateMs = r.optLong("dateMillis")
                        val odo = r.optDouble("odometerKm", 0.0)
                        if (existingRefills.none { it.dateMillis == dateMs && it.odometerKm == odo }) {
                            garageDao.insertRefill(
                                FuelRefillEntity(
                                    vehicleId = vehicleId,
                                    dateMillis = dateMs,
                                    liters = r.optDouble("liters", 0.0),
                                    pricePerLiter = r.optDouble("pricePerLiter", 0.0),
                                    totalCost = r.optDouble("totalCost", 0.0),
                                    odometerKm = odo,
                                    isFullTank = r.optBoolean("isFullTank", true)
                                )
                            )
                        }
                    }
                }

                val existingServices = garageDao.getServiceEntriesForVehicleSync(vehicleId)
                obj.optJSONArray("services")?.let { servicesArr ->
                    for (j in 0 until servicesArr.length()) {
                        val s = servicesArr.getJSONObject(j)
                        val dateMs = s.optLong("dateMillis")
                        val title = s.optString("title").trim()
                        if (title.isNotEmpty() && existingServices.none { it.dateMillis == dateMs && it.title == title }) {
                            garageDao.insertServiceEntry(
                                ServiceEntryEntity(
                                    vehicleId = vehicleId,
                                    dateMillis = dateMs,
                                    title = title,
                                    cost = s.optDouble("cost", 0.0),
                                    odometerKm = if (s.has("odometerKm") && !s.isNull("odometerKm")) s.optDouble("odometerKm") else null,
                                    category = s.optString("category", "SERVICE"),
                                    notes = if (s.has("notes") && !s.isNull("notes")) s.optString("notes") else null
                                )
                            )
                        }
                    }
                }
            }
        }

        val existingHazards = garageDao.getAllHazardsSync()
        root.optJSONArray("userHazards")?.let { hazardsArr ->
            for (i in 0 until hazardsArr.length()) {
                val h = hazardsArr.getJSONObject(i)
                val lat = h.optDouble("latitude", Double.NaN)
                val lon = h.optDouble("longitude", Double.NaN)
                val ts = h.optLong("timestampMillis", 0L)
                if (lat.isNaN() || lon.isNaN()) continue
                if (existingHazards.none { it.latitude == lat && it.longitude == lon && it.timestampMillis == ts }) {
                    garageDao.insertHazard(
                        RoadHazardEntity(
                            type = h.optString("type", "SPEED_CAMERA"),
                            latitude = lat,
                            longitude = lon,
                            speedLimit = if (h.has("speedLimit") && !h.isNull("speedLimit")) h.optInt("speedLimit") else null,
                            description = h.optString("description", "Zaimportowane zgłoszenie"),
                            timestampMillis = ts,
                            isUserReported = true
                        )
                    )
                }
            }
        }

        if (ParkingStore.load(appContext) == null && root.has("parkedCar") && !root.isNull("parkedCar")) {
            val c = root.getJSONObject("parkedCar")
            ParkingStore.save(
                appContext,
                ParkedCar(
                    latitude = c.optDouble("latitude"),
                    longitude = c.optDouble("longitude"),
                    savedAt = c.optLong("savedAt"),
                    address = if (c.has("address") && !c.isNull("address")) c.optString("address") else null,
                    automatic = c.optBoolean("automatic", false)
                )
            )
        }

        root.optJSONObject("routePlan")?.let { p ->
            RoutePlanStore.setRadius(appContext, p.optInt("radiusMeters", RoutePlanStore.DEFAULT_RADIUS_M))
            RoutePlanStore.setRequireStop(appContext, p.optBoolean("requireStop", false))
        }

        return BackupImportResult(
            routeGroupsAdded = groupsAdded,
            routeStopsAdded = stopsAdded,
            daySessionsAdded = sessionsAdded,
            vehiclesAdded = vehiclesAdded,
            sourceFormat = "JSON"
        )
    }

    private suspend fun importGpxAsSession(gpxXml: String): BackupImportResult {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(gpxXml))

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        fun parseTime(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            return try {
                isoFmt.parse(raw.trim())?.time
            } catch (_: Exception) {
                null
            }
        }

        val waypoints = mutableListOf<Triple<Double, Double, Pair<String, Long?>>>()
        val trackPoints = mutableListOf<LocationPointEntity>()

        var currentTag: String? = null
        var inWpt = false
        var inTrkpt = false
        var curLat = 0.0
        var curLon = 0.0
        var curName = ""
        var curDesc = ""
        var curTime: Long? = null
        var curEle: Double? = null
        var curSpeed = 0f

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    when (currentTag) {
                        "wpt" -> {
                            inWpt = true
                            curLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            curLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            curName = ""
                            curDesc = ""
                            curTime = null
                        }
                        "trkpt" -> {
                            inTrkpt = true
                            curLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            curLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            curTime = null
                            curEle = null
                            curSpeed = 0f
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val txt = parser.text?.trim().orEmpty()
                    if (txt.isNotEmpty()) {
                        when {
                            inWpt && currentTag == "name" -> curName = txt
                            inWpt && currentTag == "desc" -> curDesc = txt
                            inWpt && currentTag == "time" -> curTime = parseTime(txt)
                            inTrkpt && currentTag == "ele" -> curEle = txt.toDoubleOrNull()
                            inTrkpt && currentTag == "time" -> curTime = parseTime(txt)
                            inTrkpt && currentTag == "speed" -> curSpeed = txt.toFloatOrNull() ?: 0f
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "wpt" -> {
                            inWpt = false
                            if (curLat != 0.0 || curLon != 0.0) {
                                val label = if (curDesc.isNotBlank() && curName.isNotBlank()) "$curName ($curDesc)" else curName.ifBlank { "Punkt GPX" }
                                waypoints.add(Triple(curLat, curLon, label to curTime))
                            }
                        }
                        "trkpt" -> {
                            inTrkpt = false
                            if (curLat != 0.0 || curLon != 0.0) {
                                trackPoints.add(
                                    LocationPointEntity(
                                        sessionId = 0L,
                                        latitude = curLat,
                                        longitude = curLon,
                                        timestamp = curTime ?: (System.currentTimeMillis() + trackPoints.size * 5000L),
                                        accuracy = 5f,
                                        speed = curSpeed,
                                        altitude = curEle
                                    )
                                )
                            }
                        }
                    }
                    currentTag = null
                }
            }
            eventType = parser.next()
        }

        if (trackPoints.isEmpty() && waypoints.isEmpty()) {
            throw IllegalArgumentException("Plik GPX nie zawiera punktów trasy")
        }

        val startTime = trackPoints.firstOrNull()?.timestamp
            ?: waypoints.firstOrNull()?.third?.second
            ?: System.currentTimeMillis()
        val endTime = trackPoints.lastOrNull()?.timestamp ?: (startTime + 60_000L)

        var totalDistance = 0.0
        for (i in 1 until trackPoints.size) {
            totalDistance += TripAndPlaceDetector.calculateDistance(
                trackPoints[i - 1].latitude,
                trackPoints[i - 1].longitude,
                trackPoints[i].latitude,
                trackPoints[i].longitude
            )
        }

        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val plFmt = SimpleDateFormat("d MMMM yyyy", Locale("pl", "PL"))
        val sessionId = trackingDao.insertSession(
            DaySessionEntity(
                dateString = dateFmt.format(Date(startTime)),
                formattedDate = "${plFmt.format(Date(startTime))} (GPX)",
                startTime = startTime,
                endTime = endTime,
                totalDistanceMeters = totalDistance,
                isActive = false,
                tripCount = if (trackPoints.size >= 2) 1 else 0,
                placeCount = waypoints.size
            )
        )

        if (trackPoints.isNotEmpty()) {
            trackingDao.insertPoints(trackPoints.map { it.copy(sessionId = sessionId) })
        }
        if (trackPoints.size >= 2) {
            val firstPt = trackPoints.first()
            val lastPt = trackPoints.last()
            val maxKmh = trackPoints.maxOfOrNull { it.speed * 3.6 } ?: 0.0
            val durHrs = ((endTime - startTime).coerceAtLeast(1000L) / 3_600_000.0)
            trackingDao.insertTrip(
                TripEntity(
                    sessionId = sessionId,
                    startTime = startTime,
                    endTime = endTime,
                    distanceMeters = totalDistance,
                    avgSpeedKmh = if (durHrs > 0) (totalDistance / 1000.0) / durHrs else 0.0,
                    maxSpeedKmh = maxKmh,
                    transportMode = TransportMode.CAR.name,
                    startLatitude = firstPt.latitude,
                    startLongitude = firstPt.longitude,
                    endLatitude = lastPt.latitude,
                    endLongitude = lastPt.longitude
                )
            )
        }
        if (waypoints.isNotEmpty()) {
            trackingDao.insertPlaces(
                waypoints.mapIndexed { idx, w ->
                    val ts = w.third.second ?: (startTime + idx * 60_000L)
                    PlaceEntity(
                        sessionId = sessionId,
                        latitude = w.first,
                        longitude = w.second,
                        arrivalTimestamp = ts,
                        departureTimestamp = ts,
                        durationMinutes = 0L,
                        placeName = w.third.first,
                        addressDetails = "Zaimportowano z GPX"
                    )
                }
            )
        }

        return BackupImportResult(daySessionsAdded = 1, sourceFormat = "GPX")
    }
}
