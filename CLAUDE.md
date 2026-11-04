# Dziennik Tras – instrukcje dla Claude

## Język
- Z użytkownikiem rozmawiaj zawsze po polsku.

## Budowanie APK
- APK buduj **wyłącznie lokalnie** w sesji (nie w GitHub Actions) i wysyłaj plik użytkownikowi w czacie.
- Nie polegaj na workflow `.github/workflows/build-apk.yml` i nie zgłaszaj jego błędów (`startup_failure`) jako problemu.
- Kroki:
  1. Android SDK (API 36, build-tools 36.0.0) i Gradle 9.3.1 (wersja z `gradle/wrapper/gradle-wrapper.properties`).
  2. `local.properties` z `sdk.dir=...` oraz `debug.keystore` w katalogu głównym (oba w `.gitignore`), np.:
     `keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"`
  3. `gradle assembleRelease testDebugUnitTest` → `app/build/outputs/apk/release/app-release.apk`.
- Klucze API (`GEMINI_API_KEY`, `NVIDIA_API_KEY`) czytane są ze zmiennych środowiskowych, `.env` lub `local.properties`; nigdy nie wpisuj ich do kodu.

## Mapy
- Tylko OpenStreetMap (kafelki OSM/CARTO/OpenTopoMap, Nominatim, OSRM). Bez Google Maps API.
- Nominatim: maks. 1 zapytanie/s (limiter w `ReverseGeocoder`).

## Wygląd
- Kolory i style z motywu (`ui/theme`, `MaterialTheme.appColors`) i elementy z `ui/components/DesignKit.kt` – bez nowych kolorów wpisanych na sztywno.
- Podgląd ekranów: `gradle recordRoborazziDebug` → `app/build/screens/`.
