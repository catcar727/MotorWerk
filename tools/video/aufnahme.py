#!/usr/bin/env python3
"""Nimmt im Emulator das Video für Googles Erklärung zum Standort im Hintergrund auf.

Teil 1: Hinweis in der App, Android-Abfrage „Immer zulassen“, App wird geschlossen, Autostart, Hinweis in der Statusleiste.
Teil 2 (nach rund einer Minute Fahrt): App öffnen, Route der Fahrt auf der Karte.
Das Auto ist simuliert, der Standort kommt aus dem GPS des Emulators. Den Autostart löst hier adb aus, sonst tut es BtReceiver.
"""
import json
import math
import re
import subprocess
import sys
import threading
import time
import urllib.request

import websocket

APP, OUT = "de.hitzler.motorwerk", "out"
clips = []


def adb(*a, ok=False):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, timeout=60)
    if r.returncode and not ok:
        raise RuntimeError(f"adb {a}: {r.stderr}{r.stdout}")
    return r.stdout.strip()


def sh(cmd, ok=False):
    return adb("shell", cmd, ok=ok)


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)


def js(code):
    pid = sh(f"pidof {APP}").split()[0]
    adb("forward", "tcp:9333", f"localabstract:webview_devtools_remote_{pid}")
    pages = json.load(urllib.request.urlopen("http://127.0.0.1:9333/json", timeout=20))
    ws = websocket.create_connection([p for p in pages if p["type"] == "page"][0]["webSocketDebuggerUrl"], suppress_origin=True, timeout=30)
    ws.send(json.dumps({"id": 1, "method": "Runtime.evaluate", "params": {"expression": code, "returnByValue": True}}))
    while True:
        m = json.loads(ws.recv())
        if m.get("id") == 1:
            ws.close()
            if "exceptionDetails" in m["result"]:
                raise RuntimeError(m["result"]["exceptionDetails"])
            return m["result"]["result"].get("value")


def until(what, f, secs=30):
    end = time.time() + secs
    while time.time() < end:
        try:
            v = f()
            if v:
                return v
        except Exception as e:
            print("warte:", what, repr(e)[:200])
        time.sleep(0.4)
    raise RuntimeError("Zeit abgelaufen: " + what)


def tap(selector):
    x, y = until(selector, lambda: js(
        f"(()=>{{const e=document.querySelector({json.dumps(selector)});if(!e)return null;const r=e.getBoundingClientRect();"
        "return r.width?[(r.x+r.width/2)*devicePixelRatio,(r.y+r.height/2)*devicePixelRatio]:null})()"))
    sh(f"input tap {int(x)} {int(y)}")


def tap_until(selector, done):
    """Tippt noch einmal, falls die Oberfläche den Tipp beim Neuzeichnen verschluckt."""
    for _ in range(5):
        tap(selector)
        end = time.time() + 4
        while time.time() < end:
            if js(f"!!({done})"):
                return
            time.sleep(0.3)
    raise RuntimeError("Tipp ohne Wirkung: " + selector)


def tap_ui(what, pattern):
    def find():
        sh("uiautomator dump /sdcard/ui.xml", ok=True)
        x = sh("cat /sdcard/ui.xml", ok=True)
        for node in re.findall(r"<node [^>]*>", x):
            if re.search(pattern, node):
                return re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    a, b, c, d = map(int, until(what, find).groups())
    return (a + c) // 2, (b + d) // 2


def app():
    sh(f"am start -n {APP}/.MainActivity")


def granted():
    return "android.permission.ACCESS_BACKGROUND_LOCATION: granted=true" in sh(f"dumpsys package {APP}")


def drive():
    """Fährt mit rund 50 km/h einen Bogen durch München (nur im Emulator)."""
    lat, lon, head = 48.1500, 11.5800, 0.4
    while True:
        subprocess.run(["adb", "emu", "geo", "fix", f"{lon:.6f}", f"{lat:.6f}"], capture_output=True, timeout=20)
        lat += 14 * math.cos(head) / 111320
        lon += 14 * math.sin(head) / (111320 * math.cos(math.radians(lat)))
        head += 0.03
        time.sleep(1)


class Clip:
    def __init__(self, name):
        self.name, self.cues = name, []

    def __enter__(self):
        self.p = subprocess.Popen(["adb", "shell", f"screenrecord --time-limit 90 --bit-rate 6000000 --size 720x1600 /sdcard/{self.name}.mp4"])
        time.sleep(1.5)
        self.t0 = time.time() - 1.0
        return self

    def cue(self, text):
        self.cues.append((max(0, time.time() - self.t0), text))
        print(f"{self.name} {self.cues[-1][0]:5.1f}s {text}")

    def __exit__(self, *e):
        self.dur = time.time() - self.t0
        sh("pkill -INT screenrecord", ok=True)
        self.p.wait(timeout=30)
        time.sleep(2)
        adb("pull", f"/sdcard/{self.name}.mp4", f"{OUT}/{self.name}-roh.mp4")
        clips.append(self)

    def render(self):
        t = lambda s: f"0:{int(s // 60):02d}:{s % 60:05.2f}"
        ends = [c[0] for c in self.cues[1:]] + [self.dur]
        lines = [f"Dialogue: 0,{t(a)},{t(b)},S,,0,0,0,,{x}" for (a, x), b in zip(self.cues, ends)]
        with open(f"{OUT}/{self.name}.ass", "w") as f:
            f.write("[Script Info]\nPlayResX: 720\nPlayResY: 1760\n\n[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, "
                    "Alignment, MarginL, MarginR, MarginV, BorderStyle, Outline, Shadow\nStyle: S,DejaVu Sans,23,&H00FFFFFF,8,10,10,1625,1,0,0\n\n"
                    "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n" + "\n".join(lines) + "\n")
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", f"{OUT}/{self.name}-roh.mp4", "-vf",
                        f"fps=24,scale=720:1600,pad=720:1760:0:0:black,ass={OUT}/{self.name}.ass", "-t", f"{self.dur:.2f}", "-c:v", "libx264",
                        "-crf", "26", "-pix_fmt", "yuv420p", f"{OUT}/{self.name}.mp4"], check=True)


