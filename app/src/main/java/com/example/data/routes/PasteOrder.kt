package com.example.data.routes

import android.content.Context
import org.json.JSONException
import org.json.JSONObject

/** Jak ułożyć wklejone adresy: skąd zacząć i gdzie skończyć. Punkty początkowy i końcowy nie są przystankami. */
data class PasteOrder(
    /** false = kolejność taka, jak wklejono. */
    val optimize: Boolean = true,
    /** null = aktualna pozycja GPS. */
    val start: RouteEndpoint? = null,
    /** null = trasa kończy się w ostatnim punkcie. */
    val end: RouteEndpoint? = null
) {
    companion object {
        private const val PREFS = "paste_order"
        private const val KEY = "last"

        /** Zapamiętuje adresy, żeby przy następnym wklejaniu były już wpisane. */
        fun remember(context: Context, order: PasteOrder) {
            val json = JSONObject().put("start", order.start.toJson()).put("end", order.end.toJson())
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json.toString()).apply()
        }

        /** Ostatnio użyte adresy; za pierwszym razem adres końcowy ustawiony w zakładce Trasy. */
        fun last(context: Context): PasteOrder {
            val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            return try {
                saved?.let { JSONObject(it) }?.let { PasteOrder(start = it.endpoint("start"), end = it.endpoint("end")) }
            } catch (_: JSONException) {
                null
            } ?: PasteOrder(end = RoutePlanStore.current(context).end)
        }
    }
}

internal fun RouteEndpoint?.toJson(): Any =
    if (this == null) JSONObject.NULL else JSONObject().put("label", label).put("lat", latitude).put("lon", longitude)

internal fun JSONObject.endpoint(key: String): RouteEndpoint? =
    optJSONObject(key)?.let { RouteEndpoint(it.getString("label"), it.getDouble("lat"), it.getDouble("lon")) }
