"""Build a code-free arm64 configuration split from the release dependency graph."""
from pathlib import Path
import hashlib
import os
import subprocess
import sys
import tempfile
import zipfile

tools, platform, output, assets, package, code, *aars = sys.argv[1:]
output = Path(output)
assets = Path(assets)
split, digest = {
    "sidekick-engine.apk": ("config.litert", "engine.sha256"),
    "sidekick-video.apk": ("config.webrtc", "video.sha256"),
}[output.name]
output.parent.mkdir(parents=True, exist_ok=True)
assets.mkdir(parents=True, exist_ok=True)
manifest = f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
 package="{package}" android:versionCode="{int(code)}" split="{split}">
 <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="37"/>
 <application android:hasCode="false" android:extractNativeLibs="false"/>
</manifest>'''
required = {"libLiteRt.so", "libLiteRtClGlAccelerator.so", "liblitert_jni.so", "liblitertlm_jni.so"}
if split == "config.webrtc":
    required = {"libjingle_peerconnection_so.so"}
with tempfile.TemporaryDirectory(dir="/tmp", prefix="oms-engine-") as tmp:
    def run(tool, *args, passwords=None):
        subprocess.run([Path(tools) / tool, *args], cwd=tmp, check=True, input=passwords)

    Path(tmp, "AndroidManifest.xml").write_text(manifest)
    run("aapt2", "link", "-I", platform, "--manifest", "AndroidManifest.xml", "-o", "raw.apk")
    with zipfile.ZipFile(Path(tmp, "raw.apk"), "a") as apk:
        for aar in sorted(aars):
            with zipfile.ZipFile(aar) as dep:
                for path in dep.namelist():
                    name = Path(path).name
                    if path == "jni/arm64-v8a/" + name and name in required:
                        apk.writestr(zipfile.ZipInfo("lib/arm64-v8a/" + name), dep.read(path))
                        required.remove(name)
    if required:
        raise SystemExit(f"缺少引擎库 {sorted(required)}")
    run("zipalign", "-P", "16", "-f", "4", "raw.apk", "aligned.apk")
    run("apksigner", "sign", "--ks", os.environ["ENGINE_STORE"],
        "--ks-key-alias", os.environ["ENGINE_ALIAS"], "--ks-pass", "stdin",
        "--key-pass", "stdin", "--v4-signing-enabled", "false",
        "--out", str(output), "aligned.apk", passwords=sys.stdin.buffer.read())
    run("apksigner", "verify", str(output))
    run("zipalign", "-c", "-P", "16", "4", str(output))
(assets / digest).write_text(hashlib.sha256(output.read_bytes()).hexdigest())
