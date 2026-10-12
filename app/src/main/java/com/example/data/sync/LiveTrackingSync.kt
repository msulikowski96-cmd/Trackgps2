package com.example.data.sync

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object LiveTrackingSync {
    private const val TAG = "LiveTrackingSync"
    private const val FIREBASE_RTDB_URL = "https://geotracker-live-default-rtdb.firebaseio.com"

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    fun updateLiveLocation(
        sessionId: Long,
        latitude: Double,
        longitude: Double,
        speedKmh: Double,
        bearing: Float,
        routeName: String
    ) {
        if (sessionId <= 0) return
        Thread {
            try {
                val json = JSONObject().apply {
                    put("latitude", latitude)
                    put("longitude", longitude)
                    put("speedKmh", speedKmh)
                    put("bearing", bearing.toDouble())
                    put("routeName", routeName)
                    put("timestamp", System.currentTimeMillis())
                }

                val body = json.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val url = "$FIREBASE_RTDB_URL/sessions/$sessionId.json"
                val request = Request.Builder()
                    .url(url)
                    .put(body)
                    .build()

                val response = client.newCall(request).execute()
                response.close()
            } catch (e: Exception) {
                Log.d(TAG, "Live tracking sync update error: ${e.message}")
            }
        }.start()
    }
}
