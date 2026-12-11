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

## Updates
`latest.json` + `apk/` (Repo-Kanal). Build: Gradle 8.14, AGP 8.13, compileSdk/targetSdk 37.
