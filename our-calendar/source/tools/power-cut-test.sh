#!/usr/bin/env bash
# Power-cut durability test for :inkstore on an Android emulator.
# Usage: bash tools/power-cut-test.sh <emulator-serial> [rounds=10] [avd-name]
#
# For each round 1..ROUNDS:
#   1. Captures current /proc/sys/kernel/random/boot_id.
#   2. Writes 1 stroke through InkStore (PowerCutHookTest#writeOneStroke) and checks for OK.
#   3. Immediately simulates sudden power loss (NO `sync` after write):
#      - First tries kernel sysrq hard reset (`echo b > /proc/sysrq-trigger`) if root is available.
#      - Verifies boot_id actually changed; if sysrq was ignored or hung, falls back to force-killing
#        the QEMU process matching `-port <port>` and restarting the AVD with `-no-snapshot`.
#   4. Waits for Android to finish booting, verifies boot_id changed, then verifies ALL strokes 1..round
#      survived point-for-point.

set -euo pipefail

SERIAL="${1:-}"
ROUNDS="${2:-10}"
AVD_NAME_ARG="${3:-}"
RUN_TAG="$(date +%s)"
DB_NAME="powercut-${RUN_TAG}.db"
STROKE_PREFIX="powercut-${RUN_TAG}"
TEST_PKG="com.thaicalendar.inkstore.test"
RUNNER="$TEST_PKG/androidx.test.runner.AndroidJUnitRunner"
TEST_APK="inkstore/build/outputs/apk/androidTest/debug/inkstore-debug-androidTest.apk"

if [[ -z "$SERIAL" ]]; then
  echo "Usage: bash tools/power-cut-test.sh <emulator-serial> [rounds=10] [avd-name]" >&2
  exit 1
fi

if [[ "$SERIAL" != emulator-* ]]; then
  echo "Refusing to run power-cut test on non-emulator serial '$SERIAL'." >&2
  exit 1
fi

if [[ ! "$ROUNDS" =~ ^[1-9][0-9]*$ ]]; then
  echo "ROUNDS must be a positive integer, got '$ROUNDS'." >&2
  exit 1
fi

ADB="${ADB:-adb}"
if ! command -v "$ADB" >/dev/null 2>&1; then
  if [[ -n "${ANDROID_HOME:-}" && -x "$ANDROID_HOME/platform-tools/adb" ]]; then
    ADB="$ANDROID_HOME/platform-tools/adb"
  elif [[ -n "${LOCALAPPDATA:-}" && -x "$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" ]]; then
    ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
  fi
fi

EMULATOR="${EMULATOR:-emulator}"
if ! command -v "$EMULATOR" >/dev/null 2>&1; then
  if [[ -n "${ANDROID_HOME:-}" && -x "$ANDROID_HOME/emulator/emulator" ]]; then
    EMULATOR="$ANDROID_HOME/emulator/emulator"
  elif [[ -n "${LOCALAPPDATA:-}" && -x "$LOCALAPPDATA/Android/Sdk/emulator/emulator.exe" ]]; then
    EMULATOR="$LOCALAPPDATA/Android/Sdk/emulator/emulator.exe"
  fi
fi

run_with_timeout() {
  local secs="$1"
  shift
  if command -v timeout >/dev/null 2>&1; then
    timeout "$secs" "$@"
  else
    "$@"
  fi
}

detect_avd_name() {
  if [[ -n "$AVD_NAME_ARG" ]]; then
    echo "$AVD_NAME_ARG"
    return
  fi
  local raw
  raw="$(run_with_timeout 5 "$ADB" -s "$SERIAL" emu avd name 2>/dev/null | tr -d '\r' | head -n 1 || true)"
  if [[ -z "$raw" || "$raw" == KO:* ]]; then
    echo ""
    return
  fi
  echo "$raw"
}

read_boot_id() {
  run_with_timeout 5 "$ADB" -s "$SERIAL" shell "cat /proc/sys/kernel/random/boot_id" 2>/dev/null | tr -d '\r' | head -n 1 || true
}

