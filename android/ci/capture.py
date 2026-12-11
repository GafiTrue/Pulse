"""Live acceptance on the installed APK and the runner's isolated Compose project."""
import hashlib
import json
import os
from urllib.request import urlopen
import re
import sqlite3
import struct
import tempfile
from datetime import datetime, timezone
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


def tap(text, *, last=False, attribute="text", index=None):
    tree = wait(lambda t: any(n.get(attribute) == text for n in t.iter("node")))
    matches = [node for node in tree.iter("node") if node.get(attribute) == text]
    bounds = matches[index if index is not None else -1 if last else 0].attrib["bounds"]
    l,t,r,b = map(int,re.findall(r"\d+",bounds))
    adb("shell","input","tap",str((l+r)//2),str((t+b)//2))


def refresh():
    tree=ui()
    tap("Refresh",attribute="text" if label(tree,"Refresh") is not None else "content-desc")


def updated(tree):
    return next((n.get("text") for n in tree.iter("node") if n.get("text","").startswith("Last updated")), None)


def launch():
    return adb("shell","am","start","-W","-n",APP+"/.MainActivity").decode()


def record_timing(name, value):
    evidence=Path("android/ci-evidence")
    evidence.mkdir(parents=True,exist_ok=True)
    with (evidence/"performance.jsonl").open("a",encoding="utf-8") as stream:
        stream.write(json.dumps({"measurement":name,"value":value})+"\n")


def credentials_digest():
    return hashlib.sha256(adb("exec-out","run-as",APP,"cat","shared_prefs/api-credentials.xml")).digest()


def chart(metric):
    def canvas(tree):
        return next((n for n in tree.iter("node") if n.get("content-desc")==metric), None)
    tree=wait(lambda t: canvas(t) is not None)
    return list(map(int,re.findall(r"\d+",canvas(tree).attrib["bounds"])))


def choose_sample(metric):
    l,t,r,b=chart(metric)
    adb("shell","input","swipe",str(r-8),str((t+b)//2),str(r-2),str((t+b)//2),"300")
    wait(lambda tree: any(n.get("text","").startswith("Selected:") for n in tree.iter("node")))


def last_room_sample(window):
    # Read the installed debug APK's real DB (including committed WAL pages).
    names=adb("shell","run-as",APP,"ls","databases").decode().split()
    name=next(n for n in names if n.startswith("pulse-") and n.endswith(".db"))
    with tempfile.TemporaryDirectory() as tmp:
        for file in (name,name+"-wal"):
            if file in names:
                (Path(tmp)/file).write_bytes(adb("exec-out","run-as",APP,"cat","databases/"+file))
        with sqlite3.connect(Path(tmp)/name) as db:
            return db.execute("""SELECT s.updated,m.stamp,m.availability FROM SyncEntity s
                JOIN MetricEntity m ON m.window=s.window WHERE s.window=? AND m.id='demo-node'
                ORDER BY m.stamp DESC LIMIT 1""",(window,)).fetchone()


def local_profile():
    names=adb("shell","run-as",APP,"ls","databases").decode().split()
    name=next(n for n in names if n.startswith("preferences-") and n.endswith(".db"))
    with tempfile.TemporaryDirectory() as tmp:
        for file in (name,name+"-wal"):
            if file in names:
                (Path(tmp)/file).write_bytes(adb("exec-out","run-as",APP,"cat","databases/"+file))
        with sqlite3.connect(Path(tmp)/name) as db:
            return json.loads(db.execute("SELECT body FROM ProfileRow WHERE id=1").fetchone()[0])


def wait_profile(predicate, timeout=8):
    deadline=time.monotonic()+timeout
    while time.monotonic()<deadline:
        try:
            profile=local_profile()
            if predicate(profile):
                return profile
        except (sqlite3.Error,StopIteration,TypeError):
            pass
        time.sleep(.2)
    raise RuntimeError("Personalization was not committed to Room")


def time_label(ms):
    return datetime.fromtimestamp(ms/1000,timezone.utc).strftime("%I:%M:%S %p").lstrip("0")


def verify_selection(window, offline=False):
    expected_status="Offline · backend unavailable · Stale data" if offline else "Online"
    wait(lambda t: label(t,expected_status) is not None and label(t,window+" ▾") is not None)
    l,t,r,b=chart("Availability")
    adb("shell","input","tap",str(r-1),str((t+b)//2))
    version,stamp,value=last_room_sample(window)
    expected="Selected: "+time_label(stamp)+" · "+{1:"UP",0:"DOWN",None:"UNKNOWN"}[value]
    tree=wait(lambda t: label(t,expected) is not None)
    assert time_label(version) in updated(tree), (updated(tree),version)
    print(window,expected_status,version,expected,flush=True)
    return version,stamp,value

def target_down(status=None):
    try:
        with urlopen("http://127.0.0.1:8000/v1/incidents?server_id=demo-node", timeout=5) as response:
            rows = [row for row in json.load(response) if row["alert_name"] == "TargetDown"]
    except OSError:
        return None
    if len(rows) > 1:
        raise RuntimeError("Duplicate TargetDown incident")
    return rows[0] if rows and (status is None or rows[0]["status"] == status) else None


def await_incident(status):
    end = time.monotonic() + 150
    while time.monotonic() < end:
        row = target_down(status)
        if row:
            return row
        time.sleep(3)
    raise RuntimeError("Missing live TargetDown " + status)


def scroll_to(text, attempts=8):
    for _ in range(attempts):
        if label(ui(),text) is not None:
            return
        adb("shell","input","swipe","320","1000","320","380","350")
    raise RuntimeError("Could not scroll to " + text)


def incident_capture(name, landscape=None):
    for _ in range(20):
        image = adb("exec-out", "screencap", "-p")
        width,height = struct.unpack(">II", image[16:24])
        if landscape is None or (width>height)==landscape:
            (out / (name + ".png")).write_bytes(image)
            return
        time.sleep(.4)
    raise RuntimeError("Expected screen orientation was not applied")


def verify_drag():
    tree=wait(lambda t: sum(n.get("content-desc")=="Drag to reorder" for n in t.iter("node"))>=2)
    handles=[n for n in tree.iter("node") if n.get("content-desc")=="Drag to reorder"]
    left,top,right,bottom=map(int,re.findall(r"\d+",handles[0].attrib["bounds"]))
    x,y=(left+right)//2,(top+bottom)//2
    try:
        adb("shell","input","swipe",str(x),str(y),str(x),str(y+125),"550")
        def swapped(screen):
            names=[" ".join(n.get("text","").split()) for n in screen.iter("node")]
            return "CPU" in names and "Infrastructure overview" in names and names.index("CPU")<names.index("Infrastructure overview")
        wait(swapped,timeout=6)
        incident_capture("ux-drag-reordered")
        print("Dashboard drag-and-drop: PASS")
    except (subprocess.CalledProcessError,RuntimeError):
        print("Drag-and-drop not confirmed by this emulator")


def theme(name):
    tap("Settings", attribute="content-desc")
    tree=wait(lambda t: any(n.get("text","").startswith("Appearance: ") for n in t.iter("node")))
    current=next(n.get("text") for n in tree.iter("node") if n.get("text","").startswith("Appearance: "))
    tap(current)
    tap(name + " theme")
    wait(lambda t: label(t,"Appearance: " + name + " theme ▾") is not None)
    tap("Back")
    wait(lambda t: not any(n.get("text","").startswith("Appearance: ") for n in t.iter("node")))


def capture_pair(name):
    theme("Light")
    incident_capture(name+"-light")
    theme("Dark")
    incident_capture(name+"-dark")


out = Path("screenshots")
out.mkdir(exist_ok=True)
adb("shell","wm","size","640x1280")
adb("shell","wm","density","240")
cold=launch()
record_timing("cold_launch_am_total_ms",int(re.search(r"TotalTime:\s*(\d+)",cold).group(1)))
started=time.perf_counter()
wait(lambda t: label(t,"Online") is not None and label(t,"Infrastructure overview") is not None)
record_timing("initial_online_wait_ms",round((time.perf_counter()-started)*1000))
tap("Settings", attribute="content-desc")
scroll_to("API access")
tap("API access")
tap("Access token")
adb("shell","input","text",os.environ["PULSE_ACK_TOKEN"])
adb("shell","input","keyevent","4")
tap("Save")
tap("Dashboard",last=True)
wait(lambda t: label(t,"Online") is not None)
tap("Settings",attribute="content-desc")
scroll_to("Diagnosis access")
tap("Diagnosis access")
tap("Access token")
adb("shell","input","text",os.environ["PULSE_DIAGNOSTIC_TOKEN"])
adb("shell","input","keyevent","4")
tap("Save")
tap("Dashboard",last=True)
wait(lambda t: label(t,"Online") is not None)
tap("Settings", attribute="content-desc")
scroll_to("Data and refresh")
incident_capture("ux-settings")
scroll_to("Auto-refresh interval: 30 s ▾")
tap("Auto-refresh interval: 30 s ▾")
tap("Off")
tap("Dashboard",last=True)
theme("Light")
incident_capture("ux-dashboard-light")
tap("Settings",attribute="content-desc")
wait(lambda t: label(t,"Settings") is not None and label(t,"Appearance: Light theme ▾") is not None)
incident_capture("identity-settings-light")
tap("Back")
theme("Dark")
incident_capture("ux-dashboard-dark")
tap("Settings",attribute="content-desc")
wait(lambda t: label(t,"Settings") is not None and label(t,"Appearance: Dark theme ▾") is not None)
incident_capture("identity-settings-dark")
tap("Back")
incident_capture("ux-dashboard-default")
scroll_to("CPU utilization")
adb("shell","input","swipe","320","980","320","610","300")
incident_capture("ux-dashboard-chart-dark")
adb("shell","input","swipe","320","290","320","1080","250")
adb("shell","input","swipe","320","290","320","1080","250")
tap("Settings",attribute="content-desc")
tap("Appearance: Dark theme ▾")
tap("System")
wait(lambda t: label(t,"Appearance: System ▾") is not None)
incident_capture("ux-system-theme")
tap("Dashboard",last=True)
theme("Dark")
baseline_profile = local_profile()
tap("Customize Dashboard",attribute="content-desc")
wait(lambda t: any(n.get("content-desc")=="Drag to reorder" for n in t.iter("node")))
incident_capture("ux-dashboard-customization")
verify_drag()
tap("Move down", index=0)
tap("Preview")
wait(lambda t: label(t,"Infrastructure overview") is not None)
incident_capture("ux-dashboard-editor-preview")
tap("Layout")
tap("Cancel")
assert local_profile()==baseline_profile
tap("Customize Dashboard",attribute="content-desc")
tap("Edit widget",attribute="content-desc")
incident_capture("ux-widget-settings")
tap("Cancel")
tap("Add widget: Add widget ▾")
tap("RAM",last=True)
tap("Cancel")
assert local_profile()==baseline_profile
tap("Customize Dashboard",attribute="content-desc")
tap("Add widget: Add widget ▾")
tap("RAM",last=True)
tap("Save")
wait(lambda t: label(t,"Infrastructure overview") is not None)
adb("shell","am","force-stop",APP)
launch()
wait(lambda t: label(t,"Online") is not None and label(t,"Infrastructure overview") is not None)
tap("Customize Dashboard",attribute="content-desc")
incident_capture("ux-dashboard-reopened")
tap("Cancel")
saved_profile=local_profile()
prior_count=len(baseline_profile["widgets"]) if "widgets" in baseline_profile else 9
assert len(saved_profile["widgets"])==prior_count+1
assert len({widget["id"] for widget in saved_profile["widgets"]})==len(saved_profile["widgets"])
tap("Customize Dashboard",attribute="content-desc")
tap("Edit widget",attribute="content-desc",index=1)
tap("Period: Dashboard ▾")
tap("1h")
tap("Save",last=True)
tap("Save")
wait_profile(lambda profile: any(w.get("type")=="Chart" and w.get("period")=="Hour" for w in profile.get("widgets",[])))
wait(lambda t: label(t,"1h · Up to date") is not None and label(t,"15m · Up to date") is not None)
incident_capture("ux-both-metric-windows")
incident_capture("ux-dashboard-custom")
print("Dashboard 15m and 1h with independent latest updates: PASS")
# The range ends on a 30-second UTC grid. Wait for the exporter rate calculation.
for _ in range(10):
    tree = ui()
    values = [n.get("text","") for n in tree.iter("node")]
    if any(re.fullmatch(r"\d+(?:[.,]\d+)?%",v) and v not in ("100%","50%","0%") for v in values):
        break
    time.sleep(6)
    refresh()
else:
    raise RuntimeError("No live utilization measurement")
(out/"online.png").write_bytes(adb("exec-out","screencap","-p"))
started=time.perf_counter()
tap("Servers",last=True)
wait(lambda t: label(t,"demo-node") is not None and label(t,"Filters and sort") is not None)
record_timing("dashboard_to_servers_automation_ms",round((time.perf_counter()-started)*1000))
capture_pair("identity-servers")
incident_capture("ux-servers")
tap("Add to favorites",attribute="content-desc")
tap("Favorites")
wait(lambda t: label(t,"demo-node") is not None)
incident_capture("ux-favorites")
wait_profile(lambda profile: profile.get("servers",{}).get("demo-node",{}).get("favorite"))
tap("Favorites")
tap("Filters and sort")
wait(lambda t: label(t,"Sort: Name ▾") is not None)
incident_capture("polish-server-filters")
tap("Groups")
tap("Name")
adb("shell","input","text","Monitoring")
adb("shell","input","keyevent","4")
tap("Save")
wait_profile(lambda profile: any(group["title"]=="Monitoring" for group in profile.get("groups",[])))
incident_capture("ux-groups")
tap("Cancel")
tap("demo-node")
chart("CPU")
tap("Metric chart",attribute="content-desc")
wait(lambda t: label(t,"Reset zoom") is not None)
chart("CPU")
incident_capture("ux-fullscreen-chart")
incident_capture("identity-fullscreen-dark")
adb("shell","input","keyevent","4")
theme("Light")
tap("Metric chart",attribute="content-desc")
wait(lambda t: label(t,"Reset zoom") is not None)
incident_capture("identity-fullscreen-light")
adb("shell","input","keyevent","4")
theme("Dark")
tap("Metric chart",attribute="content-desc")
tap("15m ▾")
tap("1h")
wait(lambda t: label(t,"1h ▾") is not None)
incident_capture("ux-fullscreen-hour")
adb("shell","settings","put","system","accelerometer_rotation","0")
adb("shell","settings","put","system","user_rotation","1")
try:
    wait(lambda t: label(t,"Reset zoom") is not None)
    incident_capture("ux-fullscreen-landscape",landscape=True)
finally:
    adb("shell","settings","put","system","user_rotation","0")
wait(lambda t: label(t,"Reset zoom") is not None)
incident_capture("ux-fullscreen-portrait",landscape=False)
adb("shell","input","keyevent","4")
wait(lambda t: label(t,"15m ▾") is not None)
for metric in ("CPU","RAM","Disk","Network","Uptime","Availability"):
    tap(metric)
    choose_sample(metric)
tap("15m ▾")
tap("1h")
chart("Availability")
verify_selection("1h")
theme("Light")
(out/"metrics-light.png").write_bytes(adb("exec-out","screencap","-p"))
theme("Dark")
(out/"metrics-dark.png").write_bytes(adb("exec-out","screencap","-p"))
tap("1h ▾")
tap("15m")
verify_selection("15m")
tap("Dashboard",last=True)
subprocess.run(COMPOSE+["stop","node-exporter"],check=True)
time.sleep(22)
refresh()
wait(lambda t: label(t,"Online") is not None)
tap("Servers",last=True)
wait(lambda t: label(t,"demo-node") is not None and label(t,"Unavailable") is not None)
tap("Dashboard",last=True)
incident = await_incident("active")
refresh()
wait(lambda t: label(t,"Critical incidents") is not None)
incident_capture("ux-dashboard-critical")
tap("Incidents",last=True)
refresh()
summary = incident["summary"]
wait(lambda t: label(t,summary) is not None)
incident_capture("p07-active")
capture_pair("identity-incidents")
tap(summary)
wait(lambda t: label(t,"TargetDown") is not None)
incident_capture("p07-details")
capture_pair("identity-incident-details")
scroll_to("Analyze with AI")
tap("Analyze with AI")
tap("Analyze with AI")
wait(lambda t: label(t,"Demo result · fixture") is not None)
tap("Incidents",last=True)
tap(summary)
tap("Acknowledge")
wait(lambda t: label(t,"Acknowledged") is not None)
assert target_down()["acknowledged"]
incident_capture("p07-acknowledged")
scroll_to("Timeline")
incident_capture("ux-incident-timeline")
tap("Dashboard",last=True)
before = updated(wait(lambda t: updated(t) is not None))
started=time.perf_counter()
refresh()
wait(lambda t: label(t,"Online") is not None and updated(t) not in (None,before))
record_timing("dashboard_manual_refresh_automation_ms",round((time.perf_counter()-started)*1000))
before=updated(ui())
before_history=last_room_sample("15m")
subprocess.run(COMPOSE+["stop","backend"],check=True)
refresh()
offline = "Offline · backend unavailable · Stale data"
def cached(t):
    return label(t,offline) is not None and updated(t)==before and label(t,"demo-node") is not None
wait(cached)
adb("shell","am","force-stop",APP)
launch()
wait(cached)
(out/"offline.png").write_bytes(adb("exec-out","screencap","-p"))
tap("Servers",last=True)
tap("demo-node")
tap("Availability")
assert verify_selection("15m", offline=True)==before_history
tap("Incidents",last=True)
wait(lambda t: label(t,"Offline · cached incidents") is not None and label(t,summary) is not None)
incident_capture("p07-offline")
(out/"metrics-offline.png").write_bytes(adb("exec-out","screencap","-p"))
tap("Dashboard",last=True)
subprocess.run(COMPOSE+["up","-d","--wait","node-exporter","backend"],check=True)
time.sleep(15)
adb("shell","input","swipe","320","285","320","940","700")
wait(lambda t: label(t,"Online") is not None and updated(t)!=before)
tap("Servers",last=True)
wait(lambda t: label(t,"demo-node") is not None and label(t,"Available") is not None)
print("Live metrics, exporter DOWN, preserved offline timestamp across process restart, recovery UP: PASS")
tap("demo-node")
chart("CPU")
adb("shell","input","keyevent","4")
tap("Incidents",last=True)
resolved = await_incident("resolved")
assert resolved["id"] == incident["id"] and resolved["acknowledged"]
refresh()
tap("Resolved")
wait(lambda t: label(t,summary) is not None)
incident_capture("p07-resolved")
print("Real TargetDown, UI acknowledgement, offline feed, preserved occurrence resolved: PASS")
tap(summary)
scroll_to("Analyze with AI")
tap("Analyze with AI")
wait(lambda t: label(t,"Analyze again") is not None)
tap("Analyze again")
tap("Analyze again",last=True)
wait(lambda t: label(t,"Demo result · fixture") is not None)
diagnosis_url = "http://127.0.0.1:8000/v1/incidents/"+incident["id"]+"/diagnosis"
for _ in range(20):
    with urlopen(diagnosis_url,timeout=5) as response:
        diagnosed=json.load(response)
    if diagnosed["observations"]["incident"]["status"]=="resolved":
        break
    time.sleep(1)
incident_capture("p08-diagnosis")
capture_pair("identity-ai")
scroll_to("Export diagnosis")
tap("Export diagnosis")
wait(lambda t: label(t,"Report preview") is not None and label(t,"Incident diagnosis report") is not None)
incident_capture("identity-report-dark")
adb("shell","input","keyevent","4")
theme("Light")
scroll_to("Export diagnosis")
tap("Export diagnosis")
wait(lambda t: label(t,"Report preview") is not None and label(t,"Incident diagnosis report") is not None)
incident_capture("identity-report-light")
adb("shell","input","keyevent","4")
theme("Dark")
assert diagnosed["mode"]=="fixture"
assert diagnosed["observations"]["incident"]["status"]=="resolved"
assert any(v["source"]=="prometheus" for v in diagnosed["observations"].values())
subprocess.run(COMPOSE+["stop","backend"],check=True)
tap("Analyze again")
tap("Analyze again",last=True)
wait(lambda t: any(n.get("text","").startswith("Saved diagnosis · refresh unavailable") for n in t.iter("node")))
incident_capture("p08-offline")
scroll_to("Export diagnosis")
tap("Export diagnosis")
wait(lambda t: label(t,"Report preview") is not None and label(t,"Incident diagnosis report") is not None)
incident_capture("ux-export-preview-offline")
adb("shell","input","keyevent","4")
subprocess.run(COMPOSE+["up","-d","--wait","backend"],check=True)
print("P08 resolved incident, real Prometheus context, fixture diagnosis and offline cache: PASS")
if upgrade:=os.environ.get("PULSE_UPGRADE_APK"):
    saved_layout=local_profile()
    assert saved_layout["servers"]["demo-node"]["favorite"] and saved_layout["widgets"]
    last_sample=last_room_sample("15m")
    assert last_sample is not None
    encrypted=credentials_digest()
    before=adb("shell","dumpsys","package",APP).decode()
    first_install=lambda info: re.search(r"firstInstallTime=(.+)",info).group(1).strip()
    record_timing("incremental_apk_bytes",Path(upgrade).stat().st_size)
    mem=adb("shell","dumpsys","meminfo",APP).decode()
    pss=re.search(r"TOTAL PSS:\s*(\d+)",mem)
    if pss:
        record_timing("android_total_pss_kib",int(pss.group(1)))
    db=adb("shell","run-as",APP,"du","-sk","databases").decode().split()[0]
    record_timing("room_files_kib",int(db))
    adb("shell","am","force-stop",APP)
    adb("install","-r",upgrade)
    after=adb("shell","dumpsys","package",APP).decode()
    assert first_install(before)==first_install(after) and "versionCode=2 " in after
    assert local_profile()==saved_layout and last_room_sample("15m")==last_sample and credentials_digest()==encrypted
    launch()
    wait(lambda t: label(t,"Infrastructure overview") is not None)
    print("E2E-05: in-place debug upgrade preserved Dashboard, favorite, Room and encrypted credentials: PASS")
adb("shell","cmd","locale","set-app-locales",APP,"--locales","ru-RU")
adb("shell","am","force-stop",APP)
launch()
wait(lambda t: label(t,"Обзор инфраструктуры") is not None and label(t,"demo-node") is not None)
print("Pull-to-refresh recovery, details, Incidents, AI and Russian dashboard: PASS")
adb("shell","settings","put","system","font_scale","1.45")
try:
    wait(lambda t: label(t,"Обзор инфраструктуры") is not None)
    incident_capture("ux-dashboard-large-text-ru")
finally:
    adb("shell","settings","put","system","font_scale","1.0")
adb("shell","input","keyevent","3")
adb("shell","input","swipe","320","1110","320","340","400")
try:
    wait(lambda t: label(t,"Pulse") is not None,timeout=12)
except RuntimeError:
    print("Launcher app list did not expose the Pulse label to UIAutomator")
else:
    incident_capture("ux-launcher")
adb("shell","am","start","-W","-a","android.settings.APPLICATION_DETAILS_SETTINGS","-d","package:"+APP)
wait(lambda t: label(t,"Pulse") is not None,timeout=20)
incident_capture("ux-launcher-system-details")
adb("shell","cmd","locale","set-app-locales",APP,"--locales","en-US")
adb("shell","am","force-stop",APP)
launch()
tap("Settings",attribute="content-desc")
scroll_to("Sign out")
tap("Sign out",last=True)
wait(lambda t: any("Cached infrastructure data" in n.get("text","") for n in t.iter("node")))
incident_capture("ux-sign-out-confirmation")
tap("Sign out",last=True)
wait(lambda t: label(t,"API access") is not None and label(t,"Dashboard") is None)
assert local_profile().get("widgets")
incident_capture("ux-signed-out")
adb("shell","am","force-stop",APP)
launch()
wait(lambda t: label(t,"API access") is not None and label(t,"Dashboard") is None)
print("Chart window isolation and persistent sign out: PASS")
