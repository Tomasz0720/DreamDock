#!/bin/sh
# Builds the APK without Gradle. Needs: aapt, aidl, dx (dalvik-exchange), zipalign, apksigner, a JDK, and ANDROID_JAR (API 34).
set -e
cd "$(dirname "$0")"; B=build/manual; rm -rf $B; mkdir -p $B/gen $B/cls
S=app/src/main
sed 's/<manifest /<manifest package="com.dreamdock" android:versionCode="9" android:versionName="2.7" /' $S/AndroidManifest.xml > $B/AndroidManifest.xml
aapt package -f -m --min-sdk-version 26 --target-sdk-version 34 -M $B/AndroidManifest.xml -S $S/res -I "$ANDROID_JAR" -J $B/gen -F $B/raw.apk
echo 'parcelable android.view.Surface; parcelable android.content.Intent; parcelable android.os.Bundle; parcelable android.os.ParcelFileDescriptor;' | tr ';' '\n' | sed 's/^ *//;/^$/d;s/$/;/' > $B/framework.aidl
for f in $(find $S/aidl -name '*.aidl'); do aidl -p$B/framework.aidl -I$S/aidl -o$B/gen "$f"; done
javac -nowarn -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d $B/cls $(find $S/java $B/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=$B/classes.dex $B/cls
(cd $B && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 $B/raw.apk $B/aligned.apk
apksigner sign --ks dreamdock.keystore --ks-pass pass:dreamdock --out DreamDock.apk $B/aligned.apk
apksigner verify --min-sdk-version 26 --verbose DreamDock.apk | head -4
