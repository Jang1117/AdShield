"""Create a durable release key outside the repository. Does not print credentials."""
from pathlib import Path
import os
import secrets
import subprocess

directory = Path.home() / ".android"
directory.mkdir(exist_ok=True)
properties = directory / "adshield-signing.properties"
keystore = directory / "adshield-release.jks"
if properties.exists() or keystore.exists():
    raise SystemExit("Signing files already exist; preserving them.")
password = secrets.token_hex(24)
keytool = str(Path(os.environ["JAVA_HOME"]) / "bin/keytool.exe") if os.name == "nt" else "keytool"
env = dict(os.environ, ADSHIELD_NEW_KEY_PASSWORD=password)
subprocess.run([keytool, "-genkeypair", "-keystore", str(keystore), "-storetype", "PKCS12",
                "-alias", "adshield", "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000",
                "-storepass:env", "ADSHIELD_NEW_KEY_PASSWORD", "-keypass:env", "ADSHIELD_NEW_KEY_PASSWORD",
                "-dname", "CN=AdShield Release, O=AdShield", "-noprompt"], env=env, check=True)
properties.write_text(f"storeFile={keystore.as_posix()}\nstorePassword={password}\nkeyPassword={password}\n", encoding="utf-8")
print("Release keystore and signing properties created outside the repository. Back up both securely.")
