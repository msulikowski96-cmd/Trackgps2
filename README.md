# Dziennik Tras

Aplikacja na Androida do całodziennego śledzenia GPS. Sama wykrywa podróże i postoje,
pokazuje trasę na mapie i prowadzi kilometrówkę.

## Mapy: tylko OpenStreetMap

Aplikacja nie korzysta z Google Maps ani z żadnego klucza Google Maps API.

| Funkcja | Usługa |
| --- | --- |
| Podkład mapy | MapTiler (dane OSM) z kluczem `MAPTILER_KEY`, bez klucza OpenStreetMap; w trybie ciemnym przyciemniany w aplikacji |
| Adres z pozycji i wyszukiwanie adresu | MapTiler Geocoding albo Nominatim (OSM, maks. 1 zapytanie/s) |
| Mapa TomTom, korki i czas dojazdu z ruchem (opcjonalnie) | TomTom, klucz wklejany przez użytkownika w aplikacji |
| Dopasowanie trasy do dróg, czasy przejazdu do układania kolejności | OSRM (dane OSM) |
| Nawigacja głosowa | w aplikacji, z kluczem TomTom (skręty, korki, polski głos); bez klucza OsmAnd, Organic Maps, CoMaps albo openstreetmap.org |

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
- W Trasach można ustawić adres początkowy i końcowy (wpisany, z mojej pozycji albo „taki sam jak początek”). Układanie
  kolejności zaczyna wtedy od adresu początkowego (bez niego: od pozycji GPS) i kończy blisko końcowego (`RouteClustering.orderWithEndpoints`,
  najbliższy sąsiad plus poprawki 2-opt). Adresy zapisują się w telefonie (`RoutePlanStore`). Tak samo układane są trasy
  ze zdjęć, z wklejonej listy i ze skanu AI. Na mapie tras początek to znacznik **S**, a koniec **K**.
- Kolejność liczy się według czasu przejazdu po drogach (`RouteOptimizer`, `RoadTravelTimes`: OSRM Table, do 200 punktów). Z kluczem TomTom kolejność jest poprawiana według ruchu w tej chwili (do 150 punktów).
- Adres, którego OpenStreetMap nie zna co do budynku, sprawdza jeszcze TomTom (`TomTomGeocoder`), gdy użytkownik wkleił klucz.
- Mapa TomTom (`TomTomMap`) i korki na żywo (`data/traffic`): ikona świateł na mapie ekranu głównego → wklejenie darmowego klucza TomTom. Potem mapy TomTom z korkami (telefon i Android Auto), droga do punktów prawdziwymi ulicami z ominięciem korków, znak ograniczenia prędkości przy liczniku, wypadki, roboty i zamknięte drogi z ostrzeżeniem 2 km wcześniej oraz czas dojazdu z ruchem.
  Bez internetu albo gdy serwer nie odpowiada, liczona jest odległość w linii prostej, a komunikat o tym mówi.
- Karta „Prowadzenie punkt po punkcie” na ekranie głównym pojawia się po wklejeniu adresów (Historia → Wklej adresy) i prowadzi
  tylko po nich (`PastedGuidance`). Wklejone adresy dopisują się do dzisiejszej trasy: liczą się w „Trasa na dziś” i w Historii jest
  jeden dzień, a nie dwie trasy. „Zapisz w Trasach” tworzy z nich stałą trasę w bazie adresów. W oknie wklejania można wpisać
  punkt początkowy i końcowy (`PasteOrder`, zapamiętywane na następny raz); puste pola oznaczają start z pozycji GPS
  (`CurrentPosition`) i koniec w ostatnim punkcie. Punkty te nie są przystankami, a do historii dnia trafiają tylko odwiedzone punkty.
- Brakujący punkt można dodać, przytrzymując palec na mapie trasy; tak samo ustawia się pozycję punktu, którego adresu nie znaleziono.
- Punkt, pod który dziś nie dojechałeś, oznaczasz jako „Nie było go dziś” (czerwony z ✕). Nie liczy się do zaliczonych
  i nie trafia do historii dnia (kolumna `missed` w `stop_visits`, `MIGRATION_4_5`).
- Adres, którego nie znaleziono na mapie, i zdjęcie bez GPS nie dostają zmyślonej pozycji – są pomijane z komunikatem
  albo czekają, aż poprawisz adres.
- Przed startem dnia wybierasz trasę. Gdy podjedziesz pod punkt (domyślnie ±20 m, do wyboru 15–50 m), usługa GPS
  zapisze go w historii dnia i pokaże powiadomienie. Punkt leżący między dwoma odczytami GPS też się liczy.
