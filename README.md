# Dziennik Tras

Aplikacja na Androida do całodziennego śledzenia GPS. Sama wykrywa podróże i postoje,
pokazuje trasę na mapie i prowadzi kilometrówkę.

## Mapy: tylko OpenStreetMap

Aplikacja nie korzysta z Google Maps ani z żadnego klucza Google Maps API.

| Funkcja | Usługa |
| --- | --- |
| Podkład mapy | MapTiler (dane OSM) z kluczem `MAPTILER_KEY`, bez klucza OpenStreetMap; w trybie ciemnym przyciemniany w aplikacji |
| Adres z pozycji i wyszukiwanie adresu | MapTiler Geocoding albo Nominatim (OSM, maks. 1 zapytanie/s) |
| Dopasowanie trasy do dróg | OSRM (dane OSM) |
| Nawigacja głosowa | OsmAnd, Organic Maps lub CoMaps; bez nich openstreetmap.org |

Dane mapy © [współtwórcy OpenStreetMap](https://www.openstreetmap.org/copyright), licencja ODbL.

## Grupa – wspólna mapa

Zakładka **Grupa**: tworzysz grupę (dostajesz 6-znakowy kod) albo dołączasz kodem od znajomego.
Każda osoba widzi pozostałe na mapie w swoim telefonie; pozycja jest wysyłana co ok. 15 s,
gdy śledzenie jest włączone. Udostępnianie można wyłączyć jednym przełącznikiem.
Serwer: Supabase (schemat w `supabase/migrations/`).

## Wygląd

- Własny motyw (grafit, ciepła biel i pomarańczowy akcent) w wersji jasnej i ciemnej, zgodnej z ustawieniem telefonu.
- Kroje pisma: [Barlow](https://github.com/jpt/barlow) do nagłówków i liczb (styl znaków drogowych) oraz [Inter](https://rsms.me/inter/) do tekstu – oba na licencji SIL OFL 1.1 (`third_party/Barlow-OFL.txt`, `third_party/Inter-OFL.txt`).
- Wspólne elementy interfejsu w `ui/components/DesignKit.kt`.
- Podgląd ekranów bez telefonu: `gradle recordRoborazziDebug` zapisuje zrzuty w `app/build/screens/`.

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

## Sklep Play

Instrukcja publikacji, gotowe teksty i grafiki: [`play-store/`](play-store/README.md).
Polityka prywatności: https://dziennik-tras.netlify.app/prywatnosc/
