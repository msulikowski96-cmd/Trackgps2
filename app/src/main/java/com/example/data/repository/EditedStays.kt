package com.example.data.repository

import android.content.Context
import com.example.data.model.PlaceEntity

/**
 * Godziny postojów, które użytkownik poprawił lub usunął. Po ponownym START i STOP dzień jest liczony od nowa
 * ze śladu GPS, więc bez tej listy usunięty postój wróciłby, a poprawiony pojawiłby się drugi raz.
 */
class EditedStays(context: Context) {
    private val prefs = context.getSharedPreferences("edited_stays", Context.MODE_PRIVATE)

    fun add(place: PlaceEntity) {
        val key = place.sessionId.toString()
        prefs.edit().putStringSet(key, prefs.getStringSet(key, emptySet()).orEmpty() + "${place.arrivalTimestamp}-${place.departureTimestamp}").apply()
    }

    /** Czy wykryty postój to ten, który użytkownik już poprawił lub usunął (pokrywa się co najmniej w połowie). */
    fun covers(place: PlaceEntity): Boolean = prefs.getStringSet(place.sessionId.toString(), emptySet()).orEmpty().any { range ->
        val from = range.substringBefore('-').toLongOrNull() ?: return@any false
        val to = range.substringAfter('-').toLongOrNull() ?: return@any false
        val overlap = minOf(to, place.departureTimestamp) - maxOf(from, place.arrivalTimestamp)
        overlap > 0 && overlap * 2 >= minOf(to - from, place.departureTimestamp - place.arrivalTimestamp)
    }

    fun move(from: Long, to: Long) {
        val moved = prefs.getStringSet(from.toString(), emptySet()).orEmpty()
        if (moved.isEmpty()) return
        prefs.edit().putStringSet(to.toString(), prefs.getStringSet(to.toString(), emptySet()).orEmpty() + moved).remove(from.toString()).apply()
    }

    fun clear(sessionId: Long) = prefs.edit().remove(sessionId.toString()).apply()
}
