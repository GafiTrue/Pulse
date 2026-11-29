"""Exercise the installed debug APK through Android accessibility and capture the dashboard."""

from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *args])


def find(label, last=False):
    for _ in range(15):
        adb("shell", "uiautomator", "dump", "/sdcard/pulse-ui.xml")
        root = ET.fromstring(adb("shell", "cat", "/sdcard/pulse-ui.xml"))
        nodes = list(root.iter("node"))
        for element in (reversed(nodes) if last else nodes):
            if any(label in (element.get(key) or "").splitlines() for key in ("text", "content-desc")):
                return list(map(int, re.findall(r"\d+", element.attrib["bounds"])))
        time.sleep(.4)
    print([(e.get("text"), e.get("content-desc")) for e in root.iter("node")], flush=True)
    raise RuntimeError(f"Missing accessible element: {label}")


def tap(label, last=False):
    l, t, r, b = find(label, last)
    adb("shell", "input", "tap", str((l+r)//2), str((t+b)//2))


def launch():
    adb("shell", "am", "start", "-W", "-n", "dev.pulse.app/.MainActivity")


out = Path("screenshots")
out.mkdir(exist_ok=True)
adb("shell", "wm", "size", "640x1280")
adb("shell", "wm", "density", "240")
launch()
for theme in ("Light", "Dark"):
    tap(theme + " theme")
    find("Infrastructure overview")
    time.sleep(.5)
    (out / (theme.lower()+".png")).write_bytes(adb("exec-out", "screencap", "-p"))
adb("shell", "am", "force-stop", "dev.pulse.app")
launch()
find("Infrastructure overview")
tap("Servers")
tap("Search by target ID")
adb("shell", "input", "text", "worker-03")
adb("shell", "input", "keyevent", "4")
tap("worker-03", last=True)
find("No measurements")
adb("shell", "input", "keyevent", "4")
tap("Incidents")
find("Incident history will appear when the service is connected.")
tap("AI")
find("AI analysis will become available when diagnostics are connected.")

adb("shell", "cmd", "locale", "set-app-locales", "dev.pulse.app", "--locales", "ru-RU")
adb("shell", "am", "force-stop", "dev.pulse.app")
launch()
find("Обзор инфраструктуры")
for theme, label in (("light", "Светлая тема"), ("dark", "Тёмная тема")):
    tap(label)
    find("Демоснимок · 12:00 UTC")
    time.sleep(.5)
    (out / ("ru-" + theme + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))
tap("Серверы")
tap("Добавить демоцель")
tap("target_id")
adb("shell", "input", "text", "demo-cache")
adb("shell", "input", "keyevent", "4")
tap("Добавить")
tap("demo-cache", last=True)
find("Нет измерений")
