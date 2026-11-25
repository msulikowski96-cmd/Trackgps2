# Dziennik Tras – publikacja w Sklepie Google Play

Wszystko, czego potrzeba do publikacji: pliki, gotowe teksty do wklejenia i kolejność kroków w Play Console.

## 0. Zanim zaczniesz

| Co | Gdzie / stan |
| --- | --- |
| Paczka do sklepu (AAB) | `dziennik-tras-20.aab` – wysyłana w czacie (budowana lokalnie) |
| Klucz przesyłania | `dziennik-tras-upload.jks` + `keystore.properties` – **przechowuj bezpiecznie, poza repozytorium** |
| Polityka prywatności | https://dziennik-tras.netlify.app/prywatnosc/ |
| Usuwanie danych | https://dziennik-tras.netlify.app/usun-dane/ |
| Ikona 512×512 | `graphics/ikona-512.png` |
| Grafika 1024×500 | `graphics/grafika-1024x500.png` |
| Zrzuty ekranu (1080×1920) | `graphics/screenshots/` |
| Klucz MapTiler | **wymagany przed wydaniem** – załóż konto na https://cloud.maptiler.com i podaj klucz, żeby wpisać go do budowy (`MAPTILER_KEY`) |

> Klucz przesyłania: jeśli go zgubisz, aktualizacje wymagają procedury resetu klucza w Play Console
> (możliwe, bo aplikacją podpisuje Google – „Podpisywanie aplikacji przez Google Play”), ale trwa to kilka dni.

## 1. Utworzenie aplikacji

Play Console → **Utwórz aplikację**
- Nazwa: **Dziennik Tras – GPS i kilometry**
- Język domyślny: **polski (pl-PL)**
- Aplikacja / gra: **Aplikacja** · Bezpłatna: **Tak**
- Zaznacz zgodność z zasadami dla deweloperów i przepisami eksportowymi USA.

## 2. Karta w sklepie (Rozwój → Obecność w sklepie → Główna karta)

**Nazwa aplikacji (≤30 znaków):**
```
Dziennik Tras – GPS i kilometry
```

**Krótki opis (≤80 znaków):**
```
Automatyczny dziennik tras: postoje, kilometrówka i wspólna mapa z rodziną.
```

**Pełny opis (≤4000 znaków):**
```
Dziennik Tras sam zapisuje Twój dzień w drodze. Naciśnij START rano, a wieczorem zobaczysz całą trasę na mapie, wszystkie postoje, przejechane kilometry i czas w ruchu.

NAJWAŻNIEJSZE FUNKCJE
• Całodzienne śledzenie trasy GPS – także przy wygaszonym ekranie
• Automatyczne wykrywanie podróży i postojów (np. „Biuro, 1 h 25 min”)
• Rozpoznawanie środka transportu: samochód, rower, pieszo
• Licznik kilometrów pojazdu: stan na początku i końcu dnia
• Kilometrówka – miesięczny raport z licznika i GPS, eksport do Excela (CSV)
• Historia dni z osią czasu, wykresem prędkości i wysokości
• Eksport trasy do GPX i KML
• Trasa z adresów lub zdjęć – wklej listę adresów i jedź punkt po punkcie
• Optymalizacja kolejności punktów (najkrótsza trasa)
• Nawigacja do kolejnych punktów w OsmAnd lub Organic Maps
• Pauza i szybkie oznaczanie punktu na trasie („Jestem na punkcie”)
• Pływający mini-pasek z prędkością nad innymi aplikacjami
• Tryb jasny i ciemny

GRUPA – WSPÓLNA MAPA
Utwórz grupę dla rodziny lub znajomych i wyślij im 6-znakowy kod. Każda osoba widzi pozostałe na mapie w swoim telefonie – z imieniem, odległością i informacją, kiedy pozycja była aktualizowana. Udostępnianie włączasz i wyłączasz jednym przełącznikiem, a swoje dane z serwera usuniesz jednym przyciskiem.

PRYWATNOŚĆ
Twoje trasy, postoje i kilometry są zapisywane tylko w telefonie. Na serwer trafia wyłącznie Twoja bieżąca pozycja i imię – i tylko wtedy, gdy należysz do grupy i masz włączone udostępnianie. Bez reklam, bez śledzenia analitycznego.

Mapy na danych OpenStreetMap (© współtwórcy OpenStreetMap, © MapTiler).
```

