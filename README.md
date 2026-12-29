# MotorWerk

OBD-II-Livedaten am Handy und in Android Auto.

- Adapter: Bluetooth Classic (OBDLink MX+, ELM327-kompatibel) und Bluetooth LE (ELM327-kompatibel)
- Live-Anzeigen, Fehlercodes, Fahrtenaufzeichnung, Signalkarte, Demo-Modus
- Android Auto: frei gezeichnete Anzeigen (Car App Library, Kategorie Navigation); Android Auto zeigt die App nur, wenn sie als aus Google Play installiert geführt wird – „Unbekannte Quellen“ reicht für Car-App-Library-Apps nicht

## Aufbau
- `app/src/main/assets` – Oberfläche (HTML/CSS/JS in einer WebView)
- `app/src/main/java/de/hitzler/motorwerk/obd` – ELM327-Protokoll, Signale, Fehlercodes, Demo-Fahrzeug (ohne Android lauffähig, Tests unter `app/src/test`)
- `app/src/main/java/de/hitzler/motorwerk/car` – Android Auto
- `uitest`, `rendertest` – Bildschirmfotos der Oberfläche bzw. der Auto-Anzeige ohne Gerät

## Zwei Fassungen
Gleiche App-ID, gleicher Signaturschlüssel, gleiche Versionsnummer (`version.txt`):
- `play` – AAB für Google Play (nur interner Test, nie öffentlich): kein eigener Updater. Der Standort im Hintergrund ist bei Google erklärungspflichtig; Hinweis in der App (`openBg`) und Video (`tools/video`) gehören dazu. Versionscode 100000 höher, damit Google Play die Direkt-Fassung ablösen kann.
- `direkt` – APK mit eigenem Updater über `latest.json` + `apk/`. 1.9 ist die letzte Version auf diesem Weg und bittet um die Google-Adresse für die Testerliste (`Umzug.java`).

Unterschiede stehen nur in `app/src/direkt` und `app/src/play`. Die Oberfläche erkennt die Direkt-Fassung an der Brücke `U`.

## Verteilen über Google Play
`play/motorwerk-<Version>.aab` auf `main` löst `.github/workflows/play.yml` aus: Das Bundle geht in den internen Test. Dafür braucht das Repository einmalig das Geheimnis `PLAY_SERVICE_ACCOUNT_JSON`. Der Text für „Neu in dieser Version“ steht in `play/whatsnew`.

## Bauen
Gradle 8.14, AGP 8.13, SDK-Plattform `android-37.0`; Schlüssel über `MOTORWERK_KEYSTORE` (nie ins Repo).
- `gradle bundlePlayRelease` → `app/build/outputs/bundle/playRelease/`
- `gradle assembleDirektRelease` → `app/build/outputs/apk/direkt/release/`
- `uitest/play.js`, `uitest/direkt.js` – prüfen die Oberfläche beider Fassungen im Browser
