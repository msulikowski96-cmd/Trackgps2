# Dziennik Tras – instrukcje dla Claude

## Język
- Z użytkownikiem rozmawiaj zawsze po polsku.

## Budowanie APK
- APK buduj **wyłącznie lokalnie** w sesji (nie w GitHub Actions) i wysyłaj plik użytkownikowi w czacie.
- Nie polegaj na workflow `.github/workflows/build-apk.yml` i nie zgłaszaj jego błędów (`startup_failure`) jako problemu.
- Kroki:
  1. Android SDK (API 36, build-tools 36.0.0) i Gradle 9.3.1 (wersja z `gradle/wrapper/gradle-wrapper.properties`).
  2. `local.properties` z `sdk.dir=...` (w `.gitignore`). Klucz `debug.keystore` (SHA-1 `C9:FF:8A:D3:…:07:1F`) **jest w repozytorium** –
     nim podpisane są APK instalowane u użytkownika. **Nigdy nie generuj nowego** (inny podpis = aplikacja się nie zaktualizuje,
     a odinstalowanie kasuje historię tras). To nie jest klucz Sklepu Play.
  3. `gradle assembleRelease testDebugUnitTest` → `app/build/outputs/apk/release/app-release.apk`.
- Klucze API (`GEMINI_API_KEY`, `MAPTILER_KEY`) czytane są ze zmiennych środowiskowych, `.env` lub `local.properties`; nigdy nie wpisuj ich do kodu.

## Wydanie do Sklepu Play
- **Stan: projekt zamknięty bez publikacji w Sklepie Play (decyzja użytkownika).** Aplikację instaluje się z APK
  (`gradle assembleRelease -Psideload`). Poniższe dotyczy tylko sytuacji, gdyby użytkownik wrócił do Sklepu.
- Paczka do sklepu: `gradle bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`, podpisana
  **kluczem przesyłania** z `keystore.properties` + `dziennik-tras-upload.jks` (katalog główny, poza gitem).
  Plików klucza nie ma w repo – poproś użytkownika o ich przesłanie. Nigdy nie generuj nowego klucza przesyłania.
- Paczkę do sklepu buduj **bez** klucza Gemini (`env -u GEMINI_API_KEY ...`), za to z `MAPTILER_KEY`
  (bez niego mapy idą z serwerów OSM, których zasady nie pozwalają na publikowane aplikacje).
- APK do bezpośredniej instalacji u użytkownika: `gradle assembleRelease -Psideload` (klucz `debug.keystore`,
  zgodny z wcześniej instalowanymi APK).
