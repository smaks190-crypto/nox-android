#!/usr/bin/env bash
set -euo pipefail

app='io.github.smaks190crypto.noxandroid.preview'
component="$app/nox.app.MainActivity"
serial='emulator-5554'
input=${1:?pass the directory containing the smoke APKs}
report=${2:?pass a directory for the smoke report}
sdk=${RUNNER_TEMP:?this script is for a disposable GitHub runner}/nox-smoke-sdk
downloads="$RUNNER_TEMP/nox-smoke-downloads"
export ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk"
export ANDROID_AVD_HOME="$RUNNER_TEMP/nox-smoke-avd"
export ADB_SERVER_SOCKET=tcp:localhost:5037
mkdir -p "$sdk" "$downloads" "$ANDROID_AVD_HOME/nox-smoke.avd" "$report"
report=$(realpath "$report")
(cd "$input" && cat smoke.sha256 && sha256sum --check smoke.sha256) | tee "$report/apk-sha256.txt"

download() {
  local url=$1 checksum=$2 destination=$3
  local archive="$downloads/${url##*/}"
  curl --fail --location --silent --show-error --retry 3 "$url" --output "$archive"
  echo "$checksum  $archive" | sha1sum --check
  unzip -q "$archive" -d "$destination"
}

repo=https://dl.google.com/android/repository
download "$repo/platform-tools_r37.0.3-linux.zip" e1579b288a7ae4e9bc28dedec6a154d78b3c04ed "$sdk"
download "$repo/emulator-linux_x64-16970787.zip" 5f7314368fc6c05c937f6991bb4106214dc389e7 "$sdk"
image_dir="$sdk/system-images/android-36/default"
mkdir -p "$image_dir"
download "$repo/sys-img/android/x86_64-36_r02.zip" 829c076e8ff448a336097ae25a355b495ba36e2c "$image_dir"

cat > "$ANDROID_AVD_HOME/nox-smoke.ini" <<EOF
path=$ANDROID_AVD_HOME/nox-smoke.avd
target=android-36
EOF
cat > "$ANDROID_AVD_HOME/nox-smoke.avd/config.ini" <<'EOF'
AvdId=nox-smoke
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=2
hw.ramSize=2048
hw.lcd.height=960
hw.lcd.width=540
hw.lcd.density=240
hw.keyboard=yes
disk.dataPartition.size=2G
image.sysdir.1=system-images/android-36/default/x86_64/
tag.id=default
showDeviceFrame=no
EOF

adb="$sdk/platform-tools/adb"
emu="$sdk/emulator/emulator"
timeout 30 "$adb" start-server >/dev/null
device() { timeout "${DEVICE_TIMEOUT:-30}" "$adb" -s "$serial" "$@"; }
accel=off
if [[ -r /dev/kvm && -w /dev/kvm ]] && "$emu" -accel-check >/dev/null 2>&1; then
  accel=on
else
  # Recent emulator releases require explicit opt-in for software CPU emulation.
  export ANDROID_I_WANT_MY_TCG=yes
fi
printf 'head=%s API=36 image=default/x86_64-r02 emulator=37.3.10 acceleration=%s\n' \
  "${SMOKE_HEAD_SHA:-unknown}" "$accel" | tee "$report/environment.txt"
"$emu" -avd nox-smoke -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim -no-metrics \
  -gpu swiftshader_indirect -accel "$accel" > "$RUNNER_TEMP/nox-emulator.log" 2>&1 &
emulator_pid=$!
emulator_verified=0
cleanup() {
  local status=$?
  trap - EXIT
  if [[ $emulator_verified == 1 ]]; then
    if [[ $status != 0 ]]; then
      device shell dumpsys activity exit-info "$app" > "$report/app-exit-info.txt" 2>&1 || true
    fi
    device emu kill >/dev/null 2>&1 || true
  fi
  kill "$emulator_pid" 2>/dev/null || true
  exit "$status"
}
trap cleanup EXIT
deadline=$((SECONDS + 540))
until [[ $(device shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]; do
  if ! kill -0 "$emulator_pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo "Emulator did not boot (API 36, acceleration=$accel)" >&2
    tail -30 "$RUNNER_TEMP/nox-emulator.log" >&2
    exit 1
  fi
  sleep 5
done
# Every install, launch and test is restricted to this verified runner emulator.
[[ $(device shell getprop ro.kernel.qemu | tr -d '\r') == 1 ||
   $(device shell getprop ro.boot.qemu | tr -d '\r') == 1 ]]
[[ $(device shell getprop ro.build.version.sdk | tr -d '\r') == 36 ]]
emulator_verified=1
echo "Android boot completed. Transferring the preview APK."
DEVICE_TIMEOUT=120 device push -Z "$input/debug/app-debug.apk" /data/local/tmp/nox-preview.apk
echo "Installing the preview APK."
DEVICE_TIMEOUT=180 device shell pm install /data/local/tmp/nox-preview.apk |
  tr -d '\r' | tee "$report/installation.txt"
grep -Fxq 'Success' "$report/installation.txt"
echo "Transferring the instrumentation APK."
DEVICE_TIMEOUT=120 device push -Z "$input/androidTest/debug/app-debug-androidTest.apk" /data/local/tmp/nox-instrumentation.apk
echo "Installing the instrumentation APK."
DEVICE_TIMEOUT=180 device shell pm install -t /data/local/tmp/nox-instrumentation.apk |
  tr -d '\r' | tee "$report/test-installation.txt"
grep -Fxq 'Success' "$report/test-installation.txt"
device shell pm path "$app" | tee -a "$report/installation.txt"
echo "Launching the installed MAIN Activity."
DEVICE_TIMEOUT=90 device shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER \
  -n "$component" | tr -d '\r' | tee "$report/launch.txt"
grep -Fxq 'Status: ok' "$report/launch.txt"
device shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' |
  grep -F "$component" | tee "$report/foreground.txt"
pid=$(device shell pidof -s "$app" | tr -d '\r')
[[ "$pid" =~ ^[0-9]+$ ]]
device logcat -d --pid="$pid" -v brief > "$report/launch-app-logcat.txt"

echo "Running NoxModesTest."
timeout 300 "$adb" -s "$serial" shell am instrument -w -r \
  -e class nox.app.NoxModesTest "$app.test/androidx.test.runner.AndroidJUnitRunner" |
  tr -d '\r' | tee "$report/instrumentation.txt"
grep -Fxq 'OK (2 tests)' "$report/instrumentation.txt"
grep -Fxq 'INSTRUMENTATION_CODE: -1' "$report/instrumentation.txt"
