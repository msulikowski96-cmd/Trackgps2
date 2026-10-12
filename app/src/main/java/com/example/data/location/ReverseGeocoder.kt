package com.example.data.location

import android.content.Context
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class ReverseGeocoder(private val context: Context) {

    suspend fun getPlaceName(latitude: Double, longitude: Double): String = withContext(Dispatchers.IO) {
        try {
            val geocoder = Geocoder(context, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                var addressResult = ""
                geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                    val addr = addresses.firstOrNull()
                    if (addr != null) {
                        val street = addr.thoroughfare ?: addr.featureName ?: ""
                        val number = addr.subThoroughfare ?: ""
                        val city = addr.locality ?: addr.subAdminArea ?: ""
                        addressResult = when {
                            street.isNotBlank() && number.isNotBlank() -> "$street $number, $city"
                            street.isNotBlank() -> "$street, $city"
                            else -> city
                        }
                    }
                }
                if (addressResult.isNotBlank()) return@withContext addressResult
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                val addr = addresses?.firstOrNull()
                if (addr != null) {
                    val street = addr.thoroughfare ?: addr.featureName ?: ""
                    val number = addr.subThoroughfare ?: ""
                    val city = addr.locality ?: addr.subAdminArea ?: ""
                    val formatted = when {
                        street.isNotBlank() && number.isNotBlank() -> "$street $number, $city"
                        street.isNotBlank() -> "$street, $city"
                        else -> city
                    }
                    if (formatted.isNotBlank()) return@withContext formatted
                }
            }
        } catch (_: Exception) {}

        return@withContext String.format(Locale.getDefault(), "%.4f, %.4f", latitude, longitude)
    }
}
