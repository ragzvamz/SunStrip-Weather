"""Builds the offline list of areas inside cities, from OpenStreetMap.
The result is a database under the Open Database Licence (ODbL), kept apart from places.tsv.
Run by the "Area list" workflow, after places.tsv exists."""
import json, math, re, unicodedata
LANG = ["hi", "te", "kn", "ta", "ml"]
SCRIPT = dict(hi="\u0900-\u097f", te="\u0c00-\u0c7f", kn="\u0c80-\u0cff", ta="\u0b80-\u0bff", ml="\u0d00-\u0d7f")
cities = []
for line in open("app/src/main/assets/places.tsv", encoding="utf-8"):
    f = line.rstrip("\n").split("\t")
    if int(f[9]) >= 100000: cities.append(dict(name=f[0], state=f[6], lat=float(f[7]), lon=float(f[8]), pop=int(f[9])))
reach = lambda p: 32 if p >= 4e6 else 24 if p >= 1.5e6 else 16 if p >= 5e5 else 10  # km
def km(a, b): return math.hypot((a["lat"] - b["lat"]) * 111.2, (a["lon"] - b["lon"]) * 111.2 * math.cos(math.radians(a["lat"])))
# Suburbs that GeoNames lists as cities of their own belong to the large city around them.
heads = [c for c in cities if c["pop"] >= 1e6 or not any(o["pop"] >= 4 * c["pop"] and km(c, o) < reach(o["pop"]) for o in cities)]
def middle(g):  # a point, or the middle of a drawn outline
    c = g["coordinates"]
    while isinstance(c[0], list) and isinstance(c[0][0], list): c = c[0]
    if not isinstance(c[0], list): c = [c]
    return dict(lon=(min(p[0] for p in c) + max(p[0] for p in c)) / 2, lat=(min(p[1] for p in c) + max(p[1] for p in c)) / 2)
items = []
for line in open("places.geojsonseq", encoding="utf-8"):
    e = json.loads(line.strip("\x1e\n ")); t = e["properties"]
    if t.get("name") and t.get("place") in ("suburb", "neighbourhood", "quarter", "village", "town", "locality"): items.append(dict(tags=t, center=middle(e["geometry"])))
print(len(items), "named places in OpenStreetMap")
plain = lambda s: "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.combining(c))
out, seen = [], []
RANK = dict(suburb=0, town=1, quarter=2, village=3, neighbourhood=4, locality=5)
grid = {}
for e in sorted(items, key=lambda e: RANK[e["tags"]["place"]]):
    t = e["tags"]; p = e["center"]
    name = t.get("name:en") or t["name"]
    if not plain(name).isascii(): continue
    name = " ".join(plain(name).split())[:40]
    if re.fullmatch(r"(?i)\d+(st|nd|rd|th)? *(a|b|c|d)? *(block|phase|stage|cross|main|lane|street|road|ward)|(block|phase|stage|ward)[ -]*(\d+|[a-z])", name): continue  # could be anywhere
    if len(name) < 3 or name.isdigit() or not re.search("[A-Za-z]{3}", name): continue
    near = [(km(h, p) / reach(h["pop"]), h) for h in heads if abs(h["lat"] - p["lat"]) < .3 and abs(h["lon"] - p["lon"]) < .4 and km(h, p) <= reach(h["pop"])]
    if not near: continue
    h = min(near, key=lambda x: x[0])[1]
    k = re.sub("[^a-z]", "", name.lower())
    if k == re.sub("[^a-z]", "", h["name"].lower()): continue
    if any(km(p, q) < 3 for q in grid.get(k, [])): continue  # the same area drawn twice
    grid.setdefault(k, []).append(p)
    names = [v if (v := t.get("name:" + l, "").strip()) and re.fullmatch(f"[{SCRIPT[l]}\u200c\u200d .()0-9-]+", v) else "" for l in LANG]
    out.append([h, name, names, p, RANK[t["place"]]])
# A name used twice in one city gets the nearest well-known area after it.
from collections import Counter
uses = Counter((id(h), n.lower()) for h, n, *_ in out)
known = [x for x in out if x[4] <= 3 and uses[(id(x[0]), x[1].lower())] == 1]
for x in [x for x in out if uses[(id(x[0]), x[1].lower())] > 1]:
    near = min((k for k in known if k[0] is x[0]), key=lambda k: km(k[3], x[3]), default=None)
    if near: x[2] = [f"{a} ({b})" if a and b else "" for a, b in zip(x[2], near[2])]; x[1] = f"{x[1]} ({near[1]})"
out.sort(key=lambda x: (-x[0]["pop"], x[0]["name"], x[1][0].isdigit(), x[1]))
open("areas.tsv", "w", encoding="utf-8").write("".join("\t".join([n, *l, h["name"], h["state"], f'{p["lat"]:.3f}', f'{p["lon"]:.3f}']) + "\n" for h, n, l, p, _ in out))
print(len(out), "areas in", len({id(h) for h, *_ in out}), "of", len(heads), "cities")
print(Counter(h["name"] for h, *_ in out).most_common(25))