def prepare():
    adb("root", ok=True)
    time.sleep(3)
    adb("wait-for-device")
    for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN", "POST_NOTIFICATIONS"):
        sh(f"pm grant {APP} android.permission.{p}")
    app()
    until("Oberfläche", lambda: js("typeof N === 'object' && !document.querySelector('#splash') && !document.querySelector('#news').hidden"), 90)
    # Einführung gilt als gesehen, simuliertes Auto statt Adapter, beim Öffnen nicht von selbst verbinden
    js("LS.set('newsSeen', VER); ui.autoConnect = false; saveUi(); N.setDemo(true); 1")
    time.sleep(5)
    sh(f"am force-stop {APP}")
    sh("input keyevent HOME")
    if granted():
        raise RuntimeError("Hintergrund-Standort ist schon erlaubt")
    time.sleep(2)


def film():
    threading.Thread(target=drive, daemon=True).start()
    app()
    until("Hinweis", lambda: js("document.querySelector('[data-bg]') && !document.querySelector('#sheet').hidden"), 60)
    with Clip("teil1") as c:
        c.cue("MotorWerk records the route of your car trips.\\NIn-app disclosure before the background location request:")
        time.sleep(7)
        shot("1-hinweis")
        tap('[data-bg="ja"]')
        x, y = tap_ui("Immer zulassen", r'allow_always_radio_button|text="Allow all the time"')
        c.cue("Android runtime prompt: the user selects\\N'Allow all the time'.")
        shot("2-android")
        time.sleep(1.5)
        sh(f"input tap {x} {y}")
        until("Erlaubnis", granted, 10)
        time.sleep(1.5)
        sh("input keyevent BACK")
        time.sleep(1)
        sh("input keyevent HOME")
        time.sleep(1)
        # „am kill“ verschont kürzlich benutzte Apps, deshalb den Prozess direkt beenden (wie Android bei Speichermangel)
        sh(f"kill -9 $(pidof {APP})", ok=True)
        until("App beendet", lambda: not sh(f"pidof {APP}", ok=True), 10)
        c.cue("The app is closed. The phone connects to the car's Bluetooth\\N(simulated here): trip recording starts in the background.")
        time.sleep(2.5)
        sh(f"am start-foreground-service -n {APP}/.ObdService")
        time.sleep(4)
        sh("cmd statusbar expand-notifications")
        time.sleep(6)
        shot("3-statusleiste")
        sh("cmd statusbar collapse")
        time.sleep(1)
    if "MainActivity" in sh("dumpsys activity activities | grep -i topResumed", ok=True):
        raise RuntimeError("Die App ist im Vordergrund")
    time.sleep(48)
    with Clip("teil2") as c:
        c.cue("About one minute later: the user opens the app.\\NThe route was recorded while the app was not in use.")
        app()
        until("App offen", lambda: js("st.s === 2 && !!st.trip"))
        time.sleep(1)
        until("Startbild weg", lambda: js("!document.querySelector('#splash')"))
        time.sleep(1)
        tap_until('#nav [data-v="trips"]', "view === 'trips'")
        time.sleep(1.5)
        tap_until("#tripStop", "!st.trip")
        tap_until("#tripList .trip[data-id]", "typeof tv === 'object' && !!tv && !!tv.lat")
        time.sleep(7)
        shot("4-route")
        info = js("JSON.stringify([tv.gps, tv.dur, tv.lat.filter(x => x != null).length, tv.lat.find(x => x != null), tv.lon.find(x => x != null)])")
    print("Fahrt:", info)
    # Nur als Test, nicht im Video: laden alle Kartenstile?
    for stil in ("osm", "topo", "sat"):
        js(f"document.querySelector('[data-map={stil}]').click(); 1")
        time.sleep(5)
        shot("karte-" + stil)
    gps, _, n, lat, lon = json.loads(info)
    if not gps or n < 30 or abs(lat - 48.15) > 0.05 or abs(lon - 11.58) > 0.05:
        raise RuntimeError("Die Route stammt nicht aus dem GPS des Emulators")


try:
    prepare()
    film()
    for c in clips:
        c.render()
    open(f"{OUT}/liste.txt", "w").write("".join(f"file '{c.name}.mp4'\n" for c in clips))
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "concat", "-i", f"{OUT}/liste.txt", "-c", "copy", "-movflags", "+faststart",
                    f"{OUT}/motorwerk-standort.mp4"], check=True)
    print("Länge:", round(sum(c.dur for c in clips), 1))
except Exception as e:
    print("FEHLER", repr(e))
    shot("fehler")
    open(f"{OUT}/logcat.txt", "w").write(adb("logcat", "-d", "-t", "600", ok=True))
    sys.exit(1)
