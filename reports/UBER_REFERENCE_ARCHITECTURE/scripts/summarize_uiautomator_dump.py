"""Structure-only summary of an Uber uiautomator dump (no text printed).
Answers: is the offer card in the accessibility tree, and is a Match/Accept
control exposed as a node? Keep the raw XML in a gitignored uber_shots/ folder."""
import re, sys, xml.etree.ElementTree as ET
from collections import Counter
LABEL = re.compile(r"^(match|accept|accept ride|accept trip|confirm)$", re.I)
root = ET.parse(sys.argv[1]).getroot()
pk, cls, nodes = Counter(), Counter(), 0
textful = currency = km = 0; controls = []
for e in root.iter("node"):
    a = e.attrib; nodes += 1
    pk[a.get("package")] += 1; cls[a.get("class", "").split(".")[-1]] += 1
    s = (a.get("text") or "") + " " + (a.get("content-desc") or "")
    if s.strip(): textful += 1
    if "\u20b9" in s or "$" in s: currency += 1
    if re.search(r"\d\s*km", s): km += 1
    for v in (a.get("text"), a.get("content-desc")):
        if v and LABEL.match(v.strip()):
            controls.append((a.get("class","").split(".")[-1], a.get("clickable"), a.get("enabled"), bool(a.get("resource-id")), a.get("bounds")))
print("nodes", nodes, "packages", dict(pk))
print("classes", cls.most_common(8))
print("nodes with text/desc", textful, "| with currency", currency, "| with km", km)
print("action-label nodes (class, clickable, enabled, hasViewId, bounds):", controls or "NONE")
