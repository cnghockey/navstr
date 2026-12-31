#!/usr/bin/env python3
"""Writes app/src/main/assets/france.json: what the app knows about driving in France (SPEC 5.10).

    tools/france/build_france.py [--out app/src/main/assets/france.json]

- radars: the fixed radars of the Ministry of the Interior's yearly list, Licence Ouverte 2.0. The app
  adds those that OpenStreetMap does not have. It never shows one (RadarLaw).
- gantries: the tolls with no barrier, highway=toll_gantry on OpenStreetMap, for the companies in
  OPERATORS only. One mapped somewhere else is printed, so a new one is seen.
- zones: the low-emission zones of the national base (BNZFE, ODbL), with the ones it lacks from the
  supplement published beside it on transport.data.gouv.fr. Outlines are simplified to about 40 m.

Run it before a release and read what it prints: a file that shrinks, a rule that does not parse and a
zone with no name stop it.
"""
import argparse
import csv
import datetime
import io
import json
import math
import re
import sys
import urllib.parse
import urllib.request

UA = {"User-Agent": "road-data/1.0"}
RADARS = "https://www.data.gouv.fr/api/1/datasets/liste-des-radars-fixes-en-france/"
OVERPASS = "https://overpass-api.de/api/interpreter"
ZONES = "https://transport.data.gouv.fr/api/datasets"
ZONE_BASE = "https://transport.data.gouv.fr/resources/79567/download"
ZONE_MORE = ["https://transport.data.gouv.fr/resources/84330/download"]

# The roads with no barrier: where their gantries are, and the site that takes the money. The name a
# driver knows is the road's; one site can take the money of several.
OPERATORS = {
    "A13": dict(pay="https://www.sanef.com/", box=(48.95, -0.6, 49.6, 1.8)),
    "A14": dict(pay="https://www.sanef.com/", box=(48.85, 2.0, 48.95, 2.25)),
    "A4": dict(pay="https://www.sanef.com/", box=(49.0, 6.3, 49.3, 6.7)),
    "A79": dict(pay="https://paiement.aliae.com/fr/", box=(46.2, 2.7, 46.7, 4.2)),
    "A69": dict(pay="https://www.atosca.fr/", box=(43.4, 1.5, 43.8, 2.4)),
}

# The zone's city, by the start of its id: the SIREN of who made the rule.
CITIES = {
    "200054781": "Paris", "200046977": "Lyon", "200054807": "Marseille", "243100518": "Toulouse", "243300316": "Bordeaux",
    "243400017": "Montpellier", "200040715": "Grenoble", "2000234140": "Rouen", "200023414": "Rouen", "246700488": "Strasbourg", "67482": "Strasbourg",
    "67212": "Strasbourg", "67447": "Strasbourg", "67365": "Strasbourg", "200067213": "Reims", "245400676": "Nancy", "244400404": "Nantes",
    "243500139": "Rennes", "242100410": "Dijon", "246300701": "Clermont-Ferrand", "244200770": "Saint-Étienne", "244900015": "Angers",
    "200011773": "Annemasse", "200066793": "Annecy", "200030195": "Nice",
}
NUMBERED = "Annecy"  # its features are numbered 1 to 4
KINDS = {"car": "vp", "van": "vul", "truck": "pl", "two": "deux_rm"}
DAYS = ["Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"]


def get(url, data=None, timeout=120):
    return urllib.request.urlopen(urllib.request.Request(url, data=data, headers=UA), timeout=timeout).read()


def radars():
    files = [r for r in json.loads(get(RADARS))["resources"] if r["format"] == "csv"]
    newest = max(files, key=lambda r: r["last_modified"])
    print("radars:", newest["title"], newest["last_modified"][:10])
    out = []
    for row in list(csv.reader(io.StringIO(get(newest["url"]).decode("latin-1")), delimiter=";"))[1:]:
        try:
            lat, lng = float(row[4].replace(",", ".")), float(row[5].replace(",", "."))
        except (ValueError, IndexError):
            continue
        if 41 < lat < 51.6 and -5.5 < lng < 9.8:
            out.append((round(lat, 5), round(lng, 5)))
    out = sorted(set(out))
    assert len(out) > 2800, len(out)
    return out, newest["last_modified"][:10]


def gantries():
    """[road, lat, lng, the road's direction there in degrees, 0 to 179]. The direction keeps a road that
    crosses under the motorway from counting as a drive through the gantry."""
    ask = ('[out:json][timeout:90];area["ISO3166-1"="FR"][admin_level=2]->.f;node(area.f)[highway=toll_gantry]->.g;'
           ".g out;way(bn.g)[highway];out geom;")
    found = json.loads(get(OVERPASS, urllib.parse.urlencode({"data": ask}).encode()))["elements"]
    ways = [e for e in found if e["type"] == "way"]
    out = []
    for e in (x for x in found if x["type"] == "node"):
        who = [k for k, o in OPERATORS.items() if o["box"][0] < e["lat"] < o["box"][2] and o["box"][1] < e["lon"] < o["box"][3]]
        if not who:
            print("  a gantry of nobody we know:", e["lat"], e["lon"], e.get("tags"))
            continue
        w = next((w for w in ways if e["id"] in w["nodes"]), None)
        if w is None:
            print("  a gantry on no road, left out:", e["lat"], e["lon"])
            continue
        i = w["nodes"].index(e["id"])
        a, b = w["geometry"][max(0, i - 1)], w["geometry"][min(len(w["nodes"]) - 1, i + 1)]
        turn = math.degrees(math.atan2((b["lon"] - a["lon"]) * math.cos(math.radians(e["lat"])), b["lat"] - a["lat"]))
        out.append([who[0], round(e["lat"], 5), round(e["lon"], 5), round(turn) % 180])
    assert len(out) >= 55 and {g[0] for g in out} == set(OPERATORS), len(out)
    return sorted(out)


