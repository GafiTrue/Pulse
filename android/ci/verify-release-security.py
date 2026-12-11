
"""Verify security properties of the merged manifest and the shipped release APK."""
import re
import subprocess
import sys
from pathlib import Path
from xml.etree import ElementTree as ET
from zipfile import ZipFile

ANDROID = "{http://schemas.android.com/apk/res/android}"
manifest = ET.parse(sys.argv[1]).getroot()
assert manifest.attrib["package"] == "dev.pulse.app"
permissions = {row.get(ANDROID + "name") for row in manifest.findall("uses-permission")}
assert permissions <= {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "dev.pulse.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
} and "android.permission.INTERNET" in permissions
app = manifest.find("application")
assert app is not None
assert app.get(ANDROID + "allowBackup") == "false"
assert app.get(ANDROID + "fullBackupContent") == "false"
resource_table = Path(sys.argv[3]).read_text(encoding="utf-8")
report_directory = Path(sys.argv[5])


def compiled_xml(name, reference):
    # Release resource paths can be shortened by the Android build tools.
    entry = re.search(
        rf"(?m)^\s*resource (0x[0-9a-fA-F]+)\s+(?:[\w.]+:)?xml/{name}\b[^\n]*\n"
        r"[^\n]*\(file\) (res/[^\s]+\.xml)\b",
        resource_table,
    )
    assert entry, f"Compiled resource xml/{name} missing from resource table"
    resource_id, apk_path = entry.groups()
    assert reference.endswith(("/" + name, resource_id, resource_id[2:])), (
        f"Expected xml/{name}, got {reference!r}"
    )
    content = subprocess.check_output(
        [sys.argv[4], "resources", "xml", "--file", "/" + apk_path, sys.argv[2]]
    )
    (report_directory / (name + ".xml")).write_bytes(content)
    return ET.fromstring(content)


backup = compiled_xml("pulse_data_extraction", app.get(ANDROID + "dataExtractionRules", ""))
assert backup.tag == "data-extraction-rules"
domains = {"root", "file", "database", "sharedpref", "external", "device_root",
           "device_file", "device_database", "device_sharedpref"}
for kind in ("cloud-backup", "device-transfer"):
    section = backup.find(kind)
    assert section is not None and all(node.tag == "exclude" for node in section)
    assert {(node.get("domain"), node.get("path")) for node in section} == {(domain, ".") for domain in domains}
assert app.get(ANDROID + "usesCleartextTraffic") == "false"
assert app.get(ANDROID + "debuggable") in (None, "false")
assert app.get(ANDROID + "networkSecurityConfig") is None
exported = {row.get(ANDROID + "name"): row for row in app if row.get(ANDROID + "exported") == "true"}
launcher = exported.pop("dev.pulse.app.MainActivity", None)
if launcher is None:
    launcher = exported.pop(".MainActivity", None)
assert launcher is not None and launcher.tag == "activity"
installer = exported.pop("androidx.profileinstaller.ProfileInstallReceiver", None)
if installer is not None:
    assert installer.tag == "receiver" and installer.get(ANDROID + "permission") == "android.permission.DUMP"
assert not exported
provider, = [row for row in app.findall("provider")
             if row.get(ANDROID + "authorities") == "dev.pulse.app.reports"]
assert provider.get(ANDROID + "exported") == "false"
assert provider.get(ANDROID + "grantUriPermissions") == "true"
provider_paths, = [row for row in provider.findall("meta-data")
                   if row.get(ANDROID + "name") == "android.support.FILE_PROVIDER_PATHS"]
paths = compiled_xml("pulse_report_paths", provider_paths.get(ANDROID + "resource", ""))
assert paths.tag == "paths"
assert [(row.tag, row.get("path")) for row in paths] == [("cache-path", "reports/")]
with ZipFile(sys.argv[2]) as apk:
    members = apk.namelist()
    assert not any(name.endswith((".p12", ".jks", ".keystore", ".env")) for name in members)
    dex = [apk.read(name) for name in members if re.fullmatch(r"classes[0-9]*\.dex", name)]
    assert any(b"https://153-51-182-113.sslip.io/" in row for row in dex)
    assert all(b"http://10.0.2.2:8000" not in row for row in dex)
    assert all(b"PULSE_GIGACHAT_AUTHORIZATION_KEY" not in row for row in dex)
print("Release APK permissions, launcher, FileProvider, backup policy and HTTPS verified.")