**Grafika:** ikona `graphics/ikona-512.png`, grafika `graphics/grafika-1024x500.png`,
zrzuty telefonu: wszystkie z `graphics/screenshots/` (kolejność 1→5).

**Kategoria:** Mapy i nawigacja · **Tagi:** GPS, Nawigacja, Narzędzia
**Kontakt:** e-mail `msulikowski96@gmail.com`, strona `https://dziennik-tras.netlify.app/`

## 3. Treść aplikacji (Zasady → Treść aplikacji)

### Polityka prywatności
```
https://dziennik-tras.netlify.app/prywatnosc/
```

### Dostęp do aplikacji
„**Wszystkie lub niektóre funkcje są ograniczone**” – zakładka **Kierowcy** wymaga konta.
Załóż w aplikacji konto testowe (np. `recenzent.play@…` z hasłem) i podaj je tu z instrukcją:
„Zakładka Kierowcy → Zaloguj się”. Pozostałe funkcje działają bez logowania.

### Reklamy
**Nie**, aplikacja nie zawiera reklam.

### Ocena treści (kwestionariusz IARC)
- Kategoria: **Wszystkie pozostałe typy aplikacji** (narzędzia / użytkowe)
- Przemoc, seks, wulgaryzmy, substancje, hazard: **Nie**
- Czy użytkownicy mogą się komunikować / wymieniać treści: **Tak** – publiczne opinie o stylu jazdy
  (zakładka Kierowcy; jest zgłaszanie opinii, zasady akceptowane przy rejestracji, ukrywanie po 3 zgłoszeniach)
- **Czy aplikacja udostępnia innym użytkownikom bieżącą lokalizację użytkownika: Tak**
- Zakupy cyfrowe: **Nie**

### Grupa docelowa
**18 lat i więcej** (aplikacja nie jest kierowana do dzieci).

### Bezpieczeństwo danych
Ogólne:
- Czy aplikacja zbiera lub udostępnia dane użytkownika? **Tak**
- Czy wszystkie dane są szyfrowane podczas przesyłania? **Tak**
- Czy użytkownik może poprosić o usunięcie danych? **Tak** → link `https://dziennik-tras.netlify.app/usun-dane/`
- Konta: logowanie jest potrzebne tylko w zakładce Kierowcy. Usuwanie konta: w aplikacji (Kierowcy → Profil →
  „Usuń konto i opinie”) i na stronie `https://dziennik-tras.netlify.app/usun-dane/` (wymóg Google dla aplikacji z kontami).
  Dane funkcji Grupa usuwa się w aplikacji (Grupa → „Usuń moje dane z serwera”).

Typy danych (zaznacz tylko te):

| Typ danych | Zbierane | Udostępniane* | Opcjonalne | Cel |
| --- | --- | --- | --- | --- |
| Lokalizacja – **dokładna** | Tak | Nie | Tak (tylko funkcja Grupa i wyszukiwanie adresów) | Funkcje aplikacji |
| Lokalizacja – przybliżona | Tak | Nie | Tak | Funkcje aplikacji |
| Dane osobowe – **imię** (pseudonim w grupie) | Tak | Nie | Tak | Funkcje aplikacji |
| Identyfikatory urządzenia lub inne (losowy identyfikator aplikacji) | Tak | Nie | Tak | Funkcje aplikacji |
| Dane osobowe – **adres e-mail** (konto Kierowcy) | Tak | Nie | Tak | Zarządzanie kontem |
| Wiadomości / **inne treści użytkownika** (opinie o stylu jazdy, numer rejestracyjny) | Tak | Tak (publiczne opinie) | Tak | Funkcje aplikacji |
| Informacje o aplikacji – bateria nie jest osobnym typem danych; urządzenia Bluetooth zostają w telefonie | – | – | – | – |

\* Przekazanie pozycji innym członkom grupy na wyraźne żądanie użytkownika i przekazanie danych
dostawcom usług (Supabase, Cloudflare, MapTiler) działającym w imieniu aplikacji **nie** jest „udostępnianiem”
w rozumieniu formularza Google.

Dla każdego typu: „dane są przetwarzane tymczasowo”: **Nie**; „zbieranie jest wymagane”: **Nie, użytkownik może wybrać**.

