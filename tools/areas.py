"""Builds the offline list of areas inside cities, from OpenStreetMap.
The result is a database under the Open Database Licence (ODbL), kept apart from places.tsv.
Run by the "Area list" workflow, after places.tsv exists."""
import json, math, re, time, unicodedata, urllib.parse, urllib.request
LANG = ["hi", "te", "kn", "ta", "ml"]
SCRIPT = dict(hi="\u0900-\u097f", te="\u0c00-\u0c7f", kn="\u0c80-\u0cff", ta="\u0b80-\u0bff", ml="\u0d00-\u0d7f")
cities = []
for line in open("app/src/main/assets/places.tsv", encoding="utf-8"):
    f = line.rstrip("\n").split("\t")
    if int(f[9]) >= 100000: cities.append(dict(name=f[0], state=f[6], lat=float(f[7]), lon=float(f[8]), pop=int(f[9])))
reach = lambda p: 32 if p >= 4e6 else 24 if p >= 1.5e6 else 16 if p >= 5e5 else 10  # km
def km(a, b): return math.hypot((a["lat"] - b["lat"]) * 111.2, (a["lon"] - b["lon"]) * 111.2 * math.cos(math.radians(a["lat"])))
# Suburbs that GeoNames lists as cities of their own belong to the large city around them.
heads = [c for c in cities if not any(o["pop"] >= 4 * c["pop"] and km(c, o) < reach(o["pop"]) for o in cities)]
SERVERS = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"]
nodes, failed = {}, 0
for n in range(0, len(heads), 10):
    kinds = '["place"~"^(suburb|neighbourhood|quarter|village|town|locality)$"]["name"]'
    q = "[out:json][timeout:170];(" + "".join(f'nwr{kinds}(around:{int(reach(c["pop"]) * 1000)},{c["lat"]},{c["lon"]});' for c in heads[n:n + 10]) + ");out center tags;"
    for attempt in range(6):
        try:
            r = urllib.request.Request(SERVERS[attempt % 3], data=urllib.parse.urlencode({"data": q}).encode(), headers={"User-Agent": "SunStripAreaList/1.0 (https://github.com/ragzvamz/SunStrip-Weather)"})
            got = json.load(urllib.request.urlopen(r, timeout=200))
            if got.get("remark"): raise RuntimeError(got["remark"][:80])
            for e in got["elements"]: nodes[(e["type"], e["id"])] = e
            break
        except Exception as x: print("retry", n, attempt, str(x)[:90], flush=True); time.sleep(8 * (attempt + 1))
    else: failed += 1
    time.sleep(2)
plain = lambda s: "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.combining(c))
out, seen = [], []
RANK = dict(suburb=0, town=1, quarter=2, village=3, neighbourhood=4, locality=5)
grid = {}
for e in sorted(nodes.values(), key=lambda e: RANK[e["tags"]["place"]]):
    t = e["tags"]; c = e.get("center", e); p = dict(lat=c["lat"], lon=c["lon"])
    name = t.get("name:en") or t["name"]
    if not plain(name).isascii(): continue
    name = " ".join(plain(name).split())[:40]
    if len(name) < 3 or name.isdigit() or not re.search("[A-Za-z]{3}", name): continue
    near = [(km(h, p) / reach(h["pop"]), h) for h in heads if abs(h["lat"] - p["lat"]) < .35 and km(h, p) <= reach(h["pop"])]
    if not near: continue
    h = min(near, key=lambda x: x[0])[1]
    k = re.sub("[^a-z]", "", name.lower())
    if k == re.sub("[^a-z]", "", h["name"].lower()): continue
    if any(km(p, q) < 3 for q in grid.get(k, [])): continue  # the same area drawn twice
    grid.setdefault(k, []).append(p)
    names = [v if (v := t.get("name:" + l, "").strip()) and re.fullmatch(f"[{SCRIPT[l]}\u200c\u200d .()0-9-]+", v) else "" for l in LANG]
    out.append((h, name, names, p))
out.sort(key=lambda x: (-x[0]["pop"], x[0]["name"], x[1]))
open("areas.tsv", "w", encoding="utf-8").write("".join("\t".join([n, *l, h["name"], h["state"], f'{p["lat"]:.3f}', f'{p["lon"]:.3f}']) + "\n" for h, n, l, p in out))
print(len(out), "areas in", len({id(h) for h, *_ in out}), "of", len(heads), "cities;", failed, "batches failed")
from collections import Counter
print(Counter(h["name"] for h, *_ in out).most_common(25))
