#!/bin/bash
# V emulátore: nainštaluje, spustí, ťukne na Káva a na Displej, uloží obrázky a chyby
cd "$(dirname "$0")"; S=out/skuska; mkdir -p $S; P=sk.dzairo.kavovar
adb shell settings put global hide_error_dialogs 1; adb shell am force-stop com.google.android.apps.nexuslauncher; adb install -r out/Kavovar.apk; adb logcat -c; adb shell am start -W -n $P/.Hlavna; sleep 12; adb exec-out screencap -p > $S/1.png
adb shell wm size; adb shell wm density
tuk() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull -q /sdcard/u.xml $S/u.xml; python3 - "$1" <<'Q'
import re,sys,subprocess
s=open('out/skuska/u.xml',encoding='utf8').read(); m=re.search(r'(?:text|content-desc)="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%sys.argv[1],s)
print(sys.argv[1],bool(m)); 
if m: a=list(map(int,m.groups())); subprocess.run(['adb','shell','input','tap',str((a[0]+a[2])//2),str((a[1]+a[3])//2)])
Q
}
tuk "Nič" ; sleep 3; tuk "Káva"; sleep 5; adb exec-out screencap -p > $S/2.png; adb shell dumpsys audio | grep -i "state:started\|AudioTrack" | head -20 > $S/zvuk.txt; adb shell dumpsys media.audio_flinger | grep -i "active tracks\|Tracks of which" | head >> $S/zvuk.txt
adb shell input tap 880 2046; sleep 1; adb shell input tap 979 212; sleep 2; adb shell input keyevent BACK; sleep 1; adb exec-out screencap -p > $S/2c.png
adb shell input tap 786 364; sleep 5; adb exec-out screencap -p > $S/3.png; adb shell input tap 539 2159; for i in $(seq 40); do adb emu sensor set acceleration $((RANDOM%6-3)):$((RANDOM%6)):9.8 >/dev/null; done; adb exec-out screencap -p > $S/4.png; adb shell input tap 539 2159; sleep 3; adb exec-out screencap -p > $S/5.png
adb shell "ls -l /sdcard/Download; head -5 /sdcard/Download/Kavovy*; wc -l /sdcard/Download/Kavovy*" > $S/subor.txt; adb shell input tap 539 2332; sleep 5; adb exec-out screencap -p > $S/6.png; adb shell input keyevent BACK; sleep 2
adb shell input tap 293 364; sleep 2; adb exec-out screencap -p > $S/7.png; adb shell pm grant $P android.permission.BLUETOOTH_SCAN; adb shell pm grant $P android.permission.BLUETOOTH_CONNECT; adb shell pm grant $P android.permission.BLUETOOTH_ADVERTISE
adb shell am start -n $P/.Hlavna; sleep 8; tuk "Pripojiť displej cez Bluetooth"; sleep 4; sleep 11; adb exec-out screencap -p > $S/8.png
adb logcat -d | grep -E "AndroidRuntime|chromium|sk.dzairo" | tail -60 > $S/log.txt; adb shell pidof $P > $S/bezi.txt; cat $S/zvuk.txt $S/bezi.txt $S/subor.txt; tail -20 $S/log.txt; true
