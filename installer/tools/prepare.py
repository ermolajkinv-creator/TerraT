"""Use the published LSPatch CLI as an Android library. Never package upstream signing keys."""
import hashlib
import pathlib
import sys
import urllib.request
import zipfile

URL = "https://github.com/LSPosed/LSPatch/releases/download/v0.6/jar-v0.6-398-release.jar"
EXPECTED = "c179d884cb5dda151d6066320a2cf3658b4c15160306a0af2bd4c71faf6c3540"
root = pathlib.Path(sys.argv[1])
root.mkdir(parents=True, exist_ok=True)
source = root / "lspatch-398.jar"
if not source.is_file() or hashlib.sha256(source.read_bytes()).hexdigest() != EXPECTED:
    with urllib.request.urlopen(URL, timeout=100) as response:
        payload = response.read(12 * 1024 * 1024)
    if hashlib.sha256(payload).hexdigest() != EXPECTED:
        raise ValueError("Unexpected LSPatch 398 archive digest")
    source.write_bytes(payload)

with zipfile.ZipFile(source) as src, zipfile.ZipFile(root / "engine.jar", "w", zipfile.ZIP_DEFLATED) as lib:
    for name in src.namelist():
        if name.endswith("/") or ".." in name or name.startswith("/"):
            continue
        if name.startswith("assets/lspatch/") or name == "assets/public.xml":
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(src.read(name))
        elif name.endswith(".class") or name.startswith("META-INF/services/") or name.endswith(".properties"):
            lib.writestr(name, src.read(name))
