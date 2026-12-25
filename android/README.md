# AutoTPMS – aplikacja na Androida i Android Auto

Natywna aplikacja (Kotlin, Jetpack Compose, Car App Library), która czyta czujniki ciśnienia Bluetooth LE
i pokazuje je na telefonie oraz na ekranie auta. Wymaga Androida 12 lub nowszego.

## Budowanie

```
./gradlew assembleDebug            # app/build/outputs/apk/debug
./gradlew testDebugUnitTest        # testy
./gradlew recordRoborazziDebug     # testy + zrzuty ekranów w app/build/outputs/roborazzi i .../car
```

### APK z GitHub Actions

Workflow **Build AutoTPMS APK** uruchamia się po zmianie na `main`, dla pull requestów, tagów `v*` i ręcznie.
Gotowy `AutoTPMS-vX.Y.Z-bN-debug.apk` jest w sekcji **Artifacts** danego uruchomienia, a dla tagu `v*` w **Releases**.
Wersję bazową zmienia się w `version.txt`; `versionCode` to 100 + numer uruchomienia. Każdy build ma ten sam klucz debug,
więc nowa wersja instaluje się na starą.

## Android Auto

- Aplikacja działa w kategorii **IOT**. Wygląd ekranu w aucie rysuje Android Auto z gotowych szablonów;
  własna jest grafika auta, wskaźniki i wykres (`draw/Art.kt`).
- Android Auto odświeża szablon bez limitu tylko wtedy, gdy tytuł i nagłówki wierszy się nie zmieniają.
  Wartości na żywo trzymaj w tekście wiersza albo w obrazku.
- **Emulator auta (DHU):** działa z APK zainstalowanym z komputera.
  W Android Auto włącz tryb programisty, potem `adb forward tcp:5277 tcp:5277` i `desktop-head-unit`.
- **Prawdziwe auto:** Android Auto ukrywa takie aplikacje, jeśli nie pochodzą ze Sklepu Play. Do własnych testów, tak jak
  w Auto Weather: odinstaluj poprzednią kopię i użyj `adb install -i com.android.vending AutoTPMS.apk`.
  Oficjalna droga to testy wewnętrzne w Play Console: utwórz `keystore.properties` (`storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`) i uruchom `./gradlew bundleRelease`.

## Obsługiwane czujniki

Tylko czujniki rozgłaszające dane (bez parowania w ustawieniach Bluetooth):

| Typ | Rozpoznanie | Uwagi |
|---|---|---|
| TPMS-16 (VSTM, ZEEPIN, TP630 i podobne) | firma `0x0100`, 16 bajtów | zna fabryczną pozycję koła i alarm nagłego spadku |
| LyTPMS | firma `0x00AC`, 15 bajtów | rozdzielczość 0,03 bar; stan baterii nieznany |
| BR | nazwa `BR`, usługa `0x27A5` | ciśnienie bezwzględne, przeliczane przy 101,3 kPa |

Formaty pochodzą z publicznej inżynierii wstecznej: ricallinson/tpms, andi38/TPMS, julianjc84/TPMS, theengs/decoder.
Nowy typ dodaje się w `core/Decoder.kt`; jeśli ma inny identyfikator, także w filtrach w `ble/TpmsScanner.kt`.

Czujniki nadają głównie przy zmianie ciśnienia, więc cisza na postoju jest normalna. Odczyt starszy niż 30 minut
jest oznaczony wiekiem, a wykryta usterka nie znika tylko dlatego, że czujnik zamilkł.

Aplikacja jest pomocą, nie zastępuje fabrycznego TPMS ani kontroli ciśnienia manometrem.
