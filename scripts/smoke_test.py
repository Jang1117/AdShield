"""Run against a disposable emulator only. Installs APK and resets AdShield test data."""
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import time
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ADB = str(Path(os.environ.get("ANDROID_HOME", str(Path.home() / "AppData/Local/Android/Sdk"))) / "platform-tools/adb.exe")
SERIAL = os.environ.get("ADSHIELD_TEST_SERIAL", "emulator-5554")
REPORTS = ROOT / "app/build/smoke"
REPORTS.mkdir(parents=True, exist_ok=True)
results = []


def adb(*args, timeout=25, check=True):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, check=check, timeout=timeout).stdout


def ui():
    # 화면이 바뀌는 중에는 dump가 실패하고 이전 파일이 남으므로 지운 뒤 다시 시도한다.
    raw = b""
    for _ in range(6):
        adb("shell", "rm", "-f", "/data/local/tmp/adshield-ui.xml", check=False)
        adb("shell", "uiautomator", "dump", "/data/local/tmp/adshield-ui.xml", check=False)
        raw = adb("shell", "cat", "/data/local/tmp/adshield-ui.xml", check=False)
        if raw.strip().endswith(b"</hierarchy>"):
            break
        time.sleep(1.5)
    (REPORTS / "last-ui.xml").write_bytes(raw)
    return ET.fromstring(raw)


def click(text=None, resource=None, optional=False):
    tree = ui()
    if text and not any(n.get("text", "").startswith(text) for n in tree.iter("node")):
        for _ in range(2):
            adb("shell", "input", "swipe", "540", "400", "540", "2000", "200")
        tree = ui()
        for _ in range(5):
            if any(n.get("text", "").startswith(text) for n in tree.iter("node")):
                break
            adb("shell", "input", "swipe", "540", "1900", "540", "500", "200")
            tree = ui()
    for node in tree.iter("node"):
        if (text is not None and node.get("text", "").startswith(text)) or (resource and node.get("resource-id") == resource):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
            time.sleep(0.4)
            return True
    if optional:
        return False
    raise AssertionError(f"UI target missing: {text or resource}")


def check_screen(text):
    assert any(text in n.get("text", "") for n in ui().iter("node")), text


def dns(domain, expected):
    labels = b"".join(bytes([len(x)]) + x.encode("ascii") for x in domain.split(".")) + b"\0"
    query = struct.pack("!6H", 0x5142, 0x0100, 1, 0, 0, 0) + labels + struct.pack("!2H", 1, 1)
    local = REPORTS / "query.bin"
    local.write_bytes(query)
    adb("push", str(local), "/data/local/tmp/adshield-query.bin")
    response = adb("exec-out", "sh", "-c", "toybox nc -u -W 3 -q 3 10.73.0.2 53 < /data/local/tmp/adshield-query.bin", timeout=12, check=False)
    assert len(response) >= 12, f"No DNS response: {domain}"
    tid, flags, *_ = struct.unpack("!6H", response[:12])
    assert tid == 0x5142 and flags & 0x8000 and flags & 15 == expected, (domain, response.hex())
    results.append({"domain": domain, "rcode": flags & 15, "bytes": len(response)})


def edit(title, domain):
    click("내 규칙")
    click(title)
    time.sleep(2)
    tree = ui()
    editbox = next(n for n in tree.iter("node") if n.get("class") == "android.widget.EditText")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", editbox.get("bounds")))
    adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(1.5)
    adb("shell", "input", "text", domain)
    time.sleep(1)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    click("저장")


def main():
    assert SERIAL.startswith("emulator-") and adb("shell", "getprop", "ro.kernel.qemu").strip() == b"1", "Disposable emulator required"
    private_dns = adb("shell", "settings", "get", "global", "private_dns_mode").decode().strip()
    try:
        adb("install", "-r", os.environ.get("ADSHIELD_TEST_APK", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk")), timeout=90)
        adb("shell", "pm", "clear", "com.jang.adshield")
        adb("shell", "settings", "put", "global", "private_dns_mode", "off")
        adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        adb("shell", "wm", "dismiss-keyguard")
        adb("shell", "am", "start", "-n", "com.jang.adshield/.MainActivity")
        time.sleep(8)
        click("차단 켜기")
        click("계속")
        click(resource="android:id/button1", optional=True)  # Android VPN confirmation
        click(resource="com.android.permissioncontroller:id/permission_allow_button", optional=True)
        check_screen("DNS 필터 실행 중")
        if os.environ.get("ADSHIELD_BOOTSTRAP_ONLY") == "1":
            results.append({"vpn_permission_bootstrap": "passed"})
            sys.exit(0)
        dns("doubleclick.net", 3)
        dns("example.com", 0)
        lookup = adb("shell", "ping", "-c", "1", "-W", "1", "www.iana.org", check=False)
        assert b"PING " in lookup, lookup
        results.append({"android_system_resolver": "passed"})
        edit("차단 목록", "example.com")
        dns("example.com", 3)
        edit("허용 목록", "example.com")
        dns("example.com", 0)
        results.append({"live_rule_updates": "passed"})
        click("보상형 광고")
        click("1분 허용")
        check_screen("광고 잠시 허용 중")
        dns("doubleclick.net", 0)
        click("지금 차단 재개")
        check_screen("DNS 필터 실행 중")
        dns("doubleclick.net", 3)
        results.append({"pause_and_resume": "passed"})
        for _ in range(3):
            click("차단 끄기")
            check_screen("차단이 꺼져 있습니다")
            click("차단 켜기")
            check_screen("DNS 필터 실행 중")
            dns("doubleclick.net", 3)
        results.append({"start_stop_cycles": 3})
        (REPORTS / "connected.png").write_bytes(adb("exec-out", "screencap", "-p"))
        click("차단 끄기")
        check_screen("차단이 꺼져 있습니다")
        results.append({"stopped": "passed"})
    finally:
        if private_dns == "null":
            adb("shell", "settings", "delete", "global", "private_dns_mode", check=False)
        else:
            adb("shell", "settings", "put", "global", "private_dns_mode", private_dns, check=False)
        (REPORTS / "results.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(results, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
