#!/usr/bin/env bash
# CI 에뮬레이터에서 주식추천_LEE('종목 추천' 한 화면)를 실행하고 화면을 캡처 (android-lee.yml 에서 사용)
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

# 조건식 (원본 A~H) → 포착종목 / 전체 O/X 진단표 → A 해제 → 종목차트
DEF='ABCDEFGH:95.0:95.0:5:5:50000.0:1000000.0'
NOA='BCDEFGH:95.0:95.0:5:5:50000.0:1000000.0'
launch --es cond "$DEF";                       shot 10a_cond_formula 25
swipe; shot 10b_cond_formula_scrolled 2
launch --es csub list --es cond "$DEF";        shot 11a_cond_list 15
launch --es csub all --es cond "$DEF";         shot 11b_cond_all 15
swipe; shot 11c_cond_all_scrolled 2
launch --es csub list --es cond "$NOA";        shot 12_cond_noA_list 15
launch --es csub chart --es cond "$NOA";       shot 13a_cond_chart 25
swipe; shot 13b_cond_chart_scrolled 2
swipe; shot 13c_cond_chart_bottom 2
adb shell input keyevent 4; sleep 2; cap 13d_cond_back
applog logcat_cond

# 데모
launch --ez demo true --es csub all --es cond "$NOA"; shot 09_demo_cond_all 15
applog logcat_demo
launch --es cond "$DEF";                       shot 10c_cond_reset 5
ls -la "$OUT"
