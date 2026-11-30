"""Prepare a signed release APK and updater manifest from an already-built release."""
from pathlib import Path
import hashlib
import json
import re
import shutil

root = Path(__file__).resolve().parents[1]
build = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
code = int(re.search(r"versionCode = (\d+)", build).group(1))
name = re.search(r'versionName = "([^"]+)"', build).group(1)
tag = "v" + name
dist = root / "dist"
dist.mkdir(exist_ok=True)
apk = dist / f"AdShield-{tag}.apk"
source = root / "app/build/outputs/apk/release/app-release.apk"
if not source.exists():
    raise SystemExit("Signed release APK missing. Configure signing and run assembleRelease.")
shutil.copyfile(source, apk)
manifest = dict(versionCode=code, versionName=name, tag=tag,
                sha256=hashlib.sha256(apk.read_bytes()).hexdigest(), size=apk.stat().st_size)
(dist / "update.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
(dist / "SHA256SUMS").write_text(f"{manifest['sha256']}  {apk.name}\n", encoding="utf-8")
print(f"Prepared {apk.name}, update.json, SHA256SUMS")
