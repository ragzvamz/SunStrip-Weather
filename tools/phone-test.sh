#!/bin/bash
# Installs the app on a virtual Android 16 phone and uses it as a person would,
# with the live weather server. Pictures go to phone/.
set -u
APK=$1; APP=com.avrvstudios.sunstrip.test; mkdir -p phone; FAILED=0
SDK=${ANDROID_HOME:-/usr/local/lib/android/sdk}; export PATH=$SDK/platform-tools:$SDK/emulator:$SDK/cmdline-tools/latest/bin:$PATH
export ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p "$ANDROID_AVD_HOME"
IMAGE="system-images;android-36;google_apis;x86_64"
yes | sdkmanager --install "$IMAGE" emulator platform-tools > /dev/null 2>&1
echo no | avdmanager create avd -n phone -k "$IMAGE" -d pixel_7 --force 2>&1 | tail -3
emulator -list-avds
emulator -avd phone -no-window -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -memory 3072 > emulator.log 2>&1 &
timeout 420 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' || { echo "The virtual phone did not start"; tail -20 emulator.log; exit 1; }
sleep 15
home() { adb shell input keyevent HOME; sleep 2; [ -n "$(stamp)" ] || { adb shell input swipe 950 1100 150 1100 200; sleep 2; }; }
near() { python3 -c "
import sys,datetime as d
f='%d-%b-%y %I:%M %p'; a,b=[d.datetime.strptime(x.strip(),f) for x in sys.argv[1:3]]; print('yes' if abs((b-a).total_seconds())<=int(sys.argv[3]) else '')" "$1" "$(clock)" "$2" 2>/dev/null; }
shot() { adb exec-out screencap -p > "phone/phone-$1.png"; }
ui() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb exec-out cat /sdcard/ui.xml; }
find_text() { ui | python3 -c "
import sys,re
x=sys.stdin.read()
for n in re.findall(r'<node [^>]*>',x):
    t=re.search(r' text=\"([^\"]*)\"',n)[1]; d=re.search(r'content-desc=\"([^\"]*)\"',n)[1]
    if re.search(sys.argv[1],t) or re.search(sys.argv[1],d):
        a=[int(i) for i in re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n).groups()]; print((a[0]+a[2])//2,(a[1]+a[3])//2); break" "$1"; }
tap() { p=$(find_text "$1"); [ -n "$p" ] && adb shell input tap $p && sleep "${2:-2}"; }
check() { if [ -n "$2" ]; then echo "PASS  $1"; else echo "FAIL  $1"; FAILED=1; fi; }

adb root > /dev/null; sleep 3; adb wait-for-device
adb shell settings put global auto_time 0; adb shell settings put global auto_time_zone 0; adb shell cmd alarm set-timezone Asia/Kolkata
stamp() { ui | grep -oE '[0-9]{2}-[A-Z][a-z]{2}-[0-9]{2} [0-9]{1,2}:[0-9]{2} [ap]m' | head -1; }
clock() { adb shell date '+%d-%b-%y_%I:%M_%p' | tr -d '\r' | sed 's/_0/ /;s/_/ /g;s/AM/am/;s/PM/pm/'; }
adb shell settings put system time_12_24 12; adb shell cmd location set-location-enabled true
# First every language, style and size, with this phone's own fonts.
adb install -r app/build/outputs/apk/debug/app-debug.apk | tail -1; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tail -1
adb shell am instrument -w com.avrvstudios.sunstrip.test/androidx.test.runner.AndroidJUnitRunner > languages.txt 2>&1; head -c 9000 languages.txt
check "nothing is cut in any language, style or size" "$(grep -E '^OK' languages.txt)"
adb exec-out run-as com.avrvstudios.sunstrip tar -cf - -C files shots 2>/dev/null | tar -xf - -C phone --strip-components=1 2>/dev/null; ls phone | wc -l
adb uninstall com.avrvstudios.sunstrip.test > /dev/null; adb uninstall com.avrvstudios.sunstrip > /dev/null
adb install -r "$APK" | tail -1
adb emu geo fix 77.5946 12.9716 > /dev/null
adb logcat -c
adb shell am start -W -n $APP/com.avrvstudios.sunstrip.MainActivity | grep -E 'TotalTime|Error'
sleep 4; shot 1-setup; check "setup screen opens" "$(find_text 'Use my location')"
for i in $(seq 60); do adb emu geo fix 77.5946 12.9716 > /dev/null; sleep 1; done &
# Location starts switched off, as on many people's phones.
adb shell cmd location set-location-enabled false; sleep 2; tap '^Close$' 2
tap 'Use my location' 6; shot 2-permission
tap '^(While using the app|WHILE USING THE APP)$' 6; shot 3-switch-on; check "asks to turn location on" "$(find_text '^(Turn on|OK)$')"
tap '^(Turn on|OK)$' 25; shot 3-after-location; check "then finds the place by itself" "$(find_text 'Refresh now')"
if [ -z "$(find_text 'Refresh now')" ]; then echo "NOTE  location was not found on the virtual phone, so a city is chosen"; tap '^Bengaluru$' 12; fi
shot 4-page; check "live weather arrives" "$(find_text 'Updated [0-9]{2}-')"; ui | grep -oE 'text="[^"]{2,}"' | head -40
adb shell cmd location set-location-enabled false; sleep 4
tap '^Close$' 2 # Android's own warning that location is off
for i in $(seq 9); do [ -n "$(find_text 'Add the widget')" ] && break; adb shell input swipe 540 1700 540 900 400; sleep 1; done
shot 4b-settings; tap 'Add the widget' 6; shot 5-add; ui | grep -oE 'text="[^"]{2,}"' | tail -8; tap '^(Add to home screen|Add automatically|Add|ADD.*)$' 4
adb shell input keyevent HOME; sleep 5; shot 6-home; check "widget is on the Home screen" "$(find_text '[0-9]°C$')"
BEFORE=$(adb shell run-as $APP true 2>/dev/null; adb shell dumpsys alarm | grep -c "$APP")
check "backup alarm is set" "$([ "$BEFORE" -gt 0 ] && echo yes)"
check "scheduled work is set" "$(adb shell dumpsys jobscheduler | grep -m1 "$APP/androidx.work")"
sleep 5; tap '[0-9]°C$' 8; shot 7-tapped; check "a tap opens the page" "$(find_text 'Refresh now')"
for i in $(seq 14); do [ -n "$(find_text 'Widget tap · Updated')" ] && break; adb shell input swipe 540 1700 540 700 300; sleep 1; done; shot 8-history; check "the tap refreshed, with location off" "$(find_text 'Widget tap · Updated')"
# A part of a city can be chosen, first through the city and then by searching for it.
open_place() { tap '[0-9]°C$' 5; for i in $(seq 9); do [ -n "$(find_text '^Change$')" ] && break; adb shell input swipe 540 1700 540 900 300; sleep 1; done; tap '^Change$' 3; }
home; open_place; tap 'Bengaluru' 5; shot 14-areas; check "a city offers its areas" "$(find_text 'Which part of Bengaluru')"
tap 'Search for an area' 2; adb shell input text Whitefield; sleep 4; shot 15-area-search; p=$(ui | python3 -c "
import sys,re
b=[re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n).groups() for n in re.findall(r'<node [^>]*>',sys.stdin.read()) if 'text=\"Whitefield\"' in n and 'EditText' not in n]
b=[[int(i) for i in x] for x in b]; b=[x for x in b if x[1]<1300]; print((b[-1][0]+b[-1][2])//2,(b[-1][1]+b[-1][3])//2) if b else None"); echo "area row at $p"; adb shell input tap $p; sleep 10; shot 16-area-page
check "the page shows the area" "$(find_text 'Whitefield, Bengaluru')"; home; sleep 3; shot 17-area-widget; check "so does the widget with the area" "$(find_text 'Whitefield')"
# Settings reach both the page and the widget.
tap '[0-9]°C$' 5; for i in $(seq 16); do [ -n "$(find_text '^हिन्दी$')" ] && break; adb shell input swipe 540 1700 540 900 300; sleep 1; done; tap '^हिन्दी$' 4; for i in 1 2 3 4 5 6 7 8 9 10 11 12; do adb shell input swipe 540 700 540 1900 200; done; sleep 2; shot 12-hindi
check "the page changes to Hindi" "$(find_text 'अगले 24 घंटे')"; home; sleep 3; shot 13-hindi-widget; check "so does the widget" "$(find_text '[ऀ-ॿ]{3}')"
tap '[0-9]°C$' 5; for i in $(seq 16); do [ -n "$(find_text '^English$')" ] && break; adb shell input swipe 540 1700 540 900 300; sleep 1; done; tap '^English$' 4
for i in $(seq 24); do [ -n "$(find_text '^Privacy policy$')" ] && break; adb shell input swipe 540 1900 540 500 200; sleep 1; done; shot 18-policy-link; check "the page links the privacy policy" "$(find_text '^Privacy policy$')"
tap '^Privacy policy$' 6; shot 19-policy; check "the link opens a browser" "$(adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -v $APP)"
# The widget itself must show the new time, not only the page. The second tap comes
# seconds after the first, while Android still holds the widget in memory.
second() { adb shell date +%S | tr -d '\r' | sed 's/^0//'; }
home; sleep 60; while [ "$(second)" -gt 35 ] || [ "$(second)" -lt 25 ]; do sleep 1; done
for round in "after a pause" "right after another"; do
  tap '[0-9]°C$' 6; home; W=$(stamp); echo "widget: $W   clock: $(clock)"
  while [ "$round" = "after a pause" ] && [ "$(second)" -gt 10 ]; do sleep 1; done
  [ "$round" = "after a pause" ] && check "widget shows a tap $round" "$(near "$W" 100)"
done
check "widget shows a tap $round" "$([ "$W" = "$(clock)" ] && echo yes)"
log() { adb shell cat /data/data/$APP/shared_prefs/sunstrip.xml | grep -oE 'name="history">[^<]*' | sed 's/&quot;/"/g' | grep -oE '\[[0-9]+[^]]*\]' | head -4 | tr '\n' ' '; }
later() { NOW=$(adb shell date +%s | tr -d '\r'); adb shell date "@$((NOW + $1))" > /dev/null; }
fresh() { python3 -c "
import sys,json; h=json.loads(sys.argv[1].split('] ')[0].rstrip(' ]')+']'); print('yes' if h[2]=='OK' and int(sys.argv[2])-h[0]<180 else '')" "$(log)" "$(adb shell date +%s | tr -d '\r')"; }
rest() { adb shell input keyevent HOME; sleep 6; adb shell am kill $APP; adb shell dumpsys battery unplug; adb shell input keyevent SLEEP; sleep 2; }
wake() { adb shell dumpsys battery reset; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; }
# 1. Screen off, app closed, location off: 75 minutes pass.
rest; later 4500; sleep 60; echo "screen off: $(log)"
check "refreshed by itself with the screen off" "$(fresh)"
wake; sleep 3; home; W=$(stamp); echo "widget: $W   clock: $(clock)"; check "widget shows it" "$(near "$W" 180)"
# 2. Deep sleep, where Android blocks the internet: 75 more minutes pass, then the phone is picked up.
rest; adb shell dumpsys deviceidle force-idle | tail -1; later 4500; sleep 60; echo "deep sleep: $(log)"
wake; adb shell dumpsys deviceidle unforce > /dev/null; T=0
until [ -n "$(fresh)" ] || [ $T -ge 90 ]; do sleep 5; T=$((T + 5)); done; echo "caught up after about $T seconds: $(log)"
check "caught up soon after deep sleep" "$([ $T -lt 90 ] && echo yes)"
sleep 3; home; W=$(stamp); echo "widget: $W   clock: $(clock)"; shot 11-after-sleep; check "widget shows that too" "$(near "$W" 180)"
adb logcat -d | grep -iE 'glance|SunStrip|WM-Worker' | grep -v 'I ActivityTaskManager' | tail -40 > phone-glance.txt
adb shell cmd uimode night yes; sleep 3; home; shot 9-dark
echo "Restarting"; adb reboot; sleep 10
timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'; sleep 60
check "alarm is back after a restart, without opening the app" "$(adb shell dumpsys alarm | grep -m1 "$APP")"
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 3; home; shot 10-restarted; check "widget is still there after the restart" "$(stamp)"
adb logcat -d -b crash > crash.txt; grep -A25 "$APP" crash.txt | head -60
check "no crash" "$(grep -q "$APP" crash.txt || echo none)"
adb emu kill > /dev/null 2>&1; exit $FAILED
