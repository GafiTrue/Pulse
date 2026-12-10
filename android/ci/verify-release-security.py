
"""Verify security properties of the merged manifest and the shipped release APK."""
import re
import sys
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
backup_reference = app.get(ANDROID + "dataExtractionRules", "")
resource_table = open(sys.argv[3], encoding="utf-8").read()
backup_id = re.search(r"\bresource (0x[0-9a-fA-F]+)\s+(?:[\w.]+:)?xml/pulse_data_extraction\b", resource_table)
assert backup_id, "Backup policy is missing from the compiled resource table"
assert backup_reference.endswith(("/pulse_data_extraction", backup_id[1], backup_id[1][2:])), (
    f"Application backup policy references {backup_reference!r}"
)
backup = ET.parse(sys.argv[4]).getroot()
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
with ZipFile(sys.argv[2]) as apk:
    members = apk.namelist()
    assert not any(name.endswith((".p12", ".jks", ".keystore", ".env")) for name in members)
    dex = [apk.read(name) for name in members if re.fullmatch(r"classes[0-9]*\.dex", name)]
    assert any(b"https://153-51-182-113.sslip.io/" in row for row in dex)
    assert all(b"http://10.0.2.2:8000" not in row for row in dex)
    assert all(b"PULSE_GIGACHAT_AUTHORIZATION_KEY" not in row for row in dex)
print("Release APK permissions, launcher, FileProvider, backup policy and HTTPS verified.")