### Uprawnienia: lokalizacja w tle (Zasady → Uprawnienia aplikacji → Lokalizacja)
**Główna funkcja korzystająca z lokalizacji w tle:**
```
Całodzienny zapis trasy. Po naciśnięciu START aplikacja rejestruje trasę, wykrywa postoje i liczy przejechane kilometry przez cały dzień – także przy wygaszonym ekranie i gdy użytkownik korzysta z innych aplikacji (np. nawigacji). Zapis trwa do naciśnięcia STOP i jest sygnalizowany stałym powiadomieniem. Bez lokalizacji w tle trasa miałaby luki za każdym razem, gdy ekran gaśnie.
```
**Film (YouTube, niepubliczny, 30–60 s) – co nagrać:**
1. Uruchomienie aplikacji → START → okno „Dostęp do lokalizacji” z informacją o zbieraniu danych w tle → „Rozumiem, dalej”.
2. Zgoda systemowa → okno „Lokalizacja w tle” → ustawienie „Zezwalaj zawsze”.
3. Wygaszenie ekranu / przejście do innej aplikacji, krótki spacer lub jazda.
4. Powrót: powiadomienie śledzenia, trasa i dystans narysowane na mapie.

### Usługi działające na pierwszym planie (typ: lokalizacja)
```
Usługa „Śledzenie trasy” działa na pierwszym planie z widocznym powiadomieniem przez cały czas zapisu dnia (od START do STOP), bo musi nieprzerwanie odbierać pozycję GPS przy wygaszonym ekranie. Użytkownik w każdej chwili zatrzyma ją przyciskiem STOP w aplikacji lub w powiadomieniu.
```
Link do filmu: ten sam co wyżej.

### Wyświetlanie nad innymi aplikacjami (SYSTEM_ALERT_WINDOW)
Funkcja opcjonalna („Mini-pasek”), włączana przez użytkownika w aplikacji; nie wymaga osobnej deklaracji, ale opisz ją w razie pytania:
```
Opcjonalny mini-pasek z prędkością, pauzą i oznaczaniem punktu, wyświetlany nad aplikacją nawigacyjną podczas jazdy. Włącza go użytkownik przełącznikiem w aplikacji.
```

### Pozostałe deklaracje
Aplikacja informacyjna (news): **Nie** · COVID-19: **Nie** · Usługi finansowe: **Nie** · Zdrowie: **Nie** · Aplikacja rządowa: **Nie**.

## 4. Testy zamknięte (wymagane dla nowych kont prywatnych)

Konta osobiste utworzone po 13 listopada 2023 r. muszą przed publikacją produkcyjną przeprowadzić
**test zamknięty z co najmniej 12 testerami, którzy są zapisani nieprzerwanie przez 14 dni**.

1. Testowanie → **Testy zamknięte** → Utwórz ścieżkę → dodaj listę testerów (adresy Gmail, min. 12).
2. **Utwórz wersję** → prześlij `dziennik-tras-20.aab` → nazwa wersji `20.0` → informacje o wersji:
   ```
   Pierwsza wersja: zapis trasy dnia, postoje, kilometrówka, historia, wspólna mapa grupy, tryb ciemny.
   ```
3. Przy pierwszym przesłaniu włącz **Podpisywanie aplikacji przez Google Play** (domyślne).
4. Wyślij testerom link „Dołącz do testu” – każdy musi go zaakceptować i zainstalować aplikację ze sklepu.
5. Po 14 dniach: Panel → **Złóż wniosek o dostęp do wersji produkcyjnej** (krótka ankieta o testach).

> Osoby, które mają zainstalowany APK wysłany w czacie, muszą go **odinstalować** przed instalacją ze sklepu
> (inny podpis). Historia tras z tamtej instalacji nie przeniesie się – wcześniej wyeksportuj dni do GPX/CSV.

## 5. Wersja produkcyjna
Produkcja → Utwórz wersję → wybierz tę samą paczkę z biblioteki → Kraje: **Polska** (lub wszystkie) →
Prześlij do sprawdzenia. Przegląd trwa zwykle od kilku godzin do kilku dni (dłużej przy lokalizacji w tle).

## 6. Kolejne wersje
- Każda paczka musi mieć wyższy `versionCode` (w `app/build.gradle.kts`).
- Budowa: `gradle bundleRelease` z `keystore.properties` i plikiem `.jks` w katalogu głównym repozytorium
  oraz `MAPTILER_KEY` w `.env`.
- Zrzuty ekranu: `gradle recordRoborazziDebug --tests 'com.example.StoreScreenshotsTest'` → `app/build/store/`.