wait_for_boot() {
  local max_wait="${1:-180}"
  local prev_boot_id="${2:-}"
  local elapsed=0
  while [[ "$elapsed" -lt "$max_wait" ]]; do
    local booted
    booted="$(run_with_timeout 5 "$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
    if [[ "$booted" == "1" ]]; then
      if run_with_timeout 5 "$ADB" -s "$SERIAL" shell pm list packages "$TEST_PKG" 2>/dev/null | tr -d '\r' | grep -q "^package:$TEST_PKG$"; then
        local cur_boot_id
        cur_boot_id="$(read_boot_id)"
        if [[ -n "$cur_boot_id" && ( -z "$prev_boot_id" || "$cur_boot_id" != "$prev_boot_id" ) ]]; then
          sleep 1
          return 0
        fi
      fi
    fi
    sleep 2
    elapsed=$((elapsed + 2))
  done
  return 1
}

can_use_sysrq() {
  run_with_timeout 10 "$ADB" -s "$SERIAL" root >/dev/null 2>&1 || return 1
  sleep 1
  run_with_timeout 10 "$ADB" -s "$SERIAL" wait-for-device >/dev/null 2>&1 || return 1
  local uid
  uid="$(run_with_timeout 5 "$ADB" -s "$SERIAL" shell id -u 2>/dev/null | tr -d '\r' || true)"
  [[ "$uid" == "0" ]] || return 1
  run_with_timeout 5 "$ADB" -s "$SERIAL" shell "test -w /proc/sysrq-trigger" >/dev/null 2>&1
}

force_kill_and_restart_emulator() {
  local avd="$1"
  local prev_boot_id="$2"
  local port="${SERIAL#emulator-}"
  if [[ -z "$avd" ]]; then
    echo "Cannot restart emulator without AVD name; pass it as 3rd argument." >&2
    exit 1
  fi

  # Hard-kill ONLY the QEMU process bound to this emulator port (no graceful shutdown, no snapshot save)
  local killed=0
  if command -v powershell.exe >/dev/null 2>&1; then
    killed="$(powershell.exe -NoProfile -Command \
      "\$procs = @(Get-CimInstance Win32_Process | Where-Object { \$_.Name -like 'qemu-system*' -and \$_.CommandLine -match '(?:^|\s)-port\s+$port(?:\s|$)' }); foreach (\$p in \$procs) { Stop-Process -Id \$p.ProcessId -Force }; Write-Output \$procs.Count" \
      2>/dev/null | tr -d '\r' | tail -n 1 || echo 0)"
  else
    local pids
    pids="$(pgrep -f "qemu-system.*(^|[[:space:]])-port[[:space:]]+${port}([[:space:]]|$)" || true)"
    if [[ -n "$pids" ]]; then
      kill -9 $pids >/dev/null 2>&1 || true
      killed="$(echo "$pids" | wc -w | tr -d ' ')"
    fi
  fi

  if [[ -z "$killed" || "$killed" -lt 1 ]]; then
    echo "Failed to find/kill a QEMU process matching -port $port for $SERIAL." >&2
    exit 1
  fi

  sleep 2
  "$EMULATOR" -avd "$avd" -port "$port" -no-snapshot -no-boot-anim -no-audio >/dev/null 2>&1 &
  if ! wait_for_boot 180 "$prev_boot_id"; then
    echo "Timed out waiting for $SERIAL ($avd) to boot with a new boot_id after hard kill." >&2
    exit 1
  fi
}

AVD_NAME="$(detect_avd_name)"
echo "Target: $SERIAL (AVD: ${AVD_NAME:-unknown}), rounds: $ROUNDS, db: $DB_NAME"

# Always build and reinstall the latest :inkstore androidTest APK onto the target emulator only
echo "Building :inkstore androidTest APK..."
./gradlew :inkstore:assembleDebugAndroidTest
echo "Installing $TEST_APK on $SERIAL..."
"$ADB" -s "$SERIAL" install -r "$TEST_APK"
# Flush only the test-harness APK installation itself BEFORE power-cut rounds begin.
"$ADB" -s "$SERIAL" shell sync || true

