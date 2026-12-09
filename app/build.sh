#!/bin/bash
# Compile l'APK. Usage : bash get-tools.sh puis KS=ma-cle.p12 KSPASS=motdepasse bash build.sh
# Outils dans /tmp/tools (voir get-tools.sh) :
# dx.jar (Maven com.jakewharton.android.repackaged:dalvik-dx 16.0.1), apksig.jar (Maven apksig 2.3.0)
set -e
T=${TOOLS:-/tmp/tools}; P=$(cd "$(dirname "$0")" && pwd); O=/tmp/obdbuild/out
VC=21; VN=3.0
rm -rf $O && mkdir -p $O/classes $O/dex $O/gen $O/signer
$T/aapt2_64 compile --dir $P/res -o $O/res.zip
$T/aapt2_64 link -o $O/base.apk -I $T/android.jar --manifest $P/AndroidManifest.xml --java $O/gen \
  --min-sdk-version 26 --target-sdk-version 34 --version-code $VC --version-name $VN $O/res.zip
javac -encoding UTF-8 --release 8 -Xlint:-options -cp $T/android.jar -d $O/classes $(find $P/src $O/gen -name '*.java') 2>&1 | grep -v "^Picked up" || true
ls $O/classes/fr/obdversha/MainActivity.class >/dev/null
java -cp $T/dx.jar com.android.dx.command.Main --dex --min-sdk-version=26 --output=$O/dex/classes.dex $O/classes 2>&1 | grep -v "^Picked up" || true
cp $O/base.apk $O/unsigned.apk
(cd $O/dex && zip -q ../unsigned.apk classes.dex)
javac -encoding UTF-8 -cp $T/apksig.jar -d $O/signer $P/Sign.java 2>&1 | grep -v "^Picked up" || true
java --add-exports java.base/sun.security.x509=ALL-UNNAMED --add-exports java.base/sun.security.pkcs=ALL-UNNAMED --add-exports java.base/sun.security.util=ALL-UNNAMED -cp $O/signer:$T/apksig.jar Sign $O/unsigned.apk $O/obd-vers-ha.apk "$KS" "$KSPASS" 2>&1 | grep -v "^Picked up"
ls -la $O/obd-vers-ha.apk
