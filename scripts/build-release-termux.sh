#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/.."
KEY="$HOME/.hatchtracker-signing/hatchtracker-release.p12"
CERT="$HOME/.hatchtracker-signing/signer.sha256"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
test -f "$KEY" && test -f "$CERT"
test -d "$SDK/platforms/android-35"
for asset in ka_light ka_dark hatch_logo_light hatch_logo_dark hatch_icon_light hatch_icon_dark; do
  test -s "app/src/main/res/drawable-nodpi/$asset.png" || { echo "Missing official brand asset: $asset"; exit 1; }
done
test -f app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml
export ANDROID_HOME="$SDK" ANDROID_SDK_ROOT="$SDK"
# ONE SHOT: the official release must never silently become a local-only APK.
# Preserve the existing Gradle property names for compatibility.
if [[ "${HATCH_APPCORE_PILOT:-1}" != "1" || "${HATCH_ACCOUNTS_REGISTRY:-1}" != "1" ]]; then
  echo "Official HatchTracker release requires AppCore and Registered Accounts enabled." >&2
  exit 1
fi
test -s app/google-services.json || { echo "Official HatchTracker Firebase config required at app/google-services.json" >&2; exit 1; }
PILOT=(-PhatchtrackerAppCorePilot=true -PhatchtrackerAccountsRegistry=true)
gradle --no-daemon "${PILOT[@]}" -Pandroid.aapt2FromMavenOverride="$(command -v aapt2)" :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
APK="app/build/outputs/apk/release/app-release-unsigned.apk"
TOOLS="$(dirname "$(find "$SDK/build-tools" -type f -name apksigner | sort -V | tail -1)")"
OUT="$HOME/storage/downloads"
test -d "$OUT"; test -s "$APK"
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
"$TOOLS/zipalign" -f -p 4 "$APK" "$WORK/aligned.apk"
"$TOOLS/apksigner" sign --ks "$KEY" --ks-key-alias hatchtracker --out "$WORK/signed.apk" "$WORK/aligned.apk"
"$TOOLS/apksigner" verify --verbose --print-certs "$WORK/signed.apk" > "$WORK/signer.txt"
ACTUAL="$(sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$WORK/signer.txt" | head -1)"
EXPECTED="$(tr -d '\r\n' < "$CERT")"
test -n "$ACTUAL" && test "$ACTUAL" = "$EXPECTED"
# Pin both approved fingerprints; a replacement key with a modified local receipt must fail.
test "$ACTUAL" = "cb4fb170917ad565b33be0ebda9f7f97e2c21e59745739eba86253f6eff91c84"
SHA1="$(sed -n 's/^Signer #1 certificate SHA-1 digest: //p' "$WORK/signer.txt" | head -1)"
test "$SHA1" = "ad11b9fc631a81cf95695aa8e6453876c7132060"
BADGING="$("$TOOLS/aapt" dump badging "$WORK/signed.apk")"
grep -F "package: name='com.hatchtracker.app' versionCode='1' versionName='1.0.0'" <<< "$BADGING"
"$TOOLS/zipalign" -c -p 4 "$WORK/signed.apk"
git rev-parse HEAD > "$WORK/source-commit.txt"
cp "$WORK/signed.apk" "$OUT/HatchTracker-1.0.0-signed.apk"
cp "$WORK/signer.txt" "$OUT/HatchTracker-1.0.0-signer.txt"
(cd "$OUT" && sha256sum HatchTracker-1.0.0-signed.apk > HatchTracker-1.0.0.sha256)
cp "$WORK/source-commit.txt" "$OUT/HatchTracker-1.0.0-source-commit.txt"
echo "Official connected HatchTracker 1.0.0 APK prepared locally."
echo "Use this same signed APK for device acceptance. Do not distribute until privacy policy, live AppCore rules and acceptance are verified."
