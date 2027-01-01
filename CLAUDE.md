# MotorWerk: Arbeitsregeln für Claude

## Updates: nur noch über Google Play (seit 29.12.2026)

MotorWerk (`de.hitzler.motorwerk`) ist zu Google Play umgezogen. Neue Versionen gehen in den **internen Test** und nicht mehr über GitHub.
Stand beim Umzug: 1.9 (101009).

**Nicht mehr machen**
- Keine neue Version über `latest.json`, APK-Ordner oder GitHub-Releases verteilen. Die Fassung `direkt` mit `latest.json` und `apk/` ist bei 1.9 (1009) eingefroren. Kein eigener Play-Workflow in diesem Repo und kein Geheimnis `PLAY_SERVICE_ACCOUNT_JSON`: Der Zugang zu Google Play besteht nur im Repo Play-Upload.
- Keinen eigenen Updater und keine Berechtigung `REQUEST_INSTALL_PACKAGES` in die Play-Fassung einbauen.
- Nie in einen anderen Track als „Interner Test“ veröffentlichen. Die App soll nie öffentlich werden.

**Neue Version herausbringen**
1. Version und Versionscode erhöhen (höher als der letzte im internen Test) und Neuigkeiten in der App ergänzen.
2. AAB bauen: `gradle bundlePlayRelease` (Fassung `play`) ohne `MOTORWERK_KEYSTORE`, oder nach dem Push auf `main` die Datei `motorwerk.aab` aus dem Zweig `builds-play` nehmen. Version: `version.txt`; der Play-Versionscode liegt automatisch 100000 über dem der Direkt-Fassung. Das AAB ist absichtlich **unsigniert**, ein Schlüssel oder das Laufwerk Z: wird nicht gebraucht.
3. Nicht mehr nachfragen: Chris hat am 30.12.2026 festgelegt, dass jede fertige Änderung ohne Rückfrage in den internen Test hochgeladen wird. Voraussetzung: Tests laufen durch. Danach Chris sagen, was hochgeladen wurde.
4. Im privaten Repo `catcar727/Play-Upload`: AAB nach `aab/` legen (altes AAB dieser App löschen), `freigaben/motorwerk.json` anpassen (`versionCode`, `name`, `notes`, `datei`, `sha256` und `"signieren": "motorwerk"`) und auf `main` bringen. Der Workflow `hochladen.yml` signiert das AAB und lädt es dann in den internen Test hoch.
5. Ergebnis des Workflows prüfen, erst dann als veröffentlicht melden.

Kein Schreibzugriff auf Play-Upload? Dann Chris das AAB mit Versionshinweisen geben und bitten, es im Claude-Projekt „Umzug Apps in PlayStore“ abzugeben. Dort wird es hochgeladen. Nicht auf GitHub-Updates ausweichen.

Schlüssel und Passwörter nie in ein Repo legen und nie in Texte schreiben. Signiert wird nur in Play-Upload, dort liegen sie als Secrets.
