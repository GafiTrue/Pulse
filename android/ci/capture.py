"""Live acceptance on the installed APK and the runner's isolated Compose project."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

COMPOSE = ["docker", "compose", "-f", "infrastructure/compose.yaml"]
APP = "dev.pulse.app"


def adb(*args):
    return subprocess.check_output(["adb", *args])


def ui():
    adb("shell", "uiautomator", "dump", "/sdcard/pulse.xml")
    return ET.fromstring(adb("shell", "cat", "/sdcard/pulse.xml"))


def label(tree, text):
    return next((n for n in tree.iter("node") if n.get("text") == text), None)


def wait(check, timeout=100):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        tree = ui()
        if check(tree):
            return tree
        time.sleep(1)
    raise RuntimeError([n.get("text") for n in tree.iter("node")])


def tap(text):
    tree = wait(lambda t: label(t,text) is not None)
    bounds = label(tree,text).attrib["bounds"]
    l,t,r,b = map(int,re.findall(r"\d+",bounds))
    adb("shell","input","tap",str((l+r)//2),str((t+b)//2))


def updated(tree):
    return next((n.get("text") for n in tree.iter("node") if n.get("text","").startswith("Last updated")), None)


def launch():
    adb("shell","am","start","-W","-n",APP+"/.MainActivity")


out = Path("screenshots")
out.mkdir(exist_ok=True)
adb("shell","wm","size","640x1280")
adb("shell","wm","density","240")
launch()
wait(lambda t: label(t,"Online") is not None and label(t,"Metrics for demo-node") is not None)
# The range ends on a 30-second UTC grid. Wait for the exporter rate calculation.
for _ in range(10):
    tree = ui()
    values = [n.get("text","") for n in tree.iter("node")]
    if any(re.fullmatch(r"\d+%",v) and v not in ("100%","50%","0%") for v in values):
        break
    time.sleep(6)
    tap("Refresh")
else:
    raise RuntimeError("No live utilization measurement")
(out/"online.png").write_bytes(adb("exec-out","screencap","-p"))
subprocess.run(COMPOSE+["stop","node-exporter"],check=True)
time.sleep(22)
tap("Refresh")
wait(lambda t: label(t,"Online") is not None)
tap("Servers")
wait(lambda t: label(t,"demo-node") is not None and label(t,"Unavailable") is not None)
tap("Dashboard")
before = updated(wait(lambda t: updated(t) is not None))
subprocess.run(COMPOSE+["stop","backend"],check=True)
tap("Refresh")
offline = "Offline · backend unavailable · Stale data"
def cached(t):
    return label(t,offline) is not None and updated(t)==before and label(t,"Metrics for demo-node") is not None
wait(cached)
adb("shell","am","force-stop",APP)
launch()
wait(cached)
(out/"offline.png").write_bytes(adb("exec-out","screencap","-p"))
subprocess.run(COMPOSE+["up","-d","--wait","node-exporter","backend"],check=True)
time.sleep(15)
adb("shell","input","swipe","320","285","320","940","700")
wait(lambda t: label(t,"Online") is not None and updated(t)!=before)
tap("Servers")
wait(lambda t: label(t,"demo-node") is not None and label(t,"Available") is not None)
print("Live metrics, exporter DOWN, preserved offline timestamp across process restart, recovery UP: PASS")
tap("demo-node")
wait(lambda t: label(t,"CPU utilization") is not None)
adb("shell","input","keyevent","4")
tap("Incidents")
wait(lambda t: label(t,"Incident history will appear when the service is connected.") is not None)
tap("AI")
wait(lambda t: label(t,"AI analysis will become available when diagnostics are connected.") is not None)
adb("shell","cmd","locale","set-app-locales",APP,"--locales","ru-RU")
adb("shell","am","force-stop",APP)
launch()
wait(lambda t: label(t,"Обзор инфраструктуры") is not None and label(t,"Метрики demo-node") is not None)
print("Pull-to-refresh recovery, details, Incidents, AI and Russian dashboard: PASS")
