"""Verify a real GitHub update using a disposable emulator and the signed lower-version test APK."""
import json
from pathlib import Path
import time
import smoke_test as device

adb = device.adb
click = device.click
assert device.SERIAL.startswith("emulator-") and adb("shell", "getprop", "ro.kernel.qemu").strip() == b"1"
device.REPORTS = device.ROOT / "app/build/update-smoke"
device.REPORTS.mkdir(parents=True, exist_ok=True)
release = json.loads((device.ROOT / "dist/update.json").read_text())
target_version = release["versionName"]


def wait_text(text, seconds=90):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if any(text in node.get("text", "") for node in device.ui().iter("node")):
            return
        time.sleep(1)
    raise AssertionError("Timed out waiting for " + text)


adb("uninstall", "com.jang.adshield", check=False)
adb("install", str(device.ROOT / "app/build/upgrade-base-release.apk"), timeout=90)
adb("shell", "am", "start", "-n", "com.jang.adshield/.MainActivity")
time.sleep(1)
click("차단 켜기")
click("계속")
click(resource="android:id/button1", optional=True)
click(resource="com.android.permissioncontroller:id/permission_allow_button", optional=True)
device.check_screen("DNS 필터 실행 중")
device.edit("허용 목록", "persist.example.com")
click("앱 업데이트")
click("새 버전 확인")
wait_text("새 버전 " + target_version)
print("GitHub release detected by signed older app.", flush=True)
wait_text("설치 준비 완료")
notification = adb("shell", "dumpsys", "notification", "--noredact").decode("utf-8", errors="replace")
assert "AdShield " + target_version in notification
print("APK automatically downloaded and verified; update notification present.", flush=True)
click("업데이트 설치")
wait_text("Allow from this source", 30)
assert (click(resource="android:id/switch_widget", optional=True) or
        click("Allow from this source", optional=True)), "Unknown-source permission switch missing"
adb("shell", "input", "keyevent", "KEYCODE_BACK")
wait_text("Update", 30)
click("Update")
deadline = time.monotonic() + 90
while time.monotonic() < deadline:
    package = adb("shell", "dumpsys", "package", "com.jang.adshield").decode()
    if "versionName=" + target_version in package:
        break
    tree = device.ui()
    texts = {node.get("text", "") for node in tree.iter("node")}
    if "Harmful app blocked" in texts:
        (device.REPORTS / "play-protect-blocked.png").write_bytes(adb("exec-out", "screencap", "-p"))
        result = dict(github_release_check=True, automatic_download=True, update_notification=True,
                      android_install_permission=True, system_install=False, settings_preserved=None,
                      blocker="Google Play Protect: Harmful app blocked", target_version=target_version)
        (device.REPORTS / "results.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
        raise AssertionError("Google Play Protect blocked installation; protection was left enabled.")
    if "Scan app" in texts:
        click("Scan app")
    time.sleep(1)
else:
    raise AssertionError("System installer did not install version " + target_version)
adb("shell", "am", "start", "-n", "com.jang.adshield/.MainActivity")
click("허용 목록")
device.check_screen("persist.example.com")
adb("shell", "input", "keyevent", "KEYCODE_BACK")
(device.REPORTS / "updated.png").write_bytes(adb("exec-out", "screencap", "-p"))
result = dict(github_release_check=True, automatic_download=True, update_notification=True,
              android_install_permission=True, system_install=True, installed_version=target_version, settings_preserved=True)
(device.REPORTS / "results.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
print(json.dumps(result, indent=2))
