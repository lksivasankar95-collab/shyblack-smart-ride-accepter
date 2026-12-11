#!/usr/bin/env bash
# Read-only: emits ShyBlack accept/assist/crash log lines; after each real
# accept dispatch, screenshots the platform response (no taps).
OUT="$1"; mkdir -p "$OUT/shots"
tail -n 0 -F "$OUT/logs/live_logcat.txt" 2>/dev/null | grep --line-buffered -E "accept-|ocr-assist|AndroidRuntime|FATAL|service-created|restart-broadcast|Detection worker failed|Accept action execution failed" | while IFS= read -r line; do
  echo "$line"
  case "$line" in
    *accept-dispatch\ *)
      ts=$(date '+%H%M%S')
      ( for d in 0.5 1.5 3 5; do sleep $d; adb exec-out screencap -p > "$OUT/shots/accept_${ts}_+${d}s.png" 2>/dev/null; done; echo "[$(date '+%T')] post-dispatch screenshots saved accept_${ts}_*" ) &
      ;;
  esac
done
