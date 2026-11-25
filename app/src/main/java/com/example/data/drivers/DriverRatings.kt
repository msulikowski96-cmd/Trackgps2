package com.example.data.drivers

import android.content.Context
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

// „Oceń Kierowcę” – ocenianie stylu jazdy po numerze rejestracyjnym (serwer na Cloudflare Workers + D1).

data class RankEntry(val position: Int, val plate: String, val votes: Int, val avg: Double)

data class DriverReview(
    val id: Int,
    val rating: Int,
    val comment: String?,
    val author: String,
    val createdAt: Long?,
)

data class PlateInfo(
    val plate: String,
    val votes: Int,
    val avg: Double?,
    /** Numer ma dość ocen, żeby być w rankingu. */
    val ranked: Boolean,
    val reviews: List<DriverReview>,
)

data class DriverProfile(
    val nickname: String,
    val email: String,
    val plate: String?,
    val myAvg: Double?,
    val myVotes: Int,
    val reviewsGiven: Int,
)

class DriverRatingsException(message: String) : Exception(message)

/** Klient REST serwera „Oceń Kierowcę”. Token logowania jest w SharedPreferences. */
class DriverRatingsRepository(context: Context, private val baseUrl: String = BuildConfig.DRIVERS_API_URL) {

    companion object {
        /** Ten sam format co na serwerze: same litery i cyfry, 4–8 znaków. */
        fun normalizePlate(plate: String): String = plate.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

        fun isValidPlate(plate: String): Boolean = normalizePlate(plate).length in 4..8

        private val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        internal fun parseRanking(a: JSONArray): List<RankEntry> = (0 until a.length()).map {
            val o = a.getJSONObject(it)
            RankEntry(o.getInt("position"), o.getString("plate"), o.getInt("votes"), o.getDouble("avg"))
        }

        internal fun parsePlate(o: JSONObject): PlateInfo {
            val rs = o.optJSONArray("reviews") ?: JSONArray()
            return PlateInfo(
                plate = o.getString("plate"),
                votes = o.optInt("votes"),
                avg = if (o.isNull("avg")) null else o.getDouble("avg"),
                ranked = o.optBoolean("ranked"),
                reviews = (0 until rs.length()).map {
                    val r = rs.getJSONObject(it)
                    DriverReview(
                        id = r.getInt("id"),
                        rating = r.getInt("rating"),
                        comment = if (r.isNull("comment")) null else r.optString("comment").ifBlank { null },
                        author = r.optString("author", "?"),
                        createdAt = if (r.isNull("created_at")) null else r.optLong("created_at"),
                    )
                }
            )
        }

        internal fun parseProfile(o: JSONObject): DriverProfile {
            val r = o.optJSONObject("myRating")
            return DriverProfile(
                nickname = o.getString("nickname"),
                email = o.getString("email"),
                plate = if (o.isNull("plate")) null else o.getString("plate"),
                myAvg = if (r == null || r.isNull("avg")) null else r.getDouble("avg"),
                myVotes = r?.optInt("votes") ?: 0,
                reviewsGiven = o.optInt("reviewsGiven"),
            )
        }
    }

    private val prefs = context.getSharedPreferences("driver_ratings", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString("token", null)
        private set(v) = prefs.edit().apply { if (v == null) remove("token") else putString("token", v) }.apply()

    val isLoggedIn: Boolean get() = token != null

    private suspend fun call(method: String, path: String, body: JSONObject? = null): Any = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(baseUrl + path)
        token?.let { builder.header("Authorization", "Bearer $it") }
        val requestBody = body?.toString()?.toRequestBody("application/json".toMediaType())
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete(requestBody)
            else -> builder.method(method, requestBody ?: "{}".toRequestBody("application/json".toMediaType()))
        }
        val response = try {
            http.newCall(builder.build()).execute()
        } catch (e: Exception) {
            throw DriverRatingsException("Brak połączenia z serwerem. Sprawdź internet.")
        }
        response.use { r ->
            val text = r.body?.string().orEmpty()
            val json: Any = try {
                if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text.ifBlank { "{}" })
            } catch (_: Exception) {
                JSONObject()
            }
            if (!r.isSuccessful) {
                if (r.code == 401 && token != null) token = null // sesja wygasła – trzeba zalogować się ponownie
                val msg = (json as? JSONObject)?.optString("error")?.takeIf { it.isNotBlank() }
                throw DriverRatingsException(msg ?: "Błąd serwera (${r.code})")
            }
            json
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun register(email: String, password: String, nickname: String, plate: String) {
        val b = JSONObject().put("email", email.trim()).put("password", password).put("nickname", nickname.trim())
        if (plate.isNotBlank()) b.put("plate", normalizePlate(plate))
        token = (call("POST", "/api/register", b) as JSONObject).getString("token")
    }

    suspend fun login(email: String, password: String) {
        val b = JSONObject().put("email", email.trim()).put("password", password)
        token = (call("POST", "/api/login", b) as JSONObject).getString("token")
    }

    fun logout() {
        token = null
    }

    suspend fun ranking(worst: Boolean): List<RankEntry> =
        parseRanking(call("GET", "/api/ranking?order=${if (worst) "worst" else "best"}") as JSONArray)

    suspend fun plate(plate: String): PlateInfo =
        parsePlate(call("GET", "/api/plates/${enc(normalizePlate(plate))}") as JSONObject)

    suspend fun rate(plate: String, rating: Int, comment: String) {
        call(
            "POST", "/api/plates/${enc(normalizePlate(plate))}/reviews",
            JSONObject().put("rating", rating).put("comment", comment.trim())
        )
    }

    suspend fun report(reviewId: Int) {
        call("POST", "/api/reviews/$reviewId/report", JSONObject())
    }

    suspend fun me(): DriverProfile = parseProfile(call("GET", "/api/me") as JSONObject)

    /** Usuwa konto i wszystkie opinie napisane przez użytkownika (RODO). */
    suspend fun deleteAccount() {
        call("DELETE", "/api/me")
        token = null
    }
}
