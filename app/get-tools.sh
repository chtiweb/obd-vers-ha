#!/bin/bash
# Télécharge les outils de compilation dans /tmp/tools (pas besoin d'Android Studio).
set -e
T=${TOOLS:-/tmp/tools}; mkdir -p $T; cd $T
curl -fsSL -o android.jar https://raw.githubusercontent.com/Sable/android-platforms/master/android-34/android.jar
curl -fsSL -o dx.jar https://repo1.maven.org/maven2/com/jakewharton/android/repackaged/dalvik-dx/16.0.1/dalvik-dx-16.0.1.jar
curl -fsSL -o apksig.jar https://repo1.maven.org/maven2/com/android/tools/build/apksig/2.3.0/apksig-2.3.0.jar
curl -fsSL -o apktool.jar https://github.com/iBotPeaches/Apktool/releases/download/v2.10.0/apktool_2.10.0.jar
unzip -o -q -j apktool.jar prebuilt/linux/aapt2_64 -d . && chmod +x aapt2_64
ls -la $T
