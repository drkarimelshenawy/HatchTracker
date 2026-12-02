#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
umask 077
KEY_DIR="$HOME/.hatchtracker-signing"
KEY="$KEY_DIR/hatchtracker-release.p12"
mkdir -p "$KEY_DIR"
command -v keytool >/dev/null
if [[ -e "$KEY" ]]; then
  echo "Existing key retained: $KEY"
else
  echo "Choose and safely retain a strong password. Never share it in chat or commit the key."
  keytool -genkeypair -storetype PKCS12 -keystore "$KEY" -alias hatchtracker -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=HatchTracker"
fi
keytool -exportcert -keystore "$KEY" -alias hatchtracker -file "$KEY_DIR/signer.der"
sha256sum "$KEY_DIR/signer.der" | awk '{print $1}' > "$KEY_DIR/signer.sha256"
echo "Certificate SHA256:"
cat "$KEY_DIR/signer.sha256"
echo "Keep an encrypted offline backup of the key and password. This script does not publish or sign an APK."
