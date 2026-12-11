#!/usr/bin/env bash
# Read-only live watcher (no taps). Emits one line per change in: focused window,
# ShyBlack notifications (other than the monitoring FGS #1001), ShyBlack PID/FGS/a11y liveness.
# Screenshots each change into ../shots/. Usage: offer_watch.sh <outdir>
OUT="$1"; mkdir -p "$OUT/shots"
P=com.shyblack.shyblack_smart_ride_accepter
prev_focus=""; prev_notif=""; prev_live=""
while true; do
  ts=$(date '+%F %T')
  focus=$(adb shell dumpsys window 2>/dev/null | grep -m1 -oE 'mCurrentFocus=Window\{[^ ]+ u0 [^}]+' | sed -E 's/.* u0 //' | tr -d '\r')
  notif=$(adb shell dumpsys notification --noredact 2>/dev/null | grep -oE "pkg=$P user=UserHandle\{0\} id=[0-9]+" | grep -v 'id=1001$' | sort | tr '\n' ' ')
  pid=$(adb shell pidof $P 2>/dev/null | tr -d '\r')
  fg=$(adb shell dumpsys activity services $P 2>/dev/null | grep -c 'isForeground=true')
  a11y=$(adb shell dumpsys accessibility 2>/dev/null | grep -c 'label=ShyBlack')
  live="pid=$pid fg=$fg a11y=$a11y"
  if [ -z "$pid" ] && ! adb get-state >/dev/null 2>&1; then echo "[$ts] DEVICE_DISCONNECTED"; sleep 10; continue; fi
  changed=""
  [ "$focus" != "$prev_focus" ] && changed="$changed focus=[$focus]"
  [ "$notif" != "$prev_notif" ] && changed="$changed shyblack_alerts=[$notif]"
  [ "$live" != "$prev_live" ] && changed="$changed live=[$live]"
  if [ -n "$changed" ]; then
    n=$(date '+%H%M%S')
    # Privacy (v2): screenshot only ride-app screens or new ShyBlack alerts,
    # never the driver's personal apps.
    shot="none"
    if echo "$focus" | grep -qiE "ubercab|rapido|olacabs|ola\.driver|shyblack" || [ "$notif" != "$prev_notif" ]; then
      adb exec-out screencap -p > "$OUT/shots/$n.png" 2>/dev/null; shot="$n.png"
    fi
    echo "[$ts]$changed shot=$shot" | tee -a "$OUT/offer_watch.log"
  fi
  prev_focus=$focus; prev_notif=$notif; prev_live=$live
  sleep 2
done
