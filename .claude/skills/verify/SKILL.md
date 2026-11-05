---
name: verify
description: Uruchomienie prawdziwej aplikacji Dziennik Tras (MainActivity + usługa śledzenia) bez telefonu i emulatora, przeklikanie głównych ścieżek i zrzuty ekranu.
---

# Weryfikacja aplikacji w działaniu

W kontenerze nie ma `/dev/kvm`, więc emulator Androida nie wystartuje. Zamiast niego
uruchamiamy **prawdziwe `MainActivity`** w Robolectricu (Room, ViewModel, prawdziwa sieć:
kafelki OSM, Nominatim) i klikamy jak użytkownik.

## Przygotowanie
- Android SDK (`/root/android-sdk`), Gradle 9.3.1, `local.properties`, `debug.keystore` – patrz `CLAUDE.md`.
- Jeśli Maven Central zwraca 429: init-skrypt `~/.gradle/init.d/mirror.gradle` z lustrem
  `https://maven-central.storage-download.googleapis.com/maven2/` (dodany w `beforeSettings`)
  oraz `systemProperty 'robolectric.dependency.repo.url'` dla zadań `Test`.

## Uruchomienie
```bash
mkdir -p app/src/test/java/com/example/verifydrive
cp .claude/skills/verify/AppDriveVerify.kt.template app/src/test/java/com/example/verifydrive/AppDriveVerify.kt
ANDROID_HOME=/root/android-sdk gradle --no-daemon --max-workers=2 recordRoborazziDebug \
  --tests 'com.example.verifydrive.AppDriveVerify' -i | grep VERIFY:
# zrzuty: app/build/verify/*.png ; potem usuń skopiowany plik z app/src/test
```

Scenariusz grupy (drugi telefon „Ania” rozmawia z serwerem przez RPC), ciemna mapa i wznowienie
usługi po jej zabiciu: `GroupDriveVerify.kt.template` – kopiuje się i uruchamia tak samo
(`--tests 'com.example.verifydrive.GroupDriveVerify'`).

`PlayDriveVerify.kt.template` – okno informacji o lokalizacji przed prośbą o uprawnienie oraz usuwanie
danych z serwera (zakładka Grupa).

## Co robi skrypt
- START (okno licznika pokazuje się tylko, gdy ostatni dzień nie ma licznika), kroki symulatora,
  pauza/wznów, STOP, historia, szczegóły dnia, „Nawiguj trasą” → panel nawigacji.
- Intencje do `LocationTrackingService` przekazuje ręcznie (`pumpServices()`), bo Robolectric
  sam nie uruchamia usług. Prawdziwego GPS (FusedLocation) tu nie ma.
- Loguje intencje wychodzące z aplikacji (nawigacja zewnętrzna, podpis © OSM).

## Pułapki
- Przy pierwszym uruchomieniu aplikacja sama dodaje przykładowy dzień (`TrackerViewModel`).
- `LiveTrackingState` jest statyczny w usłudze – przechodzi między przypadkami w jednym JVM.
- Kwalifikator trybu nocnego: `w411dp-h1400dp-night-xhdpi` (kolejność ma znaczenie).
- Kafelki potrzebują kilku sekund (`idleFor`) zanim pojawią się na zrzucie.
- `delay()` w `LaunchedEffect` (np. odświeżanie grupy co 10 s) chodzi na wirtualnym zegarze Compose:
  przesuń go `rule.mainClock.advanceTimeBy(11_000)`, samo czekanie nie wystarczy.
- Uruchamiaj przypadki pojedynczo – stan usługi jest statyczny i przenosi się między nimi.
