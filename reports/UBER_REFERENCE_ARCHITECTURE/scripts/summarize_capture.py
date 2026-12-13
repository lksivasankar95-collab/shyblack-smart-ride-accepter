"""Summarise a detect-only capture: per-offer numbers only (no text)."""
import re, sys
from collections import Counter
t = open(sys.argv[1], encoding="utf-8", errors="replace").read().splitlines()
det = [l for l in t if "detect offerId=" in l and "platform=uber" in l]
def f(l, k):
    m = re.search(k + r"=([^ ]+)", l); return m.group(1) if m else "?"
print("uber detect lines:", len(det))
print("distinct offers (fare|pickup):", len({(f(l,'farePaise'), f(l,'pickupKm')) for l in det}))
print("duplicate=true:", sum(f(l,'duplicate') == 'true' for l in det))
print("ocr source:", Counter(f(l,'ocr') for l in det))
print("pickup status:", Counter(f(l,'pickupStatus') for l in det))
print("action target found:", Counter(f(l,'actionTarget') for l in det))
print("dispatch:", Counter(f(l,'dispatch') for l in det))
wins = [l for l in t if "win-large" in l and ("ubercab" in l or "pkg=null" in l)]
print("uber/unattributed windows:", Counter(re.sub(r"id=\d+ ", "", l.split("win-large ",1)[1])[:90] for l in wins).most_common(6))
