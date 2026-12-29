#!/bin/bash
# Runs on GitHub's virtual phone. Writes screenshots and a log to $1
set -uo pipefail
O=$1 P=salah.alhabib
mkdir -p "$O"; exec > >(tee "$O/log.txt") 2>&1
adb root; sleep 4; adb wait-for-device
adb shell settings put global auto_time 0; adb shell settings put global auto_time_zone 0
adb shell setprop persist.sys.timezone Europe/London
adb shell settings put global window_animation_scale 0; adb shell settings put system screen_off_timeout 1800000
settime() { adb shell "date $1" >/dev/null; sleep 2; } # MMDDhhmmYYYY.ss
shot() { adb exec-out screencap -p > "$O/$1.png"; }
settime 122914302026.00
adb install -r "$2" && adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb logcat -c
A="120x90,165x165,350x165" B="140x135,350x345" C="130x130,290x125,290x260" D="250x120,290x325"
n=0
for t in "2026-12-29 870" "2026-12-29 180" "2026-12-29 430" "2026-12-29 600" "2026-12-29 1130" "2026-12-25 740" "2026-12-31 1200" "2027-01-05 720"; do
  set -- $t; n=$((n + 1))
  for s in A B C D; do
    adb shell am start -W -S -n $P/.Preview --es day "$1" --ei min "$2" --es sizes "${!s}" >/dev/null; sleep 2; shot "p$n$s"
  done
done
echo "== real widgets through the system"
adb shell appwidget grantbind --package $P --user 0
adb shell am start -W -S -n $P/.Preview --ez host true >/dev/null; sleep 6; shot host
echo "== app"
adb shell am start -W -S -n $P/.Main >/dev/null; sleep 6; shot app
adb shell input keyevent 82; sleep 2; shot menu; adb shell input keyevent 4; sleep 1
adb shell input tap 842 202; sleep 2; shot add; adb shell input tap 400 1200; sleep 3; shot pin; adb shell input keyevent 4
adb logcat -d -s PREVIEW:V alhabib:V AndroidRuntime:E
echo "== next alarm"; adb shell dumpsys alarm | grep -A3 "$P" | head -8
echo "== alert at Asr"
settime 123010002026.00; adb shell input keyevent 3; ASR=$(python3 -c "import json;m=json.load(open('times.json'))['days']['2026-12-30'][5];print('%02d%02d'%((m-1)//60,(m-1)%60))")
settime 1230${ASR}2026.40; adb shell date; sleep 35; adb shell date
adb shell dumpsys notification --noredact | grep -E "android.title=|android.text=" | grep -iE "begun|jamaat" | head -4
adb shell cmd statusbar expand-notifications; sleep 2; shot alert; adb shell cmd statusbar collapse
echo "== adhaan at Maghrib"
python3 - <<'P'
import wave,math,struct
w=wave.open('/tmp/a.wav','w');w.setnchannels(1);w.setsampwidth(2);w.setframerate(8000)
w.writeframes(b''.join(struct.pack('<h',int(8000*math.sin(i/3))) for i in range(8000*40)));w.close()
P
adb push /tmp/a.wav /data/local/tmp/a.wav >/dev/null
U=$(adb shell stat -c %u /data/data/$P); adb shell "run-as $P sh -c 'cat > files/adhaan' < /data/local/tmp/a.wav; run-as $P ls -l files; cmd audio get-ringer-mode"
adb shell cmd audio set-ringer-mode NORMAL 2>/dev/null; adb logcat -c
MAG=$(python3 -c "import json;m=json.load(open('times.json'))['days']['2026-12-30'][7];print('%02d%02d'%((m-1)//60,(m-1)%60))")
settime 1230${MAG}2026.40; sleep 32
adb shell dumpsys activity services $P | grep -E "ServiceRecord|isForeground" | head -4
adb shell dumpsys audio | grep -iE "u/pid:$U|USAGE_NOTIFICATION_RINGTONE" | grep -i "state:started" | head -3
adb shell cmd statusbar expand-notifications; sleep 2; shot adhaan; adb shell cmd statusbar collapse
sleep 40; adb logcat -d -s alhabib:V; echo "still playing (expect none):"; adb shell dumpsys activity services $P | grep -c "ServiceRecord.*Adhaan"
echo "== after a restart, the alarm is set again"
adb reboot; adb wait-for-device; for i in $(seq 40); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done; sleep 25
adb shell dumpsys alarm | grep -c "$P/.Clock"
adb logcat -d -s AndroidRuntime:E | grep -A8 "$P" | head -20
echo "== done"
