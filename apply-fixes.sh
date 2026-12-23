#!/usr/bin/env bash
set -euo pipefail
ROOT="$PWD"
APP=android/app
M=$APP/src/main/AndroidManifest.xml

# Web add-on (Bluetooth details and full backup)
cp miniature-addons.js www/
sed -i '0,/<script/s//<script src="miniature-addons.js"><\/script>\n<script/' www/index.html
grep -q 'miniature-addons.js' www/index.html

# Widget
mkdir -p $APP/src/main/res/layout $APP/src/main/res/xml
cp mini_widget.xml $APP/src/main/res/layout/
cp mini_widget_info.xml $APP/src/main/res/xml/
sed -i 's#</application>#    <receiver android:name=".MiniWidget" android:exported="false">\n            <intent-filter><action android:name="android.appwidget.action.APPWIDGET_UPDATE" /></intent-filter>\n            <meta-data android:name="android.appwidget.provider" android:resource="@xml/mini_widget_info" />\n        </receiver>\n    </application>#' $M

# Same signing key every build, and a higher version number every build
test -f debug.keystore
cat >> $APP/build.gradle <<GRADLE

android {
    defaultConfig { versionCode ${GITHUB_RUN_NUMBER:-1} + 1 }
    signingConfigs {
        debug {
            storeFile file("$ROOT/debug.keystore")
            storePassword "android"
            keyAlias "androiddebugkey"
            keyPassword "android"
        }
    }
}
GRADLE
