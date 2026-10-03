package com.example.data.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

class ReverseGeocoder(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val cache = mutableMapOf<String, String>()

    suspend fun getPlaceName(latitude: Double, longitude: Double): String = withContext(Dispatchers.IO) {
        val cacheKey = String.format(Locale.US, "%.4f,%.4f", latitude, longitude)
        cache[cacheKey]?.let { return@withContext it }

        // 1. Try system Geocoder first
        val systemResult = trySystemGeocoder(latitude, longitude)
        if (!systemResult.isNullOrBlank()) {
            cache[cacheKey] = systemResult
            return@withContext systemResult
        }

        // 2. Try Nominatim OpenStreetMap API
        val osmResult = tryNominatimGeocoder(latitude, longitude)
        if (!osmResult.isNullOrBlank()) {
            cache[cacheKey] = osmResult
            return@withContext osmResult
        }

        // 3. Fallback coordinates
        val fallback = String.format(Locale.getDefault(), "Współrzędne: %.4f, %.4f", latitude, longitude)
        cache[cacheKey] = fallback
        fallback
    }

    private fun trySystemGeocoder(latitude: Double, longitude: Double): String? {
        return try {
            if (Geocoder.isPresent()) {
                val geocoder = Geocoder(context, Locale.forLanguageTag("pl"))
                val addresses: List<Address>? = geocoder.getFromLocation(latitude, longitude, 1)
                if (!addresses.isNullOrEmpty()) {
                    val addr = addresses[0]
                    val feature = addr.featureName
                    val thoroughfare = addr.thoroughfare
                    val subThoroughfare = addr.subThoroughfare
                    val locality = addr.locality ?: addr.subAdminArea ?: addr.adminArea

                    val parts = mutableListOf<String>()
                    if (!feature.isNullOrBlank() && feature != subThoroughfare && feature != thoroughfare) {
                        parts.add(feature)
                    }
                    if (!thoroughfare.isNullOrBlank()) {
                        val street = if (!subThoroughfare.isNullOrBlank()) "$thoroughfare $subThoroughfare" else thoroughfare
                        parts.add(street)
                    }
                    if (!locality.isNullOrBlank() && !parts.contains(locality)) {
                        parts.add(locality)
                    }

                    if (parts.isNotEmpty()) {
                        return parts.joinToString(", ")
                    } else if (!addr.getAddressLine(0).isNullOrBlank()) {
                        return addr.getAddressLine(0)
                    }
                }
            }
            null
        } catch (e: Exception) {
            Log.w("ReverseGeocoder", "System geocoder failed: ${e.message}")
            null
        }
    }

    private fun tryNominatimGeocoder(latitude: Double, longitude: Double): String? {
        return try {
            val url = "https://nominatim.openstreetmap.org/reverse?format=json&lat=$latitude&lon=$longitude&zoom=18&addressdetails=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "DziennikTrasAndroidApp/1.3 (msulikowski96@gmail.com)")
                .header("Referer", "https://basemaps.cartocdn.com")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    if (!body.isNullOrBlank()) {
                        val json = JSONObject(body)
                        val address = json.optJSONObject("address")
                        val name = json.optString("name", "")

                        val road = address?.optString("road", "")
                        val houseNumber = address?.optString("house_number", "")
                        val city = address?.optString("city", "")
                            ?: address?.optString("town", "")
                            ?: address?.optString("village", "")
                            ?: address?.optString("municipality", "")

                        val parts = mutableListOf<String>()
                        if (name.isNotBlank()) parts.add(name)
                        if (!road.isNullOrBlank()) {
                            val street = if (!houseNumber.isNullOrBlank()) "$road $houseNumber" else road
                            parts.add(street)
                        }
                        if (!city.isNullOrBlank() && !parts.contains(city)) {
                            parts.add(city)
                        }

                        if (parts.isNotEmpty()) {
                            return parts.joinToString(", ")
                        }

                        val displayName = json.optString("display_name", "")
                        if (displayName.isNotBlank()) {
                            return displayName.split(",").take(3).joinToString(",").trim()
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            Log.w("ReverseGeocoder", "Nominatim reverse geocode failed: ${e.message}")
            null
        }
    }

    suspend fun searchAddress(query: String): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext null

        // 1. Try OpenStreetMap Nominatim
        try {
            val url = "https://nominatim.openstreetmap.org/search?format=json&q=${android.net.Uri.encode(cleanQuery)}&limit=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "DziennikTrasAndroidApp/1.5 (kontakt@dzienniktras.pl)")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string()
                    if (!body.isNullOrBlank()) {
                        val array = org.json.JSONArray(body)
                        if (array.length() > 0) {
                            val obj = array.getJSONObject(0)
                            val lat = obj.optDouble("lat", 0.0)
                            val lon = obj.optDouble("lon", 0.0)
                            if (lat != 0.0 && lon != 0.0) {
                                return@withContext Pair(lat, lon)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("ReverseGeocoder", "Nominatim forward geocode failed: ${e.message}")
        }

        // 2. Fallback to Android system Geocoder
        try {
            if (android.location.Geocoder.isPresent()) {
                val geocoder = android.location.Geocoder(context, Locale("pl", "PL"))
                @Suppress("DEPRECATION")
                val results = geocoder.getFromLocationName(cleanQuery, 1)
                if (!results.isNullOrEmpty()) {
                    val addr = results[0]
                    return@withContext Pair(addr.latitude, addr.longitude)
                }
            }
        } catch (e: Exception) {
            Log.w("ReverseGeocoder", "System Geocoder forward search failed: ${e.message}")
        }

        null
    }
}
