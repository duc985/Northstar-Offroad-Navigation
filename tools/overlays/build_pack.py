#!/usr/bin/env python3
"""Builds the tile packs of the module "Region overlays" from open rights-of-way data (KML).

    python3 tools/overlays/build_pack.py uk-hampshire --kml original.kml --out ../northstar-overlays

Per dataset (datasets.json, with the license approval): keep only the wanted types, leave out routes that are known to
be closed ("closed", each with its source), drop double lines, draw transparent PNG tiles, leave empty tiles out, write
packs/<key>-<checksum>.mbtiles and manifest.json (read by core overlay/OverlayPack.kt) into a checkout of the public
repository northstar-overlays, from where the app downloads them. Copy manifest.json to
modules/overlays/src/main/assets/overlays/ before a release: it is the list the app knows without a network.
A dataset of several authorities ("files") takes a folder with one <code>.kml per authority as --kml.
Needs Python 3.10+ and Pillow. Downloads nothing: the KML is passed in and must match the approved checksum.
"""
import argparse, datetime, hashlib, io, json, math, re, sqlite3, sys
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image, ImageDraw

KML = "{http://www.opengis.net/kml/2.2}"
MIN_ZOOM, MAX_ZOOM, TILE = 8, 14, 512
SCALE = 2  # drawn larger, then scaled down: smooth edges
CASING = (20, 40, 0, 255)
# line and casing width in tile pixels per zoom: the overview needs thin lines, else byways close together run into one
WIDTH = {8: (3, 5), 9: (3, 6), 10: (4, 7), 11: (5, 9), 12: (6, 10), 13: (7, 12), 14: (8, 13)}


def approved(key):
    sets = json.loads((Path(__file__).parent / "datasets.json").read_text("utf-8"))
    d = sets.get(key) or sys.exit(f"{key}: not in datasets.json")
    a = d.get("approval") or {}
    if not all(a.get(k) for k in ("licenseUrl", "evidence", "checked", "approvedFor")):
        sys.exit(f"{key}: no complete license approval - nothing is built")
    return d


def fields(placemark):
    """Attributes of a placemark: SimpleData (original files) or Data/value (files converted by rowmaps)."""
    d = {e.get("name"): e.text for e in placemark.iter(KML + "SimpleData")}
    d.update((e.get("name"), e.findtext(KML + "value")) for e in placemark.iter(KML + "Data"))
    return d


# "prohibits use of this route by any motor vehicle", but not "... having three or more wheels" or "... except motorcycles"
FULL_BAN = re.compile(r"prohibits?\b.*\b(motor(ised)? vehicles?|all vehicles|any vehicles|all users)", re.I | re.S)
PARTIAL_BAN = re.compile(r"wheels|exc?ept motor", re.I)


def read_lines(path, d, prefix=""):
    """Lines of the wanted types as (route id, points). The route id is the value of routeField, with [prefix] before it."""
    lines, types = [], set(d["types"])
    for _, p in ET.iterparse(path):
        if p.tag != KML + "Placemark":
            continue
        f = fields(p)
        if f.get(d["typeField"]) in types:
            route = prefix + "|".join(f.get(k) or "" for k in d["routeFields"])
            for ls in p.iter(KML + "LineString"):
                pts = tuple(tuple(map(float, q.split(",")[:2])) for q in ls.find(KML + "coordinates").text.split())
                if len(pts) > 1:
                    lines.append((route, pts, f.get(d.get("noteField")) or ""))
        p.clear()
    return lines


def without_closed(lines, closed, still_open):
    """Every open line once. Stops when an entry of [closed] matches nothing or the data name a closure that is in neither list."""
    routes = {route for c in closed for route in c["routes"]}
    if missing := routes - {route for route, _, _ in lines}:
        sys.exit(f"closed routes not in the data: {sorted(missing)}")
    if unlisted := {r for r, _, note in lines if r not in routes and r not in still_open and FULL_BAN.search(note) and not PARTIAL_BAN.search(note)}:
        sys.exit(f"the data name a closure for motor vehicles, but it is not listed as closed: {sorted(unlisted)}")
    shut = {pts for route, pts, _ in lines if route in routes}
    shut |= {pts[::-1] for pts in shut}
    print(f"left out as closed: {len(routes)} routes, {sum(map(length_m, {min(p, p[::-1]) for p in shut})) / 1000:.1f} km")
    return list(dict.fromkeys(pts for _, pts, _ in lines if pts not in shut))


def checked(path, sha256):
    sha = hashlib.sha256(path.read_bytes()).hexdigest()
    if sha != sha256:
        sys.exit(f"{path}: not the approved file (sha256 {sha}) - check license, date and closures again, then update datasets.json")
    return path


