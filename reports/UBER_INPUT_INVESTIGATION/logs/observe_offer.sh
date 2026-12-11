#!/bin/bash
# Read-only observer for one genuine Uber offer. No taps, no input injection, no setting changes.
# Captures: hardware touches (getevent, physical finger only), Uber window input flags,
# accessibility window list, and screenshots ONLY while the Uber offer card window exists.
D="$1"; ts="$2"; o="$D/obs/$ts"; mkdir -p "$o"
card(){ adb shell dumpsys input | grep -E "name=[0-9a-f]+ com\.ubercab\.driver, .*WATCH_OUTSIDE_TOUCH" ; }
( timeout 14 adb shell getevent -lt /dev/input/event8 > "$o/getevent_touchscreen.txt" 2>&1 ) &
adb shell dumpsys input | grep -E "name=.*(ubercab|shyblack|ShyBlack)" | sed -E 's/^ +//' > "$o/input_windows_t0.txt"
adb shell dumpsys accessibility | grep -E "A11yWindow" | cut -c1-330 > "$o/a11y_windows_t0.txt"
adb shell dumpsys window windows | grep -E "Window\{[0-9a-f]+ u0 com\.ubercab\.driver\}|mAttrs=.*ty=APPLICATION_OVERLAY" | head -20 > "$o/wm_windows_t0.txt"
for t in 0 2 5 9; do
  [ $t -gt 0 ] && sleep $([ $t = 2 ] && echo 2 || ([ $t = 5 ] && echo 3 || echo 4))
  if [ -n "$(card)" ]; then adb exec-out screencap -p > "$o/shot_+${t}s.png"; echo "+${t}s card=present shot" >> "$o/timeline.txt";
  else echo "+${t}s card=absent (no screenshot)" >> "$o/timeline.txt"; fi
done
wait
echo "done $(date +%T)" >> "$o/timeline.txt"
