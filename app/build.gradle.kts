import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
}

// Wtyczka Firebase wymaga pliku app/google-services.json (poza repozytorium). Bez niego aplikacja
// buduje się normalnie, tylko bez logowania Google i synchronizacji z chmurą.
if (file("google-services.json").exists()) {
  apply(plugin = "com.google.gms.google-services")
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.dzienniktras.geotracker"
    minSdk = 24
    targetSdk = 36
    versionCode = 39
    versionName = "39.0"
    // Klucze API nie są trzymane w repozytorium - patrz readSecret() na dole pliku.
    buildConfigField("String", "NVIDIA_API_KEY", "\"${readSecret("NVIDIA_API_KEY")}\"")
    buildConfigField("String", "GEMINI_API_KEY", "\"${readSecret("GEMINI_API_KEY")}\"")
    // Mapy i adresy MapTiler (dane OSM). Bez klucza aplikacja używa publicznych serwerów OSM.
    buildConfigField("String", "MAPTILER_KEY", "\"${readSecret("MAPTILER_KEY")}\"")
    // Serwer grup (Supabase). Klucz "publishable" jest z założenia publiczny – dostęp chronią funkcje w bazie.
    buildConfigField(
      "String", "SUPABASE_URL",
      "\"${readSecret("SUPABASE_URL").ifEmpty { "https://nkdogeurlyakivlaappt.supabase.co" }}\""
    )
    buildConfigField(
      "String", "SUPABASE_KEY",
      "\"${readSecret("SUPABASE_KEY").ifEmpty { "sb_publishable_UCBuyPJV1w9n0u7lKYb2VA__nAzj96U" }}\""
    )

    // Serwer „Oceń Kierowcę” (Cloudflare Workers + D1)
    buildConfigField(
      "String", "DRIVERS_API_URL",
      "\"${readSecret("DRIVERS_API_URL").ifEmpty { "https://ocen-kierowce.msulikowski96.workers.dev" }}\""
    )

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    // Klucz przesyłania do Google Play. Plik keystore.properties (poza repozytorium) wskazuje
    // plik .jks i hasła; ścieżkę można też podać w zmiennej PLAY_KEYSTORE_PROPERTIES.
    // Bez niego (albo z -Psideload) wydanie podpisuje się kluczem testowym debug.keystore.
    create("release") {
      val propsFile = (System.getenv("PLAY_KEYSTORE_PROPERTIES")?.let { file(it) })
        ?: rootProject.file("keystore.properties")
      val useUploadKey = propsFile.exists() && !project.hasProperty("sideload")
      if (useUploadKey) {
        val props = Properties().apply { propsFile.inputStream().use { load(it) } }
        storeFile = propsFile.parentFile.resolve(props.getProperty("storeFile"))
        storePassword = props.getProperty("storePassword")
        keyAlias = props.getProperty("keyAlias")
        keyPassword = props.getProperty("keyPassword")
      } else {
        storeFile = file("${rootDir}/debug.keystore")
        storePassword = "android"
        keyAlias = "androiddebugkey"
        keyPassword = "android"
      }
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug { signingConfig = signingConfigs.getByName("debugConfig") }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    // java.time (statystyki) także na Androidzie 7
    isCoreLibraryDesugaringEnabled = true
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

/**
 * Odczytuje klucz API (kolejno): ze zmiennej środowiskowej, z pliku .env, z local.properties.
 * Brak klucza = pusty tekst; aplikacja wtedy używa lokalnych algorytmów zamiast usług w chmurze.
 */
fun readSecret(name: String): String {
  System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
  for (fileName in listOf(".env", "local.properties")) {
    val file = rootProject.file(fileName)
    if (!file.exists()) continue
    file.readLines()
      .map { it.trim() }
      .firstOrNull { it.startsWith("$name=") }
      ?.substringAfter("=")
      ?.trim()
      ?.trim('"')
      ?.takeIf { it.isNotEmpty() }
      ?.let { return it }
  }
  return ""
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
  implementation(platform(libs.androidx.compose.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation(libs.androidx.car.app)
  implementation(libs.androidx.car.app.projected)
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  testImplementation(libs.androidx.car.app.testing)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