def merc(lon, lat):
    return (lon + 180) / 360, (1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2


def length_m(line):
    return sum(math.hypot((b[0] - a[0]) * 111320 * math.cos(math.radians(a[1])), (b[1] - a[1]) * 111320) for a, b in zip(line, line[1:]))


def render(lines, color, z):
    """Yields (x, y, png) of every tile with something on it."""
    n = 1 << z
    w, casing = WIDTH[z]
    margin = casing / TILE
    tiles = {}
    for line in lines:
        pts = [(x * n, y * n) for x, y in line]
        hit = set()
        for (ax, ay), (bx, by) in zip(pts, pts[1:]):
            for tx in range(math.floor(min(ax, bx) - margin), math.floor(max(ax, bx) + margin) + 1):
                for ty in range(math.floor(min(ay, by) - margin), math.floor(max(ay, by) + margin) + 1):
                    hit.add((tx, ty))
        for t in hit:
            tiles.setdefault(t, []).append(pts)
    px = TILE * SCALE
    for (tx, ty), group in sorted(tiles.items()):
        img = Image.new("RGBA", (px, px), CASING[:3] + (0,))
        d = ImageDraw.Draw(img)
        local = [[((x - tx) * px, (y - ty) * px) for x, y in pts] for pts in group]
        for width, col in ((casing, CASING), (w, color)):
            r = width * SCALE / 2
            for pts in local:
                d.line(pts, fill=col, width=width * SCALE, joint="curve")
                for x, y in (pts[0], pts[-1]):
                    d.ellipse((x - r, y - r, x + r, y + r), fill=col)
        img = img.resize((TILE, TILE), Image.LANCZOS)
        if img.getchannel("A").getextrema()[1] < 8:
            continue
        buf = io.BytesIO()
        img.quantize(64, method=Image.Quantize.FASTOCTREE).save(buf, "PNG", optimize=True)
        yield tx, ty, buf.getvalue()


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("key")
    ap.add_argument("--kml", required=True, type=Path)
    ap.add_argument("--out", required=True, type=Path)
    args = ap.parse_args()
    d = approved(args.key)
    if "files" in d:
        lines = [l for f in d["files"] for l in read_lines(checked(args.kml / f"{f['code']}.kml", f["sha256"]), d, f["code"] + "|")]
    else:
        lines = read_lines(checked(args.kml, d["sha256"]), d)
    lines = without_closed(lines, d["closed"], d.get("stillOpen", {}))
    if not lines:
        sys.exit("no lines of the wanted types")
    lons, lats = [p[0] for l in lines for p in l], [p[1] for l in lines for p in l]
    print(f"{len(lines)} lines, {sum(map(length_m, lines)) / 1000:.0f} km")

    packs = args.out / "packs"
    packs.mkdir(parents=True, exist_ok=True)
    file = packs / f"{args.key}.mbtiles"
    file.unlink(missing_ok=True)
    db = sqlite3.connect(file)
    db.executescript("CREATE TABLE metadata(name TEXT, value TEXT); CREATE TABLE tiles(zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB);"
                     "CREATE UNIQUE INDEX tile_index ON tiles(zoom_level, tile_column, tile_row);")
    db.executemany("INSERT INTO metadata VALUES(?,?)", {
        "name": f"{d['title']}: {d['region']}", "format": "png", "type": "overlay", "minzoom": MIN_ZOOM, "maxzoom": MAX_ZOOM,
        "bounds": f"{min(lons)},{min(lats)},{max(lons)},{max(lats)}", "attribution": d["attribution"],
    }.items())
    color = tuple(int(d["color"][i:i + 2], 16) for i in (1, 3, 5)) + (255,)
    projected = [[merc(*p) for p in l] for l in lines]
    for z in range(MIN_ZOOM, MAX_ZOOM + 1):
        count = size = 0
        for x, y, png in render(projected, color, z):
            db.execute("INSERT INTO tiles VALUES(?,?,?,?)", (z, x, (1 << z) - 1 - y, png))
            count, size = count + 1, size + len(png)
        print(f"zoom {z}: {count} tiles, {size / 1e6:.2f} MB")
    db.commit()
    db.execute("VACUUM")
    db.close()

    data = file.read_bytes()
    pack = {"key": args.key, **{k: d[k] for k in ("title", "region", "kind", "source", "dataDate", "license", "attribution", "color", "lineLabel")},
            "minZoom": MIN_ZOOM, "maxZoom": MAX_ZOOM, "tilePx": TILE, "bytes": len(data), "sha256": hashlib.sha256(data).hexdigest(),
            "bounds": [min(lats), min(lons), max(lats), max(lons)]}
    if d.get("note"):
        pack["note"] = d["note"]
    # The checksum in the name: a list and a pack of different dates never meet
    for old in packs.glob(f"{args.key}-{'[0-9a-f]' * 12}.mbtiles"):
        old.unlink()
    file = file.rename(packs / f"{args.key}-{pack['sha256'][:12]}.mbtiles")
    manifest = args.out / "manifest.json"
    others = [p for p in json.loads(manifest.read_text("utf-8"))["packs"] if p["key"] != args.key] if manifest.exists() else []
    manifest.write_text(json.dumps({"version": 1, "updated": datetime.date.today().isoformat(), "packs": others + [pack]}, ensure_ascii=False, indent=1), "utf-8")
    print(f"{file}: {len(data) / 1e6:.2f} MB")


if __name__ == "__main__":
    main()
