#!/bin/bash
# Prüft im Emulator das Update der verteilten Direkt-Fassung: 1.7 installieren, Fahrt anlegen, 1.9 darüber, Hinweis und Fahrt da?
A=de.hitzler.motorwerk; mkdir -p out
bild() { adb exec-out screencap -p > out/$1.png; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; echo "-- $1"; adb shell cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | sort -u | head -60; }
adb install apk/motorwerk-1.7-release.apk
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION BLUETOOTH_CONNECT BLUETOOTH_SCAN POST_NOTIFICATIONS; do adb shell pm grant $A android.permission.$p; done
adb shell am start -W -n $A/.MainActivity; sleep 25; bild 1-alt
adb root; sleep 3; adb wait-for-device
adb shell "ls -lR /data/data/$A/files" | tee out/vorher.txt
# Eine Fahrt im Format der App ablegen: Datei aus der Demo entsteht nur mit laufendem Dienst, deshalb Marker-Datei
adb shell "mkdir -p /data/data/$A/files/trips && echo bleibt > /data/data/$A/files/trips/marker.txt"
echo "== Update"; adb install -r apk/motorwerk-1.9-release.apk
adb shell dumpsys package $A | grep -E "versionName|versionCode"
adb logcat -c; adb shell am start -W -n $A/.MainActivity; sleep 25; bild 2-neu
adb shell cat /data/data/$A/files/trips/marker.txt
adb shell "input keyevent BACK"; sleep 3; bild 3-zurueck
adb shell dumpsys alarm | grep -A3 "$A" | head -12
adb shell dumpsys package $A | grep -iE "umzug" | head
adb logcat -d | grep -E "FATAL|AndroidRuntime" | head -20
echo FERTIG
