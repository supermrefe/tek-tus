#!/bin/bash
# APK'yı Gradle'sız derler: aapt2 → javac → d8 → zipalign → apksigner. İndirme yapmaz.
set -e; export MSYS_NO_PATHCONV=1; cd "$(dirname "$0")"; SDK="$LOCALAPPDATA/Android/Sdk"; [ -d "$SDK" ] || SDK="$USERPROFILE/AppData/Local/Android/Sdk"; BT="$SDK/build-tools/36.1.0"; PLAT="$SDK/platforms/android-36/android.jar"; SURUM="${1:-1.0}"; KOD="${2:-1}"
O=../bin/apk; rm -rf $O; mkdir -p $O/dex $O/sinif $O/gen; "$BT/aapt2.exe" compile --dir res -o $O/res.zip
"$BT/aapt2.exe" link -o $O/ham.apk -I "$PLAT" --manifest AndroidManifest.xml --java $O/gen --min-sdk-version 30 --target-sdk-version 35 --version-code $KOD --version-name $SURUM $O/res.zip
javac -encoding UTF-8 -source 17 -target 17 -Xlint:-options -Xlint:-deprecation -classpath "$PLAT" -d $O/sinif $(find src $O/gen -name '*.java') 2>&1 | grep -v '^Note\|^warning: \[options\]' || true
[ -f $O/sinif/tr/barlas/tektus/Ana.class ] || { echo "javac başarısız"; exit 1; }
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 30 --lib "$PLAT" --output $O/dex $(find $O/sinif -name '*.class'); cp $O/ham.apk $O/d.apk; (cd $O/dex && jar uf ../d.apk classes.dex); "$BT/zipalign.exe" -f 4 $O/d.apk $O/h.apk
# İmza anahtarı git dışında, parolası Windows hesabına bağlı (DPAPI) dosyada; düz metin yok. Silinirse uygulama yeniden kurulur.
mkdir -p ../veri; P=$(powershell -NoProfile -ExecutionPolicy Bypass -File imza-parola.ps1 | tr -d '\r\n'); export TT_PAROLA="$P"; [ -f ../veri/apk-imza.p12 ] || keytool -genkeypair -keystore ../veri/apk-imza.p12 -storetype PKCS12 -storepass:env TT_PAROLA -alias tektus -keyalg EC -groupname secp256r1 -validity 10000 -dname CN=TekTus
mkdir -p ../dagitim; java -jar "$BT/lib/apksigner.jar" sign --ks ../veri/apk-imza.p12 --ks-key-alias tektus --ks-pass env:TT_PAROLA --out ../dagitim/Bilgisayarim-$SURUM.apk $O/h.apk; rm -f ../dagitim/*.idsig; java -jar "$BT/lib/apksigner.jar" verify --min-sdk-version 30 ../dagitim/Bilgisayarim-$SURUM.apk && ls -la ../dagitim
