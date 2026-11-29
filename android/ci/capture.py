"""Exercise the installed debug APK through Android accessibility and capture the dashboard."""

from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def adb(*args):
    return subprocess.check_output(["adb", *args])


def find(label):
    for _ in range(15):
        adb("shell", "uiautomator", "dump", "/sdcard/pulse-ui.xml")
        root = ET.fromstring(adb("shell", "cat", "/sdcard/pulse-ui.xml"))
        for element in root.iter("node"):
            if any(label in (element.get(key) or "").splitlines() for key in ("text", "content-desc")):
                return list(map(int, re.findall(r"\d+", element.attrib["bounds"])))
        time.sleep(.4)
    print([(e.get("text"), e.get("content-desc")) for e in root.iter("node")], flush=True)
    raise RuntimeError(f"Missing accessible element: {label}")


def tap(label):
    l, t, r, b = find(label)
    adb("shell", "input", "tap", str((l+r)//2), str((t+b)//2))


def launch():
    adb("shell", "am", "start", "-W", "-n", "dev.pulse.app/.MainActivity")


out = Path("screenshots")
out.mkdir(exist_ok=True)
adb("shell", "wm", "size", "1080x2340")
adb("shell", "wm", "density", "400")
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
tap("worker-03")
find("No measurements")
adb("shell", "input", "keyevent", "4")
tap("Incidents")
find("Incident history will appear when the service is connected.")
tap("AI")
find("AI analysis will become available when diagnostics are connected.")
