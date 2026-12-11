
"""Exercise a signed, non-debuggable release build on a disposable offline emulator."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile

APP = "dev.pulse.app"
COMPONENT = APP + "/.MainActivity"


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True)


def screen():
    adb("shell", "uiautomator", "dump", "/sdcard/pulse-release.xml")
    xml = adb("shell", "cat", "/sdcard/pulse-release.xml")
    return list(ET.fromstring(xml).iter("node"))


def lookup(text, attribute="text", *, prefix=False):
    until = time.monotonic() + 35
    while time.monotonic() < until:
        for node in screen():
            value = node.get(attribute, "")
            matches = value.startswith(text) if prefix else value == text
            if matches:
                return node
        time.sleep(0.3)
    raise AssertionError(f"Missing expected UI element: {text}")


def tap(text, attribute="text", *, prefix=False):
    node = lookup(text, attribute, prefix=prefix)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    assert right > left and bottom > top, f"Invalid bounds for {text}"
    adb("shell", "input", "tap", (left + right) // 2, (top + bottom) // 2)


def package_state():
    info = adb("shell", "dumpsys", "package", APP)
    return (
        int(re.search(r"\bversionCode=(\d+)\b", info).group(1)),
        re.search(r"\bfirstInstallTime=(.+)", info).group(1).strip(),
    )


def launch():
    assert "Status: ok" in adb("shell", "am", "start", "-W", "-n", COMPONENT)


def main(folder, run_number):
    for offset in (0, 1):
        with ZipFile(folder / f"pulse-cloud-{offset}.apk") as apk:
            assert any(b"https://153-51-182-113.sslip.io/" in apk.read(entry) for entry in apk.namelist()
                       if re.fullmatch(r"classes[0-9]*\.dex", entry)), "Missing HTTPS endpoint in signed APK"
    base = 100000 + 2 * run_number
    adb("shell", "cmd", "connectivity", "airplane-mode", "enable")
    adb("shell", "svc", "wifi", "disable")
    assert adb("shell", "settings", "get", "global", "airplane_mode_on").strip() == "1"
    assert adb("shell", "settings", "get", "global", "wifi_on").strip() == "0"
    adb("install", folder / "pulse-cloud-0.apk")
    non_debug = subprocess.run(["adb", "shell", "run-as", APP, "id"], capture_output=True, text=True)
    assert non_debug.returncode != 0 and "not debuggable" in (non_debug.stdout + non_debug.stderr)
    installed, first_install = package_state()
    assert installed == base

    launch()
    tap("API access")
    tap("Access token")
    adb("shell", "input", "text", "pulse-fixture-offline-release-smoke-token")
    adb("shell", "input", "keyevent", "4")
    tap("Save")
    lookup("Settings", "content-desc")
    tap("Settings", "content-desc")
    tap("Dashboard presets:", prefix=True)
    tap("Minimal")
    lookup("Dashboard presets: Minimal", prefix=True)

    adb("shell", "am", "force-stop", APP)
    adb("install", "-r", folder / "pulse-cloud-1.apk")
    assert package_state() == (base + 1, first_install)
    launch()
    tap("Settings", "content-desc")
    lookup("Dashboard presets: Minimal", prefix=True)
    downgrade = subprocess.run(["adb", "install", "-r", str(folder / "pulse-cloud-0.apk")],
                               capture_output=True, text=True)
    assert downgrade.returncode != 0 and "INSTALL_FAILED_VERSION_DOWNGRADE" in (downgrade.stdout + downgrade.stderr)
    assert package_state() == (base + 1, first_install)
    print("Non-debuggable release launched offline; credential gate and Room preset persisted across in-place upgrade.")


if __name__ == "__main__":
    main(Path(sys.argv[1]), int(sys.argv[2]))
