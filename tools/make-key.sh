#!/bin/bash
# Makes the signing key for Google Play. Run it once: bash tools/make-key.sh
# It writes three files to the folder "my-key", which Git ignores. Nothing is sent anywhere.
set -euo pipefail
D="${1:-my-key}"
if [ -e "$D/sunstrip-upload-key.jks" ]; then echo "A key already exists in $D. Nothing was changed."; exit 1; fi
if ! command -v keytool > /dev/null; then echo "Installing Java, one minute..."; sudo apt-get update -qq; sudo apt-get install -y -qq default-jre-headless > /dev/null; fi
umask 077; mkdir -p "$D"
export PASSWORD="$(head -c 400 /dev/urandom | base64 -w 0 | tr -dc 'A-Za-z0-9' | cut -c 1-32)"
[ "${#PASSWORD}" = 32 ]
keytool -genkeypair -keystore "$D/sunstrip-upload-key.jks" -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=AVRV Studios, C=IN" -storepass:env PASSWORD 2> /dev/null
printf '%s' "$PASSWORD" > "$D/UPLOAD_PASSWORD.txt"
base64 -w 0 "$D/sunstrip-upload-key.jks" > "$D/UPLOAD_KEY.txt"
echo "Done. The folder \"$D\" now holds:"
echo "  UPLOAD_KEY.txt           copy into the GitHub secret UPLOAD_KEY"
echo "  UPLOAD_PASSWORD.txt      copy into the GitHub secret UPLOAD_PASSWORD"
echo "  sunstrip-upload-key.jks  download and keep, together with the password"
echo "Never share these files or paste them in a chat."
