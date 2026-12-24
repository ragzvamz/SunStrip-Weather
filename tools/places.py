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
plain = lambda s: "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.combining(c))
out = []
for p in sorted(places.values(), key=lambda p: -p["pop"]):
    name = plain(p["name"]); also = sorted(a for a in p["also"] | {p["ascii"]} if a.lower() != name.lower())[:8]
    out.append("\t".join([name, *[p["l"].get(k, "").replace("\t", " ") for k in LANG], p["state"], f'{p["lat"]:.3f}', f'{p["lon"]:.3f}', str(p["pop"]), "|".join(also)]))
open("places.tsv", "w", encoding="utf-8").write("\n".join(out) + "\n")
big = [p for p in places.values() if p["pop"] >= 100000]
print(len(out), "places,", sum(p["pop"] >= 15000 for p in places.values()), "above 15,000,", len(big), "above 100,000")
for k in LANG: print(k, f'{100 * sum(k in p["l"] for p in big) / len(big):.0f}% of the big ones;', "missing:", ", ".join(p["name"] for p in sorted(big, key=lambda p: -p["pop"]) if k not in p["l"])[:600])
