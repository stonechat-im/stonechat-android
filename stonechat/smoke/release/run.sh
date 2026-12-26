#!/usr/bin/env bash
# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

# Runs on the booted emulator, like ../run_on_emulator.sh but for the release APK: one flow, and on a failure what is on
# screen, the app's crash lines and, if it is still running, what its main thread is doing (a freeze leaves no crash
# and no screen dump). The open-source build is shrunk but not renamed, so the stack traces read as they are.
#
# Inputs (environment): SMOKE_APK_DIR, SMOKE_HOMESERVER_URL, SMOKE_USERNAME, SMOKE_PASSWORD, SMOKE_CHAT1.
set -u

APP=ca.gureet.stonechat
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
OUT="${SMOKE_OUT:-$PWD/smoke-out}"
mkdir -p "$OUT"
cd "$OUT" || exit 1

adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
# Right after boot the system's own "isn't responding" dialogs cover the app.
sleep 60
adb shell input keyevent KEYCODE_HOME

APK=$(ls "$SMOKE_APK_DIR"/*.apk | head -1)
echo "=== installing $APK"
adb install -r "$APK" || exit 1
# A granted permission keeps the system dialog away from the first-run screens.
adb shell pm grant "$APP" android.permission.POST_NOTIFICATIONS || echo "(could not grant POST_NOTIFICATIONS)"

adb logcat -c
# Kept outside the uploaded folder: the unfiltered log can hold tokens of the (throwaway) rig user.
LOG=/tmp/smoke-logcat.txt
adb logcat -v time > "$LOG" 2>&1 &
LOGCAT_PID=$!

"$HOME/.maestro/bin/maestro" test \
  -e "SMOKE_HOMESERVER_URL=$SMOKE_HOMESERVER_URL" -e "SMOKE_USERNAME=$SMOKE_USERNAME" \
  -e "SMOKE_PASSWORD=$SMOKE_PASSWORD" -e "SMOKE_CHAT1=$SMOKE_CHAT1" \
  --debug-output /tmp/maestro-release "$HERE/sign_in_and_send.yaml"
RC=$?

adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb pull /sdcard/ui.xml "$OUT/ui-release.xml" > /dev/null 2>&1
echo "--- screen at the end"
python3 -I "$HERE/../screen_text.py" "$OUT/ui-release.xml"

kill "$LOGCAT_PID" 2>/dev/null
# Only stack frames. Needs a rootable emulator image; after the log is closed, because "adb root" restarts adb.
PID=$(adb shell pidof "$APP" | tr -d '\r')
if [ $RC -ne 0 ] && [ -n "$PID" ]; then
  echo "=== main thread of the app"
  adb root > /dev/null 2>&1
  adb wait-for-device
  timeout 60 adb shell debuggerd -j "$PID" | grep -A 40 '^"main" ' | sed '/^$/q' | cut -c1-200
fi
# Never print lines that could hold a token or password.
SAFE='access_token|authorization|password'
echo "=== crashes"
grep -E " E/AndroidRuntime| F/libc | F/DEBUG |FATAL" "$LOG" | grep -viE "$SAFE" | cut -c1-300 | head -n 120
echo "=== app not responding"
grep -E "ANR in ca.gureet.stonechat" "$LOG" | cut -c1-300 | tail -n 5
# A crash that Android recovers from by restarting the app must not pass.
if grep -qE "FATAL EXCEPTION|Fatal signal" "$LOG" && grep -qE "Process: $APP,|>>> $APP <<<" "$LOG"; then
  echo "=== the release app crashed"
  RC=1
fi
echo "=== result: exit $RC"
exit $RC
