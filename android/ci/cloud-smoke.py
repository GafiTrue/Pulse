"""Verify the cloud build through the installed app's accessibility tree."""

import re
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=25)


adb("shell", "wm", "size", "640x1280")
adb("shell", "wm", "density", "240")
adb("shell", "am", "start", "-W", "-n", "dev.pulse.app/.MainActivity")
deadline = time.monotonic() + 120
texts = []
while time.monotonic() < deadline:
    adb("shell", "uiautomator", "dump", "/sdcard/pulse-cloud.xml")
    tree = ET.fromstring(adb("shell", "cat", "/sdcard/pulse-cloud.xml"))
    texts = [node.get("text", "") for node in tree.iter("node")]
    samples = next(
        (text for text in texts
         if re.fullmatch(r"Network [\d.,]+ B/s · Uptime \d+ s", text)),
        None,
    )
    if (
        "Online" in texts
        and "Metrics for demo-node" in texts
        and any(text.startswith("Last updated") for text in texts)
        and samples
    ):
        print(f"Cloud sync confirmed in the installed APK: {samples}", flush=True)
        Path("cloud-dashboard.png").write_bytes(adb("exec-out", "screencap", "-p"))
        break
    time.sleep(2)
else:
    raise RuntimeError(f"Expected online cloud measurements in the app: {texts!r}")
