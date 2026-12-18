package com.example.data.cloud

import android.content.Context
import com.google.firebase.FirebaseApp

/**
 * Firebase (logowanie Google i synchronizacja z chmurą) jest opcjonalny: działa tylko wtedy, gdy przy budowaniu
 * był dostępny plik app/google-services.json. Bez niego aplikacja działa lokalnie, bez ekranu logowania.
 */
object FirebaseSetup {
    /** Czy Firebase został skonfigurowany (jest `google-services.json`). */
    fun isConfigured(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    /** Identyfikator klienta Google dla logowania; null, gdy brak konfiguracji Firebase. */
    fun webClientId(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id != 0) context.getString(id) else null
    }
}
