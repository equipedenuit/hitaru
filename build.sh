#!/usr/bin/env bash
# Builds the app with the Android SDK tools only (no Gradle).
#   ./build.sh [eink]                      build/Hitaru.apk or build/Hitaru-E-ink.apk (E-ink mode on)
#   PERSONAL=1 ./build.sh [eink]           the same with your own addresses and sync code: do not share it
# For a personal build, server-url holds the address of Mimizuku, and hub-addresses the ones of the hub.
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"
export JAVA_HOME="${JAVA_HOME:-$HOME/Android/jdk}"; export PATH="$JAVA_HOME/bin:$PATH"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"; TOOLS="$SDK/build-tools/36.0.0"; JAR="$SDK/platforms/android-36/android.jar"
KEYS="$HOME/.local/share/hitaru-build"   # keep it: an update must be signed with the same key
VERSION_CODE=7; VERSION_NAME=1.6

OUT=Hitaru; EINK=false
if [[ "${1:-}" == eink ]]; then OUT=Hitaru-E-ink; EINK=true; fi
if [[ -n "${PERSONAL:-}" ]]; then OUT="$OUT-personal"; fi
W="build/work-$OUT"; rm -rf "$W"; mkdir -p "$W/gen" "$W/classes" "$W/over/values" "$KEYS"
if [[ ! -f "$KEYS/hitaru.keystore" ]]; then
  (umask 077; head -c 24 /dev/urandom | base64 | tr -d '/+=' > "$KEYS/password"
   keytool -genkeypair -keystore "$KEYS/hitaru.keystore" -storepass:file "$KEYS/password" -alias hitaru \
     -keyalg RSA -keysize 3072 -validity 20000 -dname "CN=Hitaru" 2>/dev/null)
fi
SERVER=""; HUB=""; CODE=""
if [[ -n "${PERSONAL:-}" ]]; then
  if [[ "$EINK" == false && -f server-url ]]; then SERVER="$(cat server-url)"; fi
  if [[ -f hub-addresses ]]; then HUB="$(cat hub-addresses)"; fi
  if [[ -f ~/.local/share/hitaru/code ]]; then CODE="$(head -1 ~/.local/share/hitaru/code)"; fi
fi
cat > "$W/over/values/values.xml" <<X
<resources>
    <bool name="eink_default">$EINK</bool>
    <string name="server_default" translatable="false">$SERVER</string>
    <string name="hub_addresses" translatable="false">$HUB</string>
    <string name="hub_code" translatable="false">$CODE</string>
</resources>
X
"$TOOLS/aapt2" compile --dir res -o "$W/res.zip"
"$TOOLS/aapt2" compile --dir "$W/over" -o "$W/over.zip"
"$TOOLS/aapt2" link -o "$W/base.apk" -I "$JAR" --manifest AndroidManifest.xml --java "$W/gen" -A assets \
  --min-sdk-version 26 --target-sdk-version 36 --version-code $VERSION_CODE --version-name $VERSION_NAME \
  --auto-add-overlay "$W/res.zip" -R "$W/over.zip"
javac -nowarn -Xlint:-options --release 17 -cp "$JAR" -d "$W/classes" $(find src "$W/gen" -name '*.java')
"$TOOLS/d8" --release --min-api 26 --lib "$JAR" --output "$W" $(find "$W/classes" -name '*.class')
jar --update --no-manifest --file "$W/base.apk" -C "$W" classes.dex
"$TOOLS/zipalign" -f 4 "$W/base.apk" "$W/aligned.apk"
"$TOOLS/apksigner" sign --ks "$KEYS/hitaru.keystore" --ks-pass "file:$KEYS/password" --out "build/$OUT.apk" "$W/aligned.apk"
rm -rf "$W" "build/$OUT.apk.idsig"
ls -l "build/$OUT.apk"
