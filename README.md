# Dziennik Tras

Aplikacja na Androida do całodziennego śledzenia GPS. Sama wykrywa podróże i postoje,
pokazuje trasę na mapie i prowadzi kilometrówkę.

## Mapy: tylko OpenStreetMap

Aplikacja nie korzysta z Google Maps ani z żadnego klucza Google Maps API.

| Funkcja | Usługa |
| --- | --- |
| Podkład mapy | OpenStreetMap, CARTO (tryb ciemny), OpenTopoMap (teren) |
| Adres z pozycji i wyszukiwanie adresu | Nominatim (OSM), maks. 1 zapytanie/s |
| Dopasowanie trasy do dróg | OSRM (dane OSM) |
| Nawigacja głosowa | OsmAnd, Organic Maps lub CoMaps; bez nich openstreetmap.org |

Dane mapy © [współtwórcy OpenStreetMap](https://www.openstreetmap.org/copyright), licencja ODbL.

## Budowanie

Potrzebne: JDK 17+, Android SDK (API 36) i Gradle 9.3.1.

```bash
cp .env.example .env   # opcjonalnie: wpisz klucze
gradle assembleDebug
gradle testDebugUnitTest
```

APK budują też GitHub Actions przy każdym pushu (zakładka **Actions**, artefakt `dziennik-tras-v18-apk`).
Klucze dla CI ustawia się w **Settings → Secrets and variables → Actions**:
`GEMINI_API_KEY`, `NVIDIA_API_KEY`.