def hours(text, where):
    """The rule's days (a bit each, Monday first) and its minutes, or every hour of every day."""
    t = (text or "").replace(" ", "")
    if not t or t == "NC" or t == "Mo-Su" or t.startswith(("24/7", "00:00-24:00")):
        return 127, [[0, 1440]]
    if t[0].isdigit():
        t = "Mo-Su:" + t  # hours with no days: every day
    m = re.match(r"^([A-Z][a-z])-([A-Z][a-z]):?((?:\d{1,2}:\d\d-\d{1,2}:\d\d,?)+)(;.*)?$", t)
    if not m:
        sys.exit(f"hours not understood in {where}: {text}")
    a, b = DAYS.index(m[1]), DAYS.index(m[2])
    spans = [[int(x) * 60 + int(y), int(z) * 60 + int(w)] for x, y, z, w in re.findall(r"(\d{1,2}):(\d\d)-(\d{1,2}):(\d\d)", m[3])]
    return sum(1 << d for d in range(a, b + 1)), spans


def simplify(ring, tol):
    """Douglas-Peucker, [tol] in degrees of latitude."""
    k = math.cos(math.radians(ring[0][1]))
    keep = {0, len(ring) - 1}
    far = max(range(len(ring)), key=lambda i: math.hypot((ring[i][0] - ring[0][0]) * k, ring[i][1] - ring[0][1]))
    keep.add(far)
    stack = [(0, far), (far, len(ring) - 1)]
    while stack:
        a, b = stack.pop()
        best, at = tol, -1
        ax, ay, bx, by = ring[a][0] * k, ring[a][1], ring[b][0] * k, ring[b][1]
        for i in range(a + 1, b):
            px, py = ring[i][0] * k, ring[i][1]
            l2 = (bx - ax) ** 2 + (by - ay) ** 2
            u = 0 if l2 == 0 else max(0, min(1, ((px - ax) * (bx - ax) + (py - ay) * (by - ay)) / l2))
            d = math.hypot(px - ax - u * (bx - ax), py - ay - u * (by - ay))
            if d > best:
                best, at = d, i
        if at >= 0:
            keep.add(at)
            stack += [(a, at), (at, b)]
    return [ring[i] for i in sorted(keep)]


def zones():
    features = {}
    for url in [ZONE_BASE, *ZONE_MORE]:
        for f in json.loads(get(url))["features"]:
            features[str(f["properties"]["id"])] = f
    today = datetime.date.today().isoformat()
    out = []
    for key, f in sorted(features.items()):
        p = f["properties"]
        head = key.split("-")[0]
        city = NUMBERED if len(key) == 1 else CITIES.get(head)
        if city is None:
            sys.exit(f"a zone with no name: {key} at {p.get('geo_point_2d')}")
        if (p.get("date_fin") or "9999") < today:
            continue
        rules = {}
        for ours, theirs in KINDS.items():
            worst = p.get(theirs + "_critair")
            if worst:
                days, spans = hours(p.get(theirs + "_horaires"), key)
                rules[ours] = {"from": worst, "days": days, "minutes": spans}
        if not rules:
            continue
        g = f["geometry"]
        polys = g["coordinates"] if g["type"] == "MultiPolygon" else [g["coordinates"]]
        # The outer rings only: a hole is a motorway left out, and driving around in one still means being in the city.
        rings = [simplify(r[0], 0.00036) for r in polys]
        rings = [[c for x, y in r for c in (round(y, 4), round(x, 4))] for r in rings if len(r) > 3]
        out.append({"id": key, "city": city, "since": (p.get("date_debut") or "")[:10], "until": (p.get("date_fin") or "")[:10], "rules": rules, "rings": rings})
        print("  zone", key, city, out[-1]["since"], out[-1]["until"], {k: v["from"] for k, v in rules.items()}, sum(len(r) // 2 for r in rings), "points")
    assert len({z["city"] for z in out}) >= 15
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="app/src/main/assets/france.json")
    a = ap.parse_args()
    spots, dated = radars()
    data = {
        "made": datetime.date.today().isoformat(), "radarsDated": dated,
        "radars": [c for s in spots for c in s],
        "tolls": {k: o["pay"] for k, o in OPERATORS.items()}, "gantries": gantries(), "zones": zones(),
    }
    text = json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    with open(a.out, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    print(f"{len(spots)} radars, {len(data['gantries'])} gantries, {len(data['zones'])} zones, {len(text) // 1000} KB")


if __name__ == "__main__":
    main()
