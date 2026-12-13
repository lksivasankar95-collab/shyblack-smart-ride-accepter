#!/usr/bin/env bash
# Phase 6 detection-only capture (READ-ONLY: sends no input to the phone).
# Preconditions the owner sets by hand: ShyBlack auto-accept OFF, monitoring ON,
# Uber Driver online. Stop with Ctrl+C after the offers.
# Output: ../live_logcat_detect_only_<time>.txt (gitignored; numbers/flags only,
# ShyBlack never logs offer text).
set -eu
S="${1:-ZN5224DQ2V}"
OUT="$(dirname "$0")/../live_logcat_detect_only_$(date +%Y%m%d_%H%M%S).txt"
adb -s "$S" logcat -c
echo "capturing to $OUT"
adb -s "$S" logcat -v time -s ShyBlackDiag ShyBlackTiming ShyBlackService ShyBlackRestart > "$OUT"
