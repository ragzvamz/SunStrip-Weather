"""Builds the offline place list from GeoNames (CC BY 4.0). Run by the "Place list" workflow."""
import csv, io, json, urllib.request, zipfile, sys, unicodedata
def get(u, member):
    data = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "SunStrip place list"}), timeout=120).read()
    return zipfile.ZipFile(io.BytesIO(data)).read(member).decode("utf-8") if member else data.decode("utf-8")
LANG = ["hi", "te", "kn", "ta", "ml"]
csv.field_size_limit(10**9)
rows = lambda t: csv.reader(io.StringIO(t), delimiter="\t", quoting=csv.QUOTE_NONE)
B = "https://download.geonames.org/export/dump/"
states = {r[0][3:]: r[1] for r in rows(get(B + "admin1CodesASCII.txt", None)) if r[0].startswith("IN.")}
places = {}
for r in rows(get(B + "cities1000.zip", "cities1000.txt")):
    if r[8] == "IN" and r[7] not in ("PPLX", "PPLQ", "PPLH", "PPLW"):
        places[r[0]] = dict(name=r[1], ascii=r[2], lat=float(r[4]), lon=float(r[5]), pop=int(r[14] or 0), state=states.get(r[10], ""), l={}, also=set())
alt = zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(B + "alternatenames/IN.zip", timeout=300).read())).read("IN.txt").decode("utf-8")
for r in rows(alt):
    p = places.get(r[1])
    if not p: continue
    lang, name = r[2], r[3]; preferred = len(r) > 4 and r[4] == "1"; old = len(r) > 7 and r[7] == "1"
    if lang in LANG and not old and (preferred or lang not in p["l"]): p["l"][lang] = name
    elif lang in ("en", "") and name.isascii(): p["also"].add(name)
# Wikidata (CC0) knows many more names in Indian languages. Linked by GeoNames number.
import re, time, urllib.parse
SCRIPT = dict(hi="\u0900-\u097f", te="\u0c00-\u0c7f", kn="\u0c80-\u0cff", ta="\u0b80-\u0bff", ml="\u0d00-\u0d7f")
ok = lambda k, v: re.fullmatch(f"[{SCRIPT[k]}\u200c\u200d .()-]+", v) is not None
clean = lambda v: re.split(r"[,(]", v)[0].strip()
ids = sorted(places, key=lambda i: -places[i]["pop"]); found = 0
for n in range(0, len(ids), 250):
    q = "SELECT ?g ?l WHERE { VALUES ?g { %s } ?i wdt:P1566 ?g; rdfs:label ?l. FILTER(LANG(?l) IN ('hi','te','kn','ta','ml')) }" % " ".join(f'"{i}"' for i in ids[n:n + 250])
    for attempt in range(4):
        try:
            r = urllib.request.Request("https://query.wikidata.org/sparql", data=urllib.parse.urlencode({"query": q}).encode(), headers={"User-Agent": "SunStripPlaceList/1.0 (https://github.com/ragzvamz/SunStrip-Weather)", "Accept": "application/sparql-results+json"})
            data = json.load(urllib.request.urlopen(r, timeout=90)); break
        except Exception as e: print("retry", n, e); time.sleep(10 * (attempt + 1)); data = {"results": {"bindings": []}}
    for b in data["results"]["bindings"]:
        k, v = b["l"]["xml:lang"], clean(b["l"]["value"])
        if v and ok(k, v): places[b["g"]["value"]]["l"][k] = v; found += 1
    time.sleep(1)
print(found, "names from Wikidata")
for p in places.values(): p["l"] = {k: v for k, v in p["l"].items() if ok(k, v)}
DISTRICT = " जिला जिल्हा ज़िला నగరం జిల్లా ಜಿಲ್ಲೆ மாவட்டம் ജില്ല ".split()
for p in places.values(): p["l"] = {k: " ".join(w for w in v.split() if w not in DISTRICT) or v for k, v in p["l"].items()}
# Telugu, Kannada and Malayalam spell by sound with matching letters, so a missing name can be
# written from another of the three.
START = dict(te=0x0C00, kn=0x0C80, ml=0x0D00)
CHILLU = {"\u0d28": "\u0d7b", "\u0d30": "\u0d7c", "\u0d32": "\u0d7d", "\u0d33": "\u0d7e", "\u0d23": "\u0d7a"}
def rewrite(v, a, b):
    if a == "ml": v = "".join(next((c + "\u0d4d" for c, x in CHILLU.items() if x == ch), ch) for ch in v)
    out = "".join(chr(ord(c) - START[a] + START[b]) if START[a] <= ord(c) < START[a] + 0x80 else c for c in v)
    if b == "ml": out = re.sub("([\u0d28\u0d30\u0d32\u0d33\u0d23])\u0d4d(?=\\s|$)", lambda m: CHILLU[m[1]], out)
    return out if all(unicodedata.category(c) != "Cn" for c in out) else None
for p in places.values():
    for b, donors in dict(te=["kn"], kn=["te"], ml=["kn", "te"]).items():
        for a in donors:
            if b not in p["l"] and a in p["l"] and (x := rewrite(p["l"][a], a, b)): p["l"][b] = x; break
# The same place listed twice: keep the larger.
seen = {}
for i in ids:
    p = places[i]; key = (p["ascii"], p["state"])
    if key in seen and abs(seen[key]["lat"] - p["lat"]) < 0.3 and abs(seen[key]["lon"] - p["lon"]) < 0.3: seen[key]["l"] = {**p["l"], **seen[key]["l"]}; del places[i]
    else: seen[key] = p
plain = lambda s: "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.combining(c))
# Sizes that GeoNames has badly wrong: small places given the people of a whole district.
for p in places.values(): p["pop"] = min(p["pop"], {'Rasapudipalem': 5000, 'Kallakurichi': 52508, 'Hanjishart': 1000, 'Kanayannur': 1000, 'Nowrangapur': 29960, 'Gundupalaiyam': 5000}.get(plain(p["name"]), 10**9))
out = []
for p in sorted(places.values(), key=lambda p: -p["pop"]):
    name = plain(p["name"]); also = sorted(a for a in p["also"] | {p["ascii"]} if a.lower() != name.lower())[:8]
    out.append("\t".join([name, *[p["l"].get(k, "").replace("\t", " ") for k in LANG], p["state"], f'{p["lat"]:.3f}', f'{p["lon"]:.3f}', str(p["pop"]), "|".join(also)]))
open("places.tsv", "w", encoding="utf-8").write("\n".join(out) + "\n")
big = [p for p in places.values() if p["pop"] >= 100000]
print(len(out), "places,", sum(p["pop"] >= 15000 for p in places.values()), "above 15,000,", len(big), "above 100,000")
for k in LANG: print(k, f'{100 * sum(k in p["l"] for p in big) / len(big):.0f}% of the big ones;', "missing:", ", ".join(p["name"] for p in sorted(big, key=lambda p: -p["pop"]) if k not in p["l"])[:600])
