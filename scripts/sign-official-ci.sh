#!/data/data/com.termux/files/usr/bin/bash
# Sign the already-built official release. No Gradle rebuild; no key transfer.
set -euo pipefail
umask 077
RUN="${1:?Usage: bash sign-official-ci.sh APPCORE_RUN_ID}"
[[ "$RUN" =~ ^[0-9]+$ ]]
KEY="$HOME/.hatchtracker-signing/hatchtracker-release.p12"
test -s "$KEY" || { echo "Original HatchTracker key not found; do not generate a replacement."; exit 1; }
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
SIGNER="$(command -v apksigner || true)"
if [[ -z "$SIGNER" && -n "$SDK" ]]; then
 SIGNER="$(find "$SDK/build-tools" -type f -name apksigner | sort -V | tail -1)"
fi
test -n "$SIGNER" && test -x "$SIGNER"
command -v gh >/dev/null
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
gh run view "$RUN" -R drkarimelshenawy/AppCore --json name,conclusion,headBranch --jq '.name+"|"+.conclusion+"|"+.headBranch' | grep -Fx 'HatchTracker official ONE SHOT closure|success|feat/appcore-command-center'
gh run download "$RUN" -R drkarimelshenawy/AppCore -n HatchTracker-1.0.0-official-unsigned -D "$WORK"
cd "$WORK"
test -s HatchTracker-1.0.0-aligned-unsigned.apk
sha256sum -c BUILD-SHA256SUMS
grep -F "package: name='com.hatchtracker.app' versionCode='1' versionName='1.0.0'" badging.txt
grep -Fx 'release:1.0.0:1:com.hatchtracker.app:appcore=true:accounts=true' BUILD-CONTRACT.txt
"$SIGNER" sign --ks "$KEY" --ks-key-alias hatchtracker --out "$WORK/signed.apk" "$WORK/HatchTracker-1.0.0-aligned-unsigned.apk"
"$SIGNER" verify --verbose --print-certs "$WORK/signed.apk" > "$WORK/signer.txt"
grep -Fx 'Signer #1 certificate SHA-256 digest: cb4fb170917ad565b33be0ebda9f7f97e2c21e59745739eba86253f6eff91c84' "$WORK/signer.txt"
grep -Fx 'Signer #1 certificate SHA-1 digest: ad11b9fc631a81cf95695aa8e6453876c7132060' "$WORK/signer.txt"
grep -Fx 'Verified using v2 scheme (APK Signature Scheme v2): true' "$WORK/signer.txt"
OUT="$HOME/storage/downloads/HatchTracker-1.0.0-official-$RUN"
test ! -e "$OUT" || { echo "Output already exists; inspect it first."; exit 1; }
mkdir "$OUT"
cp "$WORK/signed.apk" "$OUT/HatchTracker-1.0.0-signed.apk"
cp "$WORK/signer.txt" "$WORK/COMMIT.txt" "$WORK/badging.txt" "$WORK/BUILD-CONTRACT.txt" "$OUT/"
(cd "$OUT" && sha256sum HatchTracker-1.0.0-signed.apk > SHA256SUMS && sha256sum -c SHA256SUMS)
printf 'Signed official APK: %s\n' "$OUT/HatchTracker-1.0.0-signed.apk"
echo 'Test this exact APK on the actual device before distribution. No installation or publication performed.'
