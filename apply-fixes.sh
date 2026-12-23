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

# Fill missing covers and artists (the app's own automatic lookup was switched off)
python3 - <<'PY'
p = 'www/index.html'
s = open(p, encoding='utf-8').read()
new = """async function fillMissing(manual){if(netBusy){netAgain=true;return false}netBusy=true;let n=0,offline=false;
 try{do{netAgain=false;for(let i=BUILT;i<T.length;i++){const t=T[i];
  const noArtist=!t.artist||t.artist==="Unknown artist",noCover=!(t.sw>0)&&t.cov!=="net"&&t.cov!=="file";
  if(!t.file||!(noArtist||noCover)||(!manual&&t.cov==="tried"))continue;
  const r=await findCover(t.title,noArtist?"":t.artist);if(r===undefined){offline=true;break}
  if(r&&noArtist&&r.artist)t.artist=String(r.artist).slice(0,80);
  let got=false;if(r&&noCover){const pic=await netPic(r.url);if(pic){try{applyArt(t,i,makeArt(pic.im));t.cov="net";t.sw=pic.w;got=true}catch(e){}}}
  if(!got&&noCover)t.cov="tried";
  await persist(i);if(r)n++;renderList();if(shown===i)paint();await sleep(500)}}while(netAgain&&!offline)}
 finally{netBusy=false}
 if(n)toast("Updated "+cn(n,"song"));renderSettings();return !offline}
 async function runNet(manual){return fillMissing(manual);"""
head = 'async function runNet(manual){return true;'
pick = 'if(ok&&cfg.netcov&&!quiet&&fresh.length<=8)runPick(fresh)'
assert s.count(head) == 1 and s.count(pick) == 1, 'index.html changed'
s = s.replace(head, new).replace(pick, 'if(ok&&cfg.netcov)runNet(false)')
open(p, 'w', encoding='utf-8').write(s)
PY
