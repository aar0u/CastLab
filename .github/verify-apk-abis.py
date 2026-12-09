from pathlib import Path
from zipfile import ZipFile

apk_dir = Path("android/app/build/outputs/apk/release")
expected = {
    "app-arm64-v8a-release.apk": "arm64-v8a",
    "app-armeabi-v7a-release.apk": "armeabi-v7a",
}
apks = {path.name: path for path in apk_dir.glob("*.apk")}
if apks.keys() != expected.keys():
    raise SystemExit(f"Unexpected APKs: {sorted(apks)}")

for name, abi in expected.items():
    with ZipFile(apks[name]) as apk:
        abis = {
            parts[1]
            for entry in apk.namelist()
            if (parts := entry.split("/"))[0] == "lib" and len(parts) >= 3
        }
    if abis != {abi}:
        raise SystemExit(f"{name}: expected {abi}, found {sorted(abis)}")
    print(f"{name}: {abi}")