- Tabele `route_groups`, `route_stops` i `stop_visits` są w bazie od wersji 3 (`MIGRATION_2_3`).

## Historia dni

- Jeden dzień to jeden wpis: STOP i ponowny START tego samego dnia kontynuują go (kilometry, czas i postęp trasy zostają, przerwa się nie liczy).
- Starsze, rozdzielone wpisy z tą samą datą można połączyć przyciskiem w Historii. Trasy ułożone ze zdjęć są w osobnej sekcji i nie liczą się do statystyk.
- Punkty dnia można poprawiać: dotknij punktu w szczegółach dnia, żeby zmienić nazwę, godzinę, notatkę, kategorię lub miejsce albo go usunąć.
  „Dodaj punkt” dopisuje brakujący (z adresu albo z miejsca, w którym auto było o wybranej godzinie).

## Statystyki, rekordy i ruch dnia

- **Statystyki** (Historia): tydzień, miesiąc albo rok – dystans z porównaniem do poprzedniego okresu, czas w ruchu,
  dni z jazdą, średnio na dzień, średnia i maksymalna prędkość, postoje, wykres dzień po dniu (w roku miesiąc po miesiącu),
  najdłuższy przejazd, pora dnia (minuty w ruchu w każdej godzinie i zwykła pora startu i końca), dni tygodnia,
  styl jazdy, koszt paliwa, środki transportu (dystans, czas, przejazdy) i 5 najczęstszych miejsc.
- **Rekordy**: łączny dystans, dni z jazdą, bieżąca i najdłuższa seria dni, najdłuższy dzień i przejazd,
  najwyższa prędkość (powyżej 250 km/h uznajemy za błąd GPS), ulubione miejsce.
- **Ruch i aktywność** (pulpit i szczegóły dnia): oś dnia z przejazdami i postojami, pierwszy i ostatni ruch,
  najdłuższy przejazd i postój, aktywność fizyczna (pieszo, rower), środki transportu i profil prędkości z punktów GPS.
- Średnia prędkość liczona jest z dystansu i czasu przejazdów samochodem (spacer jej nie zaniża).

## Wygląd

- Mapa na cały ekran na Śledzeniu, w Trasach i w dniu z Historii: u góry najbliższy punkt, z boku pasek trasy, reszta w panelu wysuwanym z dołu.
- Własny motyw (granat i zieleń) w wersji jasnej i ciemnej, zgodnej z ustawieniem telefonu.
- Krój pisma: [Red Hat Display i Red Hat Text](https://github.com/RedHatOfficial/RedHatFont) na licencji SIL OFL 1.1 (`third_party/RedHat-OFL.txt`).
- Wspólne elementy interfejsu w `ui/components/DesignKit.kt`.
- Podgląd ekranów bez telefonu: `gradle recordRoborazziDebug` zapisuje zrzuty w `app/build/screens/`.

## Budowanie

Potrzebne: JDK 17+, Android SDK (API 36) i Gradle 9.3.1.

```bash
cp .env.example .env   # opcjonalnie: wpisz klucze
gradle assembleDebug
gradle testDebugUnitTest
```

APK instalowany w telefonie buduje się lokalnie: `gradle assembleRelease -Psideload` (podpis kluczem `debug.keystore`
z repozytorium, zgodnym z wcześniej instalowanymi wersjami). Workflow GitHub Actions nie jest używany.

## Android Auto

Wygląd jak na telefonie (`AutoDesign`: te same kolory, kroje i ikony). Na mapie jest granatowy pulpit z prędkością, dystansem,
czasem i postępem trasy oraz karta ostrzeżeń (`AutoDashboardPainter`); menu to kafelki. Układ list i przycisków narzuca Android Auto.
Podgląd mapy bez auta: `gradle testDebugUnitTest --tests 'com.example.AutoDashboardScreenshotTest'` → `app/build/screens/auto_*.png`.

Szablony nawigacji z mapą OSM na ekranie auta (`androidauto/`): trasa na dziś z postępem, „Zalicz” i „Nie było go dziś”,
prowadzenie do najbliższego punktu, układanie kolejności z uwzględnieniem startu i końca, radary i zgłoszenia.
Ostrzeżenia pokazują rodzaj zdarzenia: fotoradar z limitem, kontrola drogowa (K), wypadek (W), korek (Z).

## Sklep Play

Aplikacja nie jest publikowana w Sklepie Play – instaluje się ją z pliku APK. Materiały przygotowane wcześniej
(teksty, grafiki, instrukcja) zostały w [`play-store/`](play-store/README.md).
Polityka prywatności: https://dziennik-tras.netlify.app/prywatnosc/
