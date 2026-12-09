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

## Trasy – baza adresów

- Import listy adresów: wklejony tekst albo plik Excel (XLSX), CSV lub TXT. Rozpoznawane kolumny to
  Nazwa, Adres (albo Ulica, Kod, Miasto), Trasa, Lat i Lon. W tekście wiersz „Trasa 2:” zaczyna nową trasę.
- Adresy są wyszukiwane na mapie przez Nominatim (najwyżej 1 na sekundę). Nieznaleziony adres można poprawić
  albo ustawić jego pozycję „w mojej pozycji”.
- Trasy można podzielić automatycznie według położenia i ułożyć w nich kolejność od najbliższego punktu.
- Przed startem dnia wybierasz trasę. Gdy podjedziesz pod punkt (domyślnie ±20 m, do wyboru 15–50 m), usługa GPS
  zapisze go w historii dnia i pokaże powiadomienie. Punkt leżący między dwoma odczytami GPS też się liczy.
- Tabele `route_groups`, `route_stops` i `stop_visits` są w bazie od wersji 3 (`MIGRATION_2_3`).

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
