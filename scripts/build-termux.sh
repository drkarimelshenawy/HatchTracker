#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK" || ! -d "$SDK/platforms/android-35" ]]; then
  echo "Android SDK platform 35 is required. Set ANDROID_HOME to your existing Termux SDK." >&2; exit 1
fi
command -v java >/dev/null
command -v gradle >/dev/null
command -v aapt2 >/dev/null
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
OUT="$HOME/storage/downloads"
[[ -d "$OUT" ]] || { echo "Run termux-setup-storage first" >&2; exit 1; }
if [[ -n "${HATCH_BRAND_ZIP:-}" ]]; then
  command -v unzip >/dev/null
  TMP="$(mktemp -d)"
  trap 'rm -rf "$TMP"' EXIT
  unzip -q "$HATCH_BRAND_ZIP" -d "$TMP"
  (cd "$TMP" && sha256sum -c SHA256SUMS)
  mkdir -p app/src/main/res/drawable-nodpi
  for asset in ka_light ka_dark hatch_logo_light hatch_logo_dark hatch_icon_light hatch_icon_dark; do
    cp "$TMP/app/src/main/res/drawable-nodpi/$asset.png" "app/src/main/res/drawable-nodpi/$asset.png"
  done
fi
gradle --no-daemon -Pandroid.aapt2FromMavenOverride="$(command -v aapt2)" :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
APK="app/build/outputs/apk/debug/app-debug.apk"
test -s "$APK"
APKSIGNER="$(find "$SDK/build-tools" -type f -name apksigner | sort -V | tail -1)"
test -n "$APKSIGNER"
"$APKSIGNER" verify --verbose --print-certs "$APK" | tee "$OUT/HatchTracker-QA-signer.txt"
cp "$APK" "$OUT/HatchTracker-QA.apk"
(cd "$OUT" && sha256sum HatchTracker-QA.apk > HatchTracker-QA.sha256)
echo "QA build only. Do not distribute as a permanent-signed release."
