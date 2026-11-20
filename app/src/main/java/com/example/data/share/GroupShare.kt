package com.example.data.share

import android.content.Context
import android.location.Location
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Członek grupy i jego ostatnia znana pozycja. */
data class GroupMember(
    val deviceId: String,
    val name: String,
    val isMe: Boolean,
    val sharing: Boolean,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMeters: Float?,
    val speedKmh: Double?,
    val bearing: Float?,
    /** Ile sekund temu przyszła pozycja (null = brak pozycji). */
    val locationAgeSeconds: Int?,
    /** Osoba wysłała SOS (alarm aktywny przez 2 h albo do odwołania). */
    val sos: Boolean = false,
    /** Ile sekund temu wysłano SOS. */
    val sosAgeSeconds: Int? = null,
    /** Poziom baterii w % (null = nieznany lub sprzed ponad 6 h). */
    val battery: Int? = null,
    val charging: Boolean? = null,
    /** Nazwa miejsca grupy, w którym osoba teraz jest (np. „Dom”). */
    val atPlace: String? = null,
) {
    val hasLocation: Boolean get() = latitude != null && longitude != null
    val batteryLow: Boolean get() = battery != null && battery < LOW_BATTERY_PERCENT && charging != true

    companion object {
        const val LOW_BATTERY_PERCENT = 15
    }
}

data class GroupInfo(val id: String, val name: String, val joinCode: String)

/** Miejsce zapisane w grupie (np. Dom, Praca) – przyjazd i wyjazd wykrywa serwer. */
data class GroupPlace(val id: String, val name: String, val latitude: Double, val longitude: Double, val radiusMeters: Int)

/** Zdarzenie w grupie: przyjazd, wyjazd albo niski poziom baterii. */
data class GroupEvent(
    val id: Long,
    val kind: Kind,
    val deviceId: String,
    val name: String,
    val placeName: String?,
    val value: Int?,
    val ageSeconds: Int,
) {
    enum class Kind { ARRIVE, LEAVE, BATTERY_LOW }

    /** Opis po polsku, np. „Ania dotarła: Dom”. */
    val text: String
        get() = when (kind) {
            Kind.ARRIVE -> "$name – przyjazd: ${placeName ?: "miejsce"}"
            Kind.LEAVE -> "$name – wyjazd: ${placeName ?: "miejsce"}"
            Kind.BATTERY_LOW -> "$name: niski poziom baterii${value?.let { " ($it%)" } ?: ""}"
        }
}

data class GroupSnapshot(
    val info: GroupInfo,
    val members: List<GroupMember>,
    val places: List<GroupPlace> = emptyList(),
    val events: List<GroupEvent> = emptyList(),
)

/** Błąd z serwera grup z gotowym komunikatem po polsku. */
class GroupShareException(val code: String, message: String) : Exception(message)

/**
 * Udostępnianie lokalizacji w grupach (serwer Supabase, funkcje RPC).
 *
 * Telefon ma własny identyfikator i sekret (zapisane lokalnie). Serwer zna tylko
 * skrót sekretu, więc nikt inny nie może wysyłać pozycji ani czytać grup w imieniu tego telefonu.
 */
class GroupShareRepository private constructor(private val context: Context) {

    companion object {
        private const val TAG = "GroupShare"
        private const val PREFS = "group_share"
        private const val PUSH_INTERVAL_MS = 15_000L
        /** Przy aktywnym SOS pozycja idzie do grupy częściej. */
        private const val SOS_PUSH_INTERVAL_MS = 5_000L
        const val PRIVACY_POLICY_URL = "https://dziennik-tras.netlify.app/prywatnosc/"

        @Volatile private var instance: GroupShareRepository? = null

        fun get(context: Context): GroupShareRepository =
            instance ?: synchronized(this) {
                instance ?: GroupShareRepository(context.applicationContext).also { instance = it }
            }

        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        /** Komunikaty błędów serwera po polsku. */
        fun messageFor(code: String): String = when (code) {
            "group_not_found" -> "Nie ma grupy o takim kodzie. Sprawdź kod i spróbuj ponownie."
            "group_full" -> "Ta grupa jest pełna (maks. 30 osób)."
            "too_many_groups" -> "Możesz należeć najwyżej do 5 grup."
            "too_many_places" -> "Grupa może mieć najwyżej 20 miejsc."
            "not_a_member" -> "Nie należysz już do tej grupy."
            "unauthorized" -> "Błąd uwierzytelnienia telefonu."
            "network" -> "Brak połączenia z serwerem. Sprawdź internet."
            else -> "Serwer grup jest chwilowo niedostępny. Spróbuj ponownie później."
        }
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val pushMutex = Mutex()
    private var lastPushAt = 0L

    // --- Tożsamość telefonu i ustawienia ---

    val deviceId: String
        get() = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }

    private val secret: String
        get() = prefs.getString("secret", null) ?: run {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING).also {
                prefs.edit().putString("secret", it).apply()
            }
        }

    var displayName: String
        get() = prefs.getString("display_name", "") ?: ""
        set(value) = prefs.edit().putString("display_name", value.trim().take(40)).apply()

    /** Czy wysyłać swoją pozycję grupie (gdy śledzenie jest włączone). */
    var sharingEnabled: Boolean
        get() = prefs.getBoolean("sharing", true)
        private set(value) = prefs.edit().putBoolean("sharing", value).apply()

    val currentGroup: GroupInfo?
        get() {
            val id = prefs.getString("group_id", null) ?: return null
            return GroupInfo(id, prefs.getString("group_name", "") ?: "", prefs.getString("group_code", "") ?: "")
        }

    private fun saveGroup(info: GroupInfo?) {
        prefs.edit().apply {
            if (info == null) {
                remove("group_id"); remove("group_name"); remove("group_code")
            } else {
                putString("group_id", info.id); putString("group_name", info.name); putString("group_code", info.joinCode)
            }
        }.apply()
    }

    // --- Operacje na grupach ---

    suspend fun createGroup(groupName: String): GroupInfo {
        val json = rpcObject(
            "create_group",
            auth().put("p_display_name", displayName).put("p_group_name", groupName)
        )
        return json.toGroupInfo().also { saveGroup(it) }
    }

    suspend fun joinGroup(code: String): GroupInfo {
        val json = rpcObject(
            "join_group",
            auth().put("p_display_name", displayName).put("p_code", code.trim().uppercase())
        )
        return json.toGroupInfo().also { saveGroup(it) }
    }

    suspend fun leaveGroup() {
        val group = currentGroup ?: return
        try {
            rpc("leave_group", auth().put("p_group_id", group.id))
        } finally {
            saveGroup(null)
        }
    }

    suspend fun fetchGroup(): GroupSnapshot? {
        val group = currentGroup ?: return null
        val json = try {
            rpcObject("get_group", auth().put("p_group_id", group.id))
        } catch (e: GroupShareException) {
            if (e.code == "not_a_member") saveGroup(null)
            throw e
        }
        val info = json.toGroupInfo().also { saveGroup(it) }
        val arr = json.optJSONArray("members") ?: JSONArray()
        val members = (0 until arr.length()).map { i ->
            val m = arr.getJSONObject(i)
            GroupMember(
                deviceId = m.getString("device_id"),
                name = m.optString("display_name", "?"),
                isMe = m.optBoolean("is_me"),
                sharing = m.optBoolean("sharing", true),
                latitude = m.optDoubleOrNull("lat"),
                longitude = m.optDoubleOrNull("lon"),
                accuracyMeters = m.optDoubleOrNull("accuracy")?.toFloat(),
                speedKmh = m.optDoubleOrNull("speed")?.let { it * 3.6 },
                bearing = m.optDoubleOrNull("bearing")?.toFloat(),
                locationAgeSeconds = if (m.isNull("location_age_s")) null else m.optInt("location_age_s"),
                sos = m.optBoolean("sos", false),
                sosAgeSeconds = if (!m.has("sos_age_s") || m.isNull("sos_age_s")) null else m.optInt("sos_age_s"),
                battery = if (!m.has("battery") || m.isNull("battery")) null else m.optInt("battery"),
                charging = if (!m.has("charging") || m.isNull("charging")) null else m.optBoolean("charging"),
                atPlace = if (!m.has("at_place") || m.isNull("at_place")) null else m.optString("at_place").ifBlank { null },
            )
        }
        val placesArr = json.optJSONArray("places") ?: JSONArray()
        val places = (0 until placesArr.length()).map { i ->
            val p = placesArr.getJSONObject(i)
            GroupPlace(
                id = p.getString("id"),
                name = p.optString("name", "Miejsce"),
                latitude = p.getDouble("lat"),
                longitude = p.getDouble("lon"),
                radiusMeters = p.optInt("radius_m", 150),
            )
        }
        val eventsArr = json.optJSONArray("events") ?: JSONArray()
        val events = (0 until eventsArr.length()).mapNotNull { i ->
            val e = eventsArr.getJSONObject(i)
            val kind = when (e.optString("kind")) {
                "arrive" -> GroupEvent.Kind.ARRIVE
                "leave" -> GroupEvent.Kind.LEAVE
                "battery_low" -> GroupEvent.Kind.BATTERY_LOW
                else -> return@mapNotNull null
            }
            GroupEvent(
                id = e.getLong("id"),
                kind = kind,
                deviceId = e.optString("device_id"),
                name = e.optString("display_name", "?"),
                placeName = if (e.isNull("place_name")) null else e.optString("place_name"),
                value = if (e.isNull("value")) null else e.optInt("value"),
                ageSeconds = e.optInt("age_s", 0),
            )
        }
        // SOS wygasa na serwerze po 2 h – wyrównujemy stan lokalny (gdy serwer zna już SOS)
        val serverKnowsSos = (0 until arr.length()).any { arr.getJSONObject(it).has("sos") }
        val me = members.firstOrNull { it.isMe }
        if (serverKnowsSos && me != null && sosActive && !me.sos) sosActive = false
        return GroupSnapshot(info, members, places, events)
    }

    /** Dodaje miejsce grupy (np. Dom) w podanym punkcie. */
    suspend fun addPlace(name: String, latitude: Double, longitude: Double, radiusMeters: Int) {
        val group = currentGroup ?: return
        rpc(
            "add_place",
            auth().put("p_group_id", group.id).put("p_name", name.trim().take(40))
                .put("p_lat", latitude).put("p_lon", longitude).put("p_radius_m", radiusMeters)
        )
    }

    suspend fun deletePlace(placeId: String) {
        rpc("delete_place", auth().put("p_place_id", placeId))
    }

    /**
     * Trwale usuwa z serwera wszystkie dane tego telefonu (imię, pozycję, członkostwa)
     * i zaczyna od nowa z nowym identyfikatorem.
     */
    suspend fun deleteMyData() {
        rpc("delete_my_data", auth())
        prefs.edit().clear().apply()
    }

    /** Czy ten telefon ma włączony alarm SOS (zapamiętane lokalnie). */
    var sosActive: Boolean
        get() = prefs.getBoolean("sos", false)
        private set(value) = prefs.edit().putBoolean("sos", value).apply()

    /** Włącza / odwołuje SOS. Włączenie SOS włącza też udostępnianie pozycji. */
    suspend fun setSos(active: Boolean) {
        rpc("set_sos", auth().put("p_active", active))
        sosActive = active
        if (active) {
            sharingEnabled = true
            lastPushAt = 0L
        }
    }

    suspend fun setSharing(enabled: Boolean) {
        sharingEnabled = enabled
        if (currentGroup != null || !enabled) {
            try {
                rpc("set_sharing", auth().put("p_sharing", enabled))
            } catch (e: Exception) {
                Log.w(TAG, "set_sharing failed: ${e.message}")
            }
        }
        if (enabled) lastPushAt = 0L
    }

    /** Wysyła pozycję do grupy najwyżej co 15 s. Bezpieczne do wołania przy każdym odczycie GPS. */
    suspend fun maybePushLocation(location: Location) {
        if (currentGroup == null || !sharingEnabled) return
        if (location.hasAccuracy() && location.accuracy > 100f) return
        val now = System.currentTimeMillis()
        if (now - lastPushAt < (if (sosActive) SOS_PUSH_INTERVAL_MS else PUSH_INTERVAL_MS)) return
        if (!pushMutex.tryLock()) return
        try {
            lastPushAt = now
            val body = auth()
                .put("p_lat", location.latitude)
                .put("p_lon", location.longitude)
                .put("p_accuracy", if (location.hasAccuracy()) location.accuracy.toDouble() else JSONObject.NULL)
                .put("p_speed", if (location.hasSpeed()) location.speed.toDouble() else JSONObject.NULL)
                .put("p_bearing", if (location.hasBearing()) location.bearing.toDouble() else JSONObject.NULL)
            val battery = if (serverSupportsBattery) readBattery() else null
            if (battery != null) {
                body.put("p_battery", battery.first).put("p_charging", battery.second)
            }
            try {
                rpc("update_location", body)
            } catch (e: GroupShareException) {
                // Serwer bez aktualizacji (brak parametrów baterii) – wysyłamy samą pozycję
                if (battery == null || e.code == "network" || e.code == "unauthorized") throw e
                serverSupportsBattery = false
                body.remove("p_battery"); body.remove("p_charging")
                rpc("update_location", body)
            }
        } catch (e: Exception) {
            Log.w(TAG, "update_location failed: ${e.message}")
        } finally {
            pushMutex.unlock()
        }
    }

    /** false, gdy serwer nie zna jeszcze parametrów baterii (do restartu aplikacji). */
    @Volatile private var serverSupportsBattery = true

    /** Poziom baterii w % i czy telefon się ładuje. */
    private fun readBattery(): Pair<Int, Boolean>? = try {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
        val level = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (level in 0..100) level to bm.isCharging else null
    } catch (_: Exception) {
        null
    }

    // --- HTTP ---

    private fun auth() = JSONObject().put("p_device_id", deviceId).put("p_secret", secret)

    private suspend fun rpcObject(fn: String, body: JSONObject): JSONObject =
        JSONObject(rpc(fn, body).ifBlank { "{}" })

    private suspend fun rpc(fn: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${BuildConfig.SUPABASE_URL}/rest/v1/rpc/$fn")
            .header("apikey", BuildConfig.SUPABASE_KEY)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val response = try {
            http.newCall(request).execute()
        } catch (e: Exception) {
            throw GroupShareException("network", messageFor("network"))
        }
        response.use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val code = runCatching { JSONObject(text).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "http_${r.code}"
                Log.w(TAG, "$fn failed: HTTP ${r.code} $code")
                throw GroupShareException(code, messageFor(code))
            }
            text
        }
    }

    private fun JSONObject.toGroupInfo() = GroupInfo(
        id = getString("id"),
        name = optString("name"),
        joinCode = optString("join_code"),
    )

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }
}
