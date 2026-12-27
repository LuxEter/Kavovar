#!/bin/bash
# Zostaví android/out/Kavovar-nepodpisany.apk bez Gradle: aapt2, javac, d8. Podpisový kľúč tu zámerne nie je, podpisuje sa mimo GitHubu. Použitie: zostav.sh <číslo verzie>
set -e; cd "$(dirname "$0")"; V=${1:-1}; BT=$(ls -d $ANDROID_HOME/build-tools/3[4-6]* | sort -V | tail -1); PL=$ANDROID_HOME/platforms/android-34/android.jar
rm -rf out; mkdir -p out/assets out/cls; cp ../zvuk.mp3 ../pismo/*.woff2 out/assets/
python3 - <<'P'
import re
s=open('../index.html',encoding='utf8').read(); f=''.join("@font-face{font-family:Barlow;font-weight:%d;src:url(barlow-%s-%d-normal.woff2) format('woff2');unicode-range:%s}\n"%(w,x,w,u) for w in(500,600,700) for x,u in(('latin','U+0000-00FF,U+2000-206F,U+20AC'),('latin-ext','U+0100-02AF,U+1E00-1EFF')))
s,n=re.subn(r'<link href="https://fonts[^>]*>',lambda m:'<style>'+f+'</style>',s); assert n==1; open('out/assets/index.html','w',encoding='utf8').write(s)
P
$BT/aapt2 compile --dir res -o out/res.zip
$BT/aapt2 link -o out/a.apk -I $PL --manifest AndroidManifest.xml -A out/assets --min-sdk-version 26 --target-sdk-version 34 --version-code $V --version-name 1.$V -0 mp3 -0 woff2 out/res.zip
javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options -cp $PL -d out/cls $(find src -name '*.java')
$BT/d8 --release --min-api 26 --lib $PL --output out $(find out/cls -name '*.class')
(cd out && zip -q a.apk classes.dex); $BT/zipalign -f 4 out/a.apk out/b.apk
cp out/b.apk out/Kavovar-nepodpisany.apk
# skúšobný podpis jednorazovým kľúčom, len pre emulátor; na inštaláciu cez doterajšiu aplikáciu sa nehodí
keytool -genkeypair -keystore out/skuska.p12 -storepass skuska -alias s -keyalg RSA -validity 30 -dname CN=skuska 2>/dev/null
$BT/apksigner sign --ks out/skuska.p12 --ks-pass pass:skuska --out out/Kavovar.apk out/b.apk; rm out/skuska.p12; ls -l out/*.apk
