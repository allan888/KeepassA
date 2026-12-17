#!/usr/bin/env python3
"""Prepare a disposable CI checkout. Signing is a separate step after Gradle."""
import base64
import json
import os
from pathlib import Path
import re
from urllib.parse import quote, unquote
from uuid import UUID

if Path("local.properties").exists():
    raise SystemExit("Use a clean checkout. Refusing to overwrite local.properties.")
package = "io.github.ldkfinal108888max.kpa"
raw = Path("app/src/main/res/raw")
configs = [raw / f"auth_config_single_account_{flavor}.json" for flavor in ("release", "debug")]
default = json.loads(configs[0].read_text())
client_id = str(UUID(os.getenv("MSAL_CLIENT_ID") or default["client_id"]))
prefix = f"msauth://{package}/"
signature = os.getenv("MSAL_SIGNATURE_HASH") or unquote(default["redirect_uri"].removeprefix(prefix))
if len(base64.b64decode(signature, validate=True)) != 20:
    raise SystemExit("Expected an Android Base64 SHA-1 signature hash.")
redirect = prefix + quote(signature, safe="")
print("Android package:", package, "\nMSAL signature hash:", signature, "\nRedirect URI:", redirect)
for path in configs:
    config = json.loads(path.read_text())
    config.update(client_id=client_id, redirect_uri=redirect)
    path.write_text(json.dumps(config, indent=2) + "\n")

Path("local.properties").write_text(f"msalKey={signature}\n")
app = Path("app/build.gradle")
gradle = app.read_text()
# The new repository starts at run 1 after versionCode 100014. Retrying the same run keeps the version code.
if os.getenv("GITHUB_RUN_NUMBER"):
    run = int(os.environ["GITHUB_RUN_NUMBER"])
    if not 1 <= run <= 2100000000 - 100014:
        raise SystemExit("Unexpected workflow run number")
    gradle, count = re.subn(r"(?m)^    versionCode [0-9]+$", f"    versionCode {100014 + run}", gradle)
    if count != 1:
        raise SystemExit("Cannot locate Android versionCode")
# Never generate a different signing key or expose signing credentials to Gradle.
gradle = re.sub(r"(?ms)^  signingConfigs \{.*?^  \}\n", "", gradle)
gradle = gradle.replace("signingConfig signingConfigs.release", "")
gradle = re.sub(r"(?ms)^def useFirebase = .*?^}", "def useFirebase = false", gradle)
gradle = re.sub(r"(?ms)^      if \(useFirebase\) \{.*?^      }", "", gradle)
gradle = re.sub(r"(?m)^  implementation .*libs.google.firebase.*$", "", gradle)
gradle = gradle.replace("minifyEnabled true", "minifyEnabled false").replace("shrinkResources true", "shrinkResources false")
app.write_text(gradle)
for name in ("service/feat/XLogFeature.kt", "view/main/MainModule.kt"):
    path = Path("app/src/main/java/com/lyy/keepassa") / name
    source = re.sub(r"(?m)^import com\.google\.firebase\..*\n", "", path.read_text())
    path.write_text(re.sub(r"(?ms)^            if \(com\.google\.firebase\.FirebaseApp.*?^            }", "", source))
strings = Path("app/src/main/res/values/strings.xml")
strings.write_text(strings.read_text().replace(">KeepassA</string>", ">KeepassA Fork</string>"))
# Resolve plugins directly. Avoid trying every third-party repository for metadata.
root = Path("build.gradle")
source = root.read_text().replace("classpath libs.google.firebase.gradle", "")
source = source.replace("id 'com.google.gms.google-services' version '4.4.3' apply false", "")
root.write_text(source)
settings = Path("settings.gradle")
source = settings.read_text()
plugins, dependencies = source.split("dependencyResolutionManagement {", 1)
plugins = """pluginManagement {
  repositories {
    google { content { includeGroupByRegex 'com[.]android.*'; includeGroupByRegex 'androidx[.].*'; includeGroup 'com.google.testing.platform' } }
    mavenCentral()
    gradlePluginPortal()
  }
}

"""
dependencies = dependencies.replace("mavenLocal()", "")
dependencies = dependencies.replace("maven { url 'https://maven.aliyun.com/nexus/content/groups/public/' }",
    """maven {
      url 'https://maven.aliyun.com/nexus/content/groups/public/'
      content {
        includeGroup 'com.gyf.immersionbar'
        includeGroup 'com.tencent.mars'
        includeGroup 'com.ypx.yimagepicker'
        includeGroup 'com.zzhoujay.markdown'
        includeGroup 'com.zzhoujay.richtext'
        includeGroup 'me.jessyan'
      }
    }""")
dependencies = dependencies.replace("maven { url 'https://jitpack.io' }",
    "maven { url 'https://jitpack.io'; content { includeGroup 'com.github.jadepeakpoet.ARouter' } }")
dependencies = dependencies.replace("Duo-SDK-Feed/maven/v1'",
    "Duo-SDK-Feed/maven/v1'\n      content { includeGroup 'com.microsoft.device.display' }")
# Shared runners occasionally receive HTTP 429 from Maven Central.
# Prefer Google's Central mirror and retain Central for artifacts missing there.
repositories = plugins + "dependencyResolutionManagement {" + dependencies
settings.write_text(repositories.replace("    mavenCentral()",
    "    maven { url 'https://maven-central.storage-download.googleapis.com/maven2/' }\n    mavenCentral()"))
