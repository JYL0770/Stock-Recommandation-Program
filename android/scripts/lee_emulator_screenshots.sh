#!/usr/bin/env bash
# CI 에뮬레이터에서 주식추천_LEE 를 실행하고 화면을 캡처 (android-lee.yml 에서 사용)
set -x
APK="$1"; OUT="${2:-shots}"
mkdir -p "$OUT"
PKG=com.stockrec.lee
ACT=$PKG/.MainActivity

adb install -r "$APK"
read -r W H < <(adb shell wm size | tail -1 | sed -E 's/.*: ([0-9]+)x([0-9]+).*/\1 \2/')
cap() { adb exec-out screencap -p > "$OUT/$1.png"; }
shot() { sleep "$2"; cap "$1"; }
launch() { adb shell am force-stop $PKG; adb logcat -c; adb shell am start -W -n $ACT "$@"; }
swipe() { adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/5)) 400; }
applog() {
  adb logcat -d | grep -iE "stockrec|FATAL|AndroidRuntime|ANR in|Fatal signal|beginning of crash" > "$OUT/$1.txt" || true
}

# 1) 국내 실시간
launch --es region kr
shot 01a_kr_live_25s 25
shot 01b_kr_live_60s 35
applog logcat_kr
swipe; shot 01c_kr_scrolled 2
launch --es region kr --es open FIRST;                  shot 02_kr_detail 15
launch --es region kr --es open CONDFIRST;              shot 02c_kr_cond_detail 15
swipe; swipe; swipe; shot 02d_kr_cond_detail_bottom 2
swipe; shot 02b_kr_detail_scrolled 2

# 2) 해외
launch --es region us
shot 03a_us_live_40s 40
shot 03b_us_live_90s 50
applog logcat_us
launch --es region us --es open FIRST;                  shot 04_us_detail 15

# 3) 내 주식: 스크린샷 6종목
launch --es region kr --es tab my --es my 'KR:000270,KR:066570,KR:356680,KR:036930,KR:034020,KR:006800'
shot 05a_my_25s 25
shot 05b_my_45s 20
swipe; shot 05c_my_scrolled 2
launch --es region kr --es tab my --es open 000270;     shot 06_my_detail_kia 15
applog logcat_my

# 4) 설정 / 데모
launch --es tab settings;                               shot 07_settings 5
launch --es region kr --ez demo true;                   shot 08_kr_demo 12
applog logcat_demo
ls -la "$OUT"
