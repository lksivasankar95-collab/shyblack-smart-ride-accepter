#!/bin/bash
# Read-only: when an Uber offer is detected, snapshot input/window flags of Uber's windows.
OUT="$1"; LOG="$2"; n=0
start=$(wc -l < "$LOG")
tail -n +$((start+1)) -F "$LOG" 2>/dev/null | grep --line-buffered -E "detect offerId=.*platform=uber" | while read -r line; do
  n=$((n+1)); ts=$(date +%H%M%S)
  { echo "# trigger: $line"; date '+%F %T.%N';
    echo "## dumpsys input (uber windows)"; adb shell dumpsys input | grep -E "name=.*ubercab" ;
    echo "## dumpsys window (uber windows, full)"; adb shell dumpsys window windows | awk '/Window #[0-9]+ Window\{[^}]*ubercab/{p=1} /Window #[0-9]+ Window\{/ && !/ubercab/{p=0} p';
  } > "$OUT/card_probe_$ts.txt" 2>&1
  echo "probe saved card_probe_$ts.txt"
  [ $n -ge 2 ] && exit 0
done