USE_SYSRQ=0
if can_use_sysrq; then
  USE_SYSRQ=1
  echo "Power-cut method: trying kernel sysrq-trigger first (fallback: host SIGKILL + -no-snapshot)"
else
  echo "Power-cut method: host SIGKILL of emulator + restart with -no-snapshot"
fi

PASSED=0
for ((r = 1; r <= ROUNDS; r++)); do
  if [[ "$USE_SYSRQ" -eq 1 ]]; then
    run_with_timeout 10 "$ADB" -s "$SERIAL" root >/dev/null 2>&1 || true
    run_with_timeout 10 "$ADB" -s "$SERIAL" wait-for-device >/dev/null 2>&1 || true
  fi

  BEFORE_BOOT_ID="$(read_boot_id)"
  if [[ -z "$BEFORE_BOOT_ID" ]]; then
    echo "Unable to read /proc/sys/kernel/random/boot_id before round $r." >&2
    exit 1
  fi

  echo "=== Round $r/$ROUNDS: writing ${STROKE_PREFIX}-r${r} (boot_id=${BEFORE_BOOT_ID}) ==="

  WRITE_OUT="$(run_with_timeout 30 "$ADB" -s "$SERIAL" shell "am instrument -w -e class 'com.thaicalendar.inkstore.PowerCutHookTest#writeOneStroke' -e powercut_prefix '$STROKE_PREFIX' -e powercut_db '$DB_NAME' -e powercut_round '$r' '$RUNNER'" 2>&1 | tr -d '\r' || true)"

  if ! echo "$WRITE_OUT" | grep -q "OK (1 test)"; then
    echo "Write failed on round $r:" >&2
    echo "$WRITE_OUT" >&2
    exit 1
  fi

  # Immediate power cut right after WriteResult.Success (NO sync after write!)
  if [[ "$USE_SYSRQ" -eq 1 ]]; then
    run_with_timeout 4 "$ADB" -s "$SERIAL" shell "echo 1 > /proc/sys/kernel/sysrq; echo b > /proc/sysrq-trigger" >/dev/null 2>&1 || true
    sleep 4
    if ! wait_for_boot 35 "$BEFORE_BOOT_ID"; then
      echo "sysrq-trigger did not reboot $SERIAL with a new boot_id; falling back to host SIGKILL + -no-snapshot restart"
      USE_SYSRQ=0
      force_kill_and_restart_emulator "$AVD_NAME" "$BEFORE_BOOT_ID"
    fi
  else
    force_kill_and_restart_emulator "$AVD_NAME" "$BEFORE_BOOT_ID"
  fi

  AFTER_BOOT_ID="$(read_boot_id)"
  if [[ -z "$AFTER_BOOT_ID" || "$AFTER_BOOT_ID" == "$BEFORE_BOOT_ID" ]]; then
    echo "Power cut did NOT reboot $SERIAL (boot_id unchanged: $AFTER_BOOT_ID)." >&2
    exit 1
  fi

  VERIFY_OUT="$(run_with_timeout 30 "$ADB" -s "$SERIAL" shell "am instrument -w -e class 'com.thaicalendar.inkstore.PowerCutHookTest#verifyStrokeExists' -e powercut_prefix '$STROKE_PREFIX' -e powercut_db '$DB_NAME' -e powercut_round '$r' '$RUNNER'" 2>&1 | tr -d '\r' || true)"

  if ! echo "$VERIFY_OUT" | grep -q "OK (1 test)"; then
    echo "DATA LOSS OR FAILURE after power cut on round $r:" >&2
    echo "$VERIFY_OUT" >&2
    exit 1
  fi
  PASSED=$((PASSED + 1))
  echo "Round $r/$ROUNDS PASSED ($PASSED/$ROUNDS, new boot_id=${AFTER_BOOT_ID})"
done

echo "ALL POWER-CUT ROUNDS PASSED: $PASSED/$ROUNDS"
