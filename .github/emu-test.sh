#!/bin/bash
# 에뮬레이터에서 앱을 직접 눌러 보고, 로그와 화면 사진을 out/ 에 모은다.
set +e
PKG=io.github.tiottu.homealert
export OUT="$PWD/out"
mkdir -p "$OUT"
APK=app/build/outputs/apk/debug/app-debug.apk

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

tap() {
  for attempt in 1 2 3; do
  adb shell uiautomator dump /sdcard/u.xml > /dev/null
  adb pull /sdcard/u.xml "$OUT/u.xml" > /dev/null
  coords=$(python3 - "$1" <<'PY'
import sys, re, xml.etree.ElementTree as E
key = sys.argv[1]
try:
    for n in E.parse(__import__('os').environ['OUT'] + '/u.xml').iter('node'):
        if key in n.get('text', ''):
            a = list(map(int, re.findall(r'\d+', n.get('bounds'))))
            if 0 <= a[1] < 1900 and a[3] <= 2000:
                print((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
                break
except Exception as e:
    pass
PY
)
  echo "tap '$1' -> '$coords' (try $attempt)" >> "$OUT/steps.txt"
  if [ -n "$coords" ]; then adb shell input tap $coords; break; fi
  adb shell input swipe 160 500 160 150 300; sleep 1
  done
}

adb install -r "$APK" >> "$OUT/steps.txt" 2>&1
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION ACCESS_BACKGROUND_LOCATION POST_NOTIFICATIONS; do
  adb shell pm grant $PKG android.permission.$p >> "$OUT/steps.txt" 2>&1
done
# 하루 종일을 알림 시간대로 해 둔다 (테스트 시각이 언제여도 되게)
echo '<map><int name="start" value="0"/><int name="end" value="1439"/><long name="lat" value="4630483832165799821"/><long name="lon" value="4638635699335061307"/></map>' | adb shell "run-as $PKG sh -c 'mkdir -p shared_prefs; cat > shared_prefs/homealert.xml'"
adb logcat -c

adb emu geo fix 126.978 37.5665
adb shell am start -n $PKG/.MainActivity
sleep 5; shot s1_start
adb emu geo fix 126.978 37.5665; sleep 3
tap "으로 저장"; sleep 3; shot s2_saved
adb emu geo fix 127.02 37.59; sleep 3
tap "알림 켜기"; sleep 6; shot s3_toggled
echo "after toggle, process:" >> "$OUT/steps.txt"; adb shell pidof $PKG >> "$OUT/steps.txt"
sleep 20
adb shell dumpsys location > "$OUT/location_far.txt"
for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16; do
  adb emu geo fix 126.978 37.5719; sleep 20
  if [ $i -eq 2 ]; then adb shell dumpsys location > "$OUT/location_near.txt"; fi
done
shot s4_near
adb shell dumpsys audio > "$OUT/audio.txt"
adb shell dumpsys notification --noredact > "$OUT/notif_all.txt"
# 시험 알림 버튼 (알람 화면이 뜨고 소리가 시작되는지)
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity; sleep 4
tap "시험 알림"; sleep 4; shot s4b_test_alarm
adb shell dumpsys audio > "$OUT/audio_test.txt"
adb shell input tap 160 480; sleep 2; shot s4c_after_ok
# 지도 화면: 열어서 사진을 찍고, 가운데를 눌러 핀을 꽂고, 저장한다
adb shell am force-stop $PKG
adb shell am start -n $PKG/.MainActivity; sleep 4
tap "지도에서"; sleep 8; shot s5_map
adb shell input tap 160 300; sleep 2; shot s6_pin
adb shell input tap 250 610; sleep 3; shot s7_after_save
adb shell run-as $PKG cat shared_prefs/homealert.xml > "$OUT/prefs_after_map.xml"
# '항상 허용'을 빼면: 경고가 보이고, 켜기를 누르면 안내 창이 떠야 한다
adb shell pm revoke $PKG android.permission.ACCESS_BACKGROUND_LOCATION
adb shell am start -n $PKG/.MainActivity; sleep 4; shot s8_nobg_warning
tap "알림 끄기"; sleep 2
tap "알림 켜기"; sleep 2; shot s9_nobg_dialog
grep -n -i -B2 -A8 "homealert" "$OUT/notif_all.txt" | head -80 > "$OUT/notif.txt"
adb logcat -d > "$OUT/logcat.txt"
grep -n -A30 "FATAL EXCEPTION" "$OUT/logcat.txt" > "$OUT/crash.txt"
grep -n "HomeAlert" "$OUT/logcat.txt" > "$OUT/app-log.txt"
adb shell run-as $PKG cat shared_prefs/homealert.xml > "$OUT/prefs.xml"
exit 0
