#!/usr/bin/env bash
# Writes the SHA-256 of a release APK into version.json so the in-app updater can verify the download.
# Usage: scripts/stamp-release.sh path/to/MuCephei-vX.Y.apk
set -euo pipefail
apk="${1:?usage: stamp-release.sh path/to/app.apk}"
[ -f "$apk" ] || { echo "No such file: $apk" >&2; exit 1; }
if command -v sha256sum >/dev/null 2>&1; then sum="$(sha256sum "$apk" | cut -d' ' -f1)"; else sum="$(shasum -a 256 "$apk" | cut -d' ' -f1)"; fi
cd "$(dirname "$0")/.."
python3 - "$sum" <<'PY'
import json, sys
p = "version.json"
d = json.load(open(p, encoding="utf-8"))
d["sha256"] = sys.argv[1]
json.dump(d, open(p, "w", encoding="utf-8"), indent=2, ensure_ascii=False)
open(p, "a").write("\n")
print("version.json sha256 =", sys.argv[1])
PY
