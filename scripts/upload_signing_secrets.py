"""Upload the local release key to repository Actions secrets; never print secret values."""
from pathlib import Path
import base64
import subprocess

root = Path(__file__).resolve().parents[1]
properties = dict(line.split("=", 1) for line in (Path.home() / ".android/adshield-signing.properties").read_text().splitlines() if "=" in line)
values = {
    "ADSHIELD_KEYSTORE_B64": base64.b64encode(Path(properties["storeFile"]).read_bytes()),
    "ADSHIELD_STORE_PASSWORD": properties["storePassword"].encode(),
    "ADSHIELD_KEY_PASSWORD": properties["keyPassword"].encode(),
}
for name, value in values.items():
    subprocess.run(["gh", "secret", "set", name, "--repo", "Jang1117/AdShield"], input=value, check=True, cwd=root)
print("Three signing secrets configured for GitHub Actions.")
