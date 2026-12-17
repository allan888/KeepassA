#!/usr/bin/env python3
"""Validate the unsigned build before transfer to a clean signing runner."""
import json
import os
from pathlib import Path
import shutil
import subprocess
from urllib.parse import unquote
import zipfile
from check_alignment import check_alignment

tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/34.0.0"
apk, = Path("app/build/outputs/apk/dev/release").glob("*-unsigned.apk")
out = Path("dist")
out.mkdir(exist_ok=True)
config = json.loads(Path("app/src/main/res/raw/auth_config_single_account_release.json").read_text())
package = "io.github.ldkfinal108888max.kpa"
signature = unquote(config["redirect_uri"].removeprefix(f"msauth://{package}/"))
if signature != "BUlau5o+JZwSYlofUA7BSV2gf/E=":
    raise SystemExit("Wrong Microsoft redirect signature for the pinned signing identity")
manifest = subprocess.check_output([tools / "aapt", "dump", "xmltree", apk, "AndroidManifest.xml"], text=True)
if f'"{package}"' not in manifest or f'"/{signature}"' not in manifest:
    raise SystemExit("MSAL callback does not match AndroidManifest.xml")
with zipfile.ZipFile(apk) as archive:
    # AGP can shorten resource names, so identify MSAL JSON by content.
    matches = 0
    for entry in archive.infolist():
        if not entry.filename.startswith("res/") or entry.file_size > 65536:
            continue
        body = archive.read(entry)
        if b'"redirect_uri"' in body and body.lstrip().startswith(b"{"):
            data = json.loads(body)
            if any(data[field] != config[field] for field in ("client_id", "redirect_uri")):
                raise SystemExit("Unexpected Microsoft identity configuration in APK")
            matches += 1
    if not matches:
        raise SystemExit("No MSAL configuration in APK")

check_alignment(apk)
subprocess.run([tools / "zipalign", "-c", "4", apk], check=True)
shutil.copyfile(apk, out / "unsigned.apk")
