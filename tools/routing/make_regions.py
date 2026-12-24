#!/usr/bin/env python3
"""Writes modules/brouter/src/main/assets/brouter/regions.txt: which routing files (5°×5°) a country or US state needs.

    npm pack world-atlas@2.0.2 us-atlas@3.0.1        # borders: Natural Earth / US Census Bureau, both public domain
    (unpack both into one folder: <geo>/world-atlas, <geo>/us-atlas)
    curl -o list.html https://brouter.de/brouter/segments4/
    python3 tools/routing/make_regions.py <geo> list.html

Needs shapely. Lines: "tile <name> <MB>" and "region <name>|<tile> <tile> …". The sizes are only shown before a
download ("about 200 MB"), so they need no refresh with every release.
"""
import json, math, re, sys
from pathlib import Path

from shapely import make_valid
from shapely.geometry import box, shape

OUT = Path(__file__).resolve().parents[2] / "modules/brouter/src/main/assets/brouter/regions.txt"
SKIP = {"Antarctica", "United States of America", "Russia", "Canada", "Fiji"}  # states instead, or "Files for the map area"
NAMES = {                                       # the border data abbreviates
    "Antigua and Barb.": "Antigua and Barbuda", "Bosnia and Herz.": "Bosnia and Herzegovina", "Cayman Is.": "Cayman Islands",
    "Central African Rep.": "Central African Republic", "Cook Is.": "Cook Islands", "Dem. Rep. Congo": "DR Congo",
    "Dominican Rep.": "Dominican Republic", "Eq. Guinea": "Equatorial Guinea", "Faeroe Is.": "Faroe Islands",
    "Falkland Is.": "Falkland Islands", "Fr. Polynesia": "French Polynesia", "N. Cyprus": "Northern Cyprus",
    "S. Sudan": "South Sudan", "Solomon Is.": "Solomon Islands", "St. Vin. and Gren.": "St. Vincent and the Grenadines",
    "W. Sahara": "Western Sahara",
}
MAX_AWAY = 12.0      # degrees from the main part: farther islands and overseas territories are left out
MIN_SHARE = 0.004    # of the area: a sliver of a country in one more tile isn't worth 200 MB


def topojson(path, name):
    t = json.loads(Path(path).read_text())
    (sx, sy), (tx, ty) = t["transform"]["scale"], t["transform"]["translate"]
    arcs = []
    for arc in t["arcs"]:
        x = y = 0
        pts = []
        for dx, dy in arc:
            x, y = x + dx, y + dy
            pts.append((x * sx + tx, y * sy + ty))
        arcs.append(pts)

    def ring(indexes):
        out = []
        for i in indexes:
            pts = arcs[i] if i >= 0 else arcs[~i][::-1]
            out += pts[1:] if out else pts
        return out

    for g in t["objects"][name]["geometries"]:
        polygons = [g["arcs"]] if g["type"] == "Polygon" else g.get("arcs", [])
        rings = [[r for r in map(ring, p) if len(r) > 3] for p in polygons]
        geo = make_valid(shape({"type": "MultiPolygon", "coordinates": [r for r in rings if r]}))
        yield g["properties"]["name"], geo


def tiles(geo, sizes):
    parts = [p for p in getattr(geo, "geoms", [geo]) if p.area > 0]
    if not parts:
        return []
    main = max(parts, key=lambda p: p.area)
    parts = [p for p in parts if p.distance(main) <= MAX_AWAY]
    area = sum(p.area for p in parts)
    share = {}
    for p in parts:
        x0, y0, x1, y1 = p.bounds
        for lat in range(math.floor(y0 / 5) * 5, math.floor(y1 / 5) * 5 + 1, 5):
            for lon in range(math.floor(x0 / 5) * 5, math.floor(x1 / 5) * 5 + 1, 5):
                name = f"{'E' if lon >= 0 else 'W'}{abs(lon)}_{'N' if lat >= 0 else 'S'}{abs(lat)}"
                if name in sizes:
                    share[name] = share.get(name, 0) + p.intersection(box(lon, lat, lon + 5, lat + 5)).area / area
    return [n for n, s in share.items() if s >= MIN_SHARE]


def main(geo, listing):
    sizes = {}
    for line in Path(listing).read_text().splitlines():
        m = re.search(r">([EW]\d+_[NS]\d+)\.rd5<.*?(\d+)\s*$", line)
        if m:
            sizes[m[1]] = max(1, round(int(m[2]) / 1e6))
    regions = {NAMES.get(n, n): tiles(g, sizes) for n, g in topojson(f"{geo}/world-atlas/countries-50m.json", "countries") if n not in SKIP}
    regions |= {f"USA: {n}": tiles(g, sizes) for n, g in topojson(f"{geo}/us-atlas/states-10m.json", "states")}
    lines = [f"tile {n} {mb}" for n, mb in sorted(sizes.items())]
    lines += [f"region {n}|{' '.join(sorted(t))}" for n, t in sorted(regions.items()) if t]
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(len(sizes), "tiles,", sum(map(bool, regions.values())), "regions")


main(*sys.argv[1:])