- Przy każdym wydaniu podnieś `versionCode` w `app/build.gradle.kts`.
- Instrukcja publikacji, teksty karty i formularze: `play-store/README.md`; grafiki: `play-store/graphics/`.
- Strona z polityką prywatności: `site/` → Netlify, projekt `dziennik-tras`
  (https://dziennik-tras.netlify.app/prywatnosc/). Po zmianach w `site/` wdróż ponownie przez Netlify MCP.
- Narzędzia testowe (symulator, przykładowe dane) są widoczne tylko w wersji debug (`showDebugTools`).

## Serwer grup (Supabase)
- Projekt Supabase `dziennik-tras` (ref `nkdogeurlyakivlaappt`, eu-central-1). Schemat: `supabase/migrations/`.
- Dostęp tylko przez funkcje RPC (`create_group`, `join_group`, `get_group`, `update_location`, …);
  tabele mają RLS bez polityk. Każde wywołanie sprawdza id + sekret urządzenia.
- Klucz `sb_publishable_…` jest publiczny z założenia, więc może być domyślną wartością w `build.gradle.kts`.
- Zmiany w bazie: nowy plik w `supabase/migrations/`. Jeśli narzędzie MCP nie dostanie potwierdzenia
  od użytkownika, wyślij mu plik SQL do wklejenia w SQL Editor.

## Zakładka „Kierowcy” (Oceń kierowcę)
- Połączona aplikacja z repo `msulikowski96-cmd/Lols`: ocenianie stylu jazdy po numerze rejestracyjnym.
- Serwer: Cloudflare Workers + D1 (`https://ocen-kierowce.msulikowski96.workers.dev`, kod w repo Lols, katalog `worker/`);
  adres w `BuildConfig.DRIVERS_API_URL`. Osobne konto (e-mail + hasło), token w prefs `driver_ratings`.
- Treści użytkowników: zasady akceptowane przy rejestracji, zgłaszanie opinii, usuwanie konta w Profilu – nie usuwać.

## Android Auto i konto Google (Firebase)
- Android Auto: `androidauto/` (szablony nawigacji, mapa OSM na powierzchni ekranu auta). Kolory na tej mapie bierz z motywu (`MapColors`, `HazardColors`) przez `toArgb()`.
  Wygląd: `AutoDesign` (ikony, odznaki, kroje) i `AutoDashboardPainter` (pulpit na mapie); mapa w aucie też zostaje jasna (nocą tylko przygaszona).
- Logowanie Google i synchronizacja z chmurą (Firestore: trasy, baza adresów, garaż, historia) są **opcjonalne**: działają tylko, gdy przy budowaniu jest
  `app/google-services.json` (poza repozytorium, nie generuj go). Bez niego wtyczka Firebase się nie stosuje, a aplikacja działa lokalnie bez ekranu logowania
  (`FirebaseSetup.isConfigured`). Ten plik daje użytkownik; dopiero z nim `FirebaseAuthRoot` wymaga logowania.
- Nazwa aplikacji to „Dziennik Tras”, `rootProject.name` w `settings.gradle.kts` tak samo. Nie zmieniaj jej, a `versionCode` nigdy nie obniżaj (Android nie zaktualizuje aplikacji).
- Kolory ostrzeżeń drogowych (fotoradar, kontrola, wypadek, korek): `HazardColors` w `ui/theme/Color.kt`.

## Historia dni
- Jeden dzień kalendarzowy = jeden wpis. Ponowny START tego samego dnia kontynuuje go (`startNewDaySession`), a przerwa trafia do `breakMillis`.
  Czas trasy licz zawsze przez `DaySessionEntity.durationMillis()`, nie `endTime - startTime`.
- Trasy ułożone z adresów/zdjęć (`isPlannedRoute`, dopisek po dacie) nie są dniami: osobna sekcja, bez statystyk.
- Punkty dnia można poprawiać i usuwać (`PlaceEditDialog`, `TrackingRepository.updatePlace/deletePlace`). Poprawione i usunięte postoje
  pamięta `EditedStays`, bo `recalculateSession` liczy dzień od nowa ze śladu GPS – nie omijaj tej listy.

## Trasa z zakładki Trasy a wklejone adresy
- Wklejone adresy dopisują się do dzisiejszej trasy (decyzja użytkownika): wspólny licznik „Trasa na dziś” i **jeden wpis w Historii** –
  nie twórz dla nich osobnej sesji. Zapisana trasa w bazie adresów się nie zmienia, wklejone są tylko na dziś (`PastedGuidance`).
- Karta „Prowadzenie punkt po punkcie” pokazuje **tylko wklejone adresy**; punkty z zakładki Trasy zapisują się w tle.
- Do historii dnia trafiają tylko odwiedzone punkty. Kolejność liczy `RouteOptimizer.optimize` od aktualnego GPS (`CurrentPosition`),
  a gdy użytkownik wpisał w oknie wklejania punkt początkowy lub końcowy (`PasteOrder`) – od niego i do niego. Gdy coś już odwiedzono,
  kolejne adresy i „Ułóż od mojej pozycji” liczą od GPS, ale nadal do wybranego końca. Start i koniec nie są przystankami.

## Mapy
- Tylko OpenStreetMap (kafelki OSM i OpenTopoMap, Nominatim, OSRM). Bez Google Maps API. Jedyny wyjątek (decyzja użytkownika): TomTom – mapa i ruch na żywo.
- Mapa TomTom (`TomTomMap`): gdy użytkownik wkleił klucz, zastępuje style Szczegółowa i Spokojna na **wszystkich** mapach (także Android Auto);
  Teren zostaje z OpenTopoMap. Po odmowie serwera (klucz, limit) aplikacja sama wraca do OSM. Bez klucza wszystko działa na OSM.
- Ruch na żywo (`data/traffic`): korki na mapie i czas dojazdu, tylko gdy użytkownik wklei w aplikacji swój klucz TomTom
  (prefs `live_traffic`; klucza nie wpisuj do kodu ani do APK). Darmowy limit jest miesięczny (200 tys. kafelków, 20 tys. tras), dlatego pytaj
  zawsze przez `TrafficTravelTimes`/`TrafficWatch` (wynik ważny 3 min) i `TrafficTiles` (512 px, odświeżanie co 5 min).
  Opóźnienie licz z `noTrafficTravelTimeInSeconds`, bo `trafficDelayInSeconds` bywa zerem mimo korków. W testach podmieniaj `TrafficTravelTimes.fetch`.
- Droga po ulicach i ograniczenia prędkości (`RoadPath`) przychodzą w tym samym zapytaniu co czas dojazdu (`TrafficEta.path`) – nie dodawaj osobnego.
  Znak limitu jest tylko, gdy auto jedzie tą drogą (`limitAt`). Bez klucza zostają proste przerywane kreski.
- Przycisk „Nawiguj” (`openNavigation`, decyzja użytkownika): z kluczem TomTom prowadzi w aplikacji (`InAppNavigation`, `TurnByTurnGuide`, `NavigationScreen`),
  bez klucza otwiera inną aplikację (`openNavigationInExternalApp`). Trasa, wskazówki `pl-PL`, korki i limity to jedno zapytanie `calculateRoute`;
  nowe tylko po zjechaniu z trasy (auto musi się ruszyć) i co 5 min w ruchu. Głos: systemowy TTS (`NavigationVoice`). Do auta na parkingu trasa piesza.
  Nawigacja nie zapisuje nic w Historii. W testach podmieniaj `TrafficTravelTimes.fetch` i `InAppNavigation.fixes`.
- Zdarzenia na drodze: `RoadIncidents` (wspólna pamięć telefonu i Android Auto), limit tylko 2,5 tys. zapytań miesięcznie: co 5 min w ruchu, 20 min na postoju.
  Ostrzegamy wyłącznie o zdarzeniach na naszej trasie i w naszym kierunku (`onPath`), 2 km wcześniej. Fotoradarów TomTom nie podaje.
- Mapy są zawsze jasne, także w trybie ciemnym aplikacji (odwrócone kafelki były nieczytelne). Style: Szczegółowa, Spokojna, Teren. CARTO wymaga klucza API – nie używać.
- Nominatim: maks. 1 zapytanie/s (limiter w `ReverseGeocoder`). TomTom (`TomTomGeocoder`) pytamy o adres tylko, gdy OSM nie trafił w budynek;
  wynik musi mieć ten sam numer domu i miejscowość. W testach podmieniaj `TomTomGeocoder.fetch`.
- Kolejność tras: zawsze przez `RouteOptimizer.optimize` – czasy przejazdu z OSRM Table (`RoadTravelTimes`, do 100 punktów na zapytanie, maks. 1/s),
  a bez internetu linia prosta. Z kluczem TomTom (`trafficKey`) kolejność poprawia ruch na żywo: pytamy tylko o czasy na ułożonej trasie
  (`TrafficTravelTimes.legs`, do 6 zapytań z limitu 20 tys.). Nie używaj Matrix Routing – darmowy limit to 2,5 tys. i ok. 14 punktów naraz. W testach podmieniaj `RoadTravelTimes.fetch`, żeby nie łączyły się z siecią.

## Wygląd
- Kolory i style z motywu (`ui/theme`, `MaterialTheme.appColors`) i elementy z `ui/components/DesignKit.kt` – bez nowych kolorów wpisanych na sztywno.
- Styl (decyzja użytkownika: „mapa na cały ekran”): granat + zieleń na chłodnej bieli. Pomarańczowy, żółty i czerwony tylko na ostrzeżenia, korki i Stop,
  niebieski na własną pozycję. Nagłówki i liczby krojem Red Hat Display, tekst Red Hat Text. Napisy zwykłą wielkością liter, bez WERSALIKÓW.
- Śledzenie, Trasy i dzień z Historii stoją na `MapSheetLayout` (`ui/components/MapLayout.kt`): mapa pod spodem, stały element u góry, panel z dołu.
  Nowe karty Śledzenia dodawaj do panelu. Mapy dostają `contentPadding`, żeby środek i przyciski trzymały się widocznej części. Te ekrany same obsługują pasek stanu.
  Bez gradientów, ozdobnych kół i kolorowych „pastelowych” kafelków. Kolory na mapie: `MapColors`, kategorie punktów: `CategoryColors`.
- Podgląd ekranów: `gradle recordRoborazziDebug` → `app/build/screens/`; zrzuty do sklepu: `--tests 'com.example.StoreScreenshotsTest'` → `app/build/store/`.
