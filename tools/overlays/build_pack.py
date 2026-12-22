#!/usr/bin/env python3
"""Builds the tile packs of the module "Region overlays" from open rights-of-way data (KML).

    python3 tools/overlays/build_pack.py uk-hampshire --kml original.kml --out app/src/overlaytest/assets/overlays

Per dataset (datasets.json, with the license approval): keep only the wanted types, drop double lines, draw
transparent PNG tiles, leave empty tiles out, write <key>.mbtiles and manifest.json (read by core overlay/OverlayPack.kt).
Needs Python 3.10+ and Pillow. Downloads nothing: the KML is passed in and must match the approved checksum.
"""
import argparse, hashlib, io, json, math, sqlite3, sys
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


def read_lines(path, field, types):
    """Lines of the wanted types as lists of (lon, lat), every line once."""
    seen, lines, types = set(), [], set(types)
    for _, p in ET.iterparse(path):
        if p.tag != KML + "Placemark":
            continue
        if next((s.text for s in p.iter(KML + "SimpleData") if s.get("name") == field), None) in types:
            for ls in p.iter(KML + "LineString"):
                pts = tuple(tuple(map(float, q.split(",")[:2])) for q in ls.find(KML + "coordinates").text.split())
                if len(pts) > 1 and pts not in seen:
                    seen.add(pts)
                    lines.append(pts)
        p.clear()
    return lines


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
    ap.add_argument("--demo", action="store_true", help="add the longest line for a simulated ride (test packs)")
    args = ap.parse_args()
    d = approved(args.key)
    sha = hashlib.sha256(args.kml.read_bytes()).hexdigest()
    if sha != d["sha256"]:
        sys.exit(f"{args.key}: the data is not the approved file (sha256 {sha}) - check license and date again, then update datasets.json")
    lines = read_lines(args.kml, d["typeField"], d["types"])
    if not lines:
        sys.exit("no lines of the wanted types")
    lons, lats = [p[0] for l in lines for p in l], [p[1] for l in lines for p in l]
    print(f"{len(lines)} lines, {sum(map(length_m, lines)) / 1000:.0f} km")

    args.out.mkdir(parents=True, exist_ok=True)
    file = args.out / f"{args.key}.mbtiles"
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
    if args.demo:
        pack["demo"] = [[lat, lon] for lon, lat in max(lines, key=length_m)][:2000]
    manifest = args.out / "manifest.json"
    others = [p for p in json.loads(manifest.read_text("utf-8"))["packs"] if p["key"] != args.key] if manifest.exists() else []
    manifest.write_text(json.dumps({"version": 1, "packs": others + [pack]}, ensure_ascii=False, indent=1), "utf-8")
    print(f"{file}: {len(data) / 1e6:.2f} MB")


if __name__ == "__main__":
    main()
