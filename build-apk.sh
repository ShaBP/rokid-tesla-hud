#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "$(dirname "$0")"
base="${TESLA_HUD_TOOLROOT:-$PWD/../remember-app}"; sdk="$base/sdk/android-15"; jar="$base/sdk/android-35/android.jar"
mkdir -p build/{classes,dex,apk/lib/arm64-v8a} out private deps/gopath
export GOMODCACHE="$PWD/deps/mod" GOPATH="$PWD/deps/gopath" GOCACHE="$PWD/deps/cache" GOTOOLCHAIN=local
go="$PWD/deps/go/bin/go"
(
 cd core; if [ ! -s go.sum ]; then cp ../deps/vehicle-command/go.sum go.sum; fi
 "$go" mod tidy
 "$go" test -race .
 GOOS=android GOARCH=arm64 CGO_ENABLED=0 "$go" build -buildvcs=false -trimpath -ldflags='-s -w' -o ../build/apk/lib/arm64-v8a/libteslahud.so .
)
java -jar "$base/deps/ecj.jar" -1.8 -nowarn -proc:none -encoding UTF-8 -classpath "$jar:deps/zxing.jar" -d build/classes $(find src -name '*.java')
java -jar "$base/deps/ecj.jar" -1.8 -nowarn -proc:none -classpath build/classes -d build/tests tests/*.java
java -cp build/classes:build/tests dev.shabp.teslahud.FrameSpec
java -cp build/classes:build/tests dev.shabp.teslahud.BeaconSpec
java -cp build/classes:build/tests dev.shabp.teslahud.MenuSpec
java -cp build/classes:build/tests dev.shabp.teslahud.BatterySpec
"$sdk/d8" --release --min-api 26 --lib "$jar" --output build/dex deps/zxing.jar $(find build/classes -name '*.class')
"$sdk/aapt2" compile --dir res -o build/resources.zip
"$sdk/aapt2" link -I "$jar" --manifest AndroidManifest.xml -A assets -o build/base.apk build/resources.zip
cp build/base.apk build/unsigned.apk
cp build/dex/classes*.dex build/apk/
(cd build/apk; zip -q -r ../unsigned.apk classes*.dex lib)
"$sdk/zipalign" -f 4 build/unsigned.apk build/aligned.apk
if [ ! -s private/key.p12 ]; then
  openssl rand -hex 20 > private/pass
  keytool -genkeypair -alias tesla-rokid -keyalg EC -groupname secp256r1 -validity 10000 -dname "CN=ShaBP Labs Tesla HUD Test" -storetype PKCS12 -keystore private/key.p12 -storepass:file private/pass
fi
"$sdk/apksigner" sign --ks private/key.p12 --ks-key-alias tesla-rokid --ks-pass file:private/pass --out out/Tesla-HUD-Rokid-v0.1.5.apk build/aligned.apk
"$sdk/apksigner" verify --verbose --print-certs out/Tesla-HUD-Rokid-v0.1.5.apk
"$sdk/zipalign" -c 4 out/Tesla-HUD-Rokid-v0.1.5.apk
"$sdk/aapt" dump badging out/Tesla-HUD-Rokid-v0.1.5.apk | grep -E '^package:|^sdkVersion|^targetSdkVersion|^uses-permission|^native-code|^launchable-activity'
sha256sum out/Tesla-HUD-Rokid-v0.1.5.apk
