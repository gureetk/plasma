#!/usr/bin/env bash
# Makes other/other.apk: an app with nothing in it but a screen, to open over Plasma from its Apps row.
set -e
tools=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)
android=$(ls "$ANDROID_HOME"/platforms/*/android.jar | sort -V | tail -1)
mkdir -p other
cat > other/AndroidManifest.xml <<'XML'
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="ca.gureet.other" android:versionCode="1" android:versionName="1">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="34" />
  <uses-feature android:name="android.software.leanback" android:required="false" />
  <uses-feature android:name="android.hardware.touchscreen" android:required="false" />
  <application android:label="Another App" android:hasCode="false">
    <activity android:name="android.app.Activity" android:exported="true">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
        <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
      </intent-filter>
    </activity>
  </application>
</manifest>
XML
"$tools"aapt2 link -o other/bare.apk --manifest other/AndroidManifest.xml -I "$android"
"$tools"zipalign -f 4 other/bare.apk other/other.apk
keytool -genkeypair -keystore other/key.jks -storepass android -keypass android -alias other -keyalg RSA -validity 30 -dname CN=other 2> /dev/null
"$tools"apksigner sign --ks other/key.jks --ks-pass pass:android other/other.apk
ls -la other/other.apk
