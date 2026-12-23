#!/usr/bin/env python3
"""Writes the synthetic test fixtures in core/src/test/resources/fixtures (see the README there).

    python3 tools/fixtures/make_fixtures.py

Everything is made up and lies in the Atlantic (10° N, 30° W): no real track, ride or byway. Run it only to change a
fixture on purpose, and check in the result; the tests read the files, not this script. Needs Pillow.
"""
import json, math, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "core/src/test/resources/fixtures"
sys.path.insert(0, str(ROOT / "tools/overlays"))
import build_pack

LAT0, LON0 = 10.0, -30.0
M = 111_195.0


def pos(x, y):
    """Meters east and north of the origin as (lat, lon)."""
    return LAT0 + y / M, LON0 + x / (M * math.cos(math.radians(LAT0)))


def walk(corners, step):
    """Points every [step] m along the corners, all corners included."""
    out = [corners[0]]
    for (ax, ay), (bx, by) in zip(corners, corners[1:]):
        n = max(1, round(math.hypot(bx - ax, by - ay) / step))
        out += [(ax + (bx - ax) * i / n, ay + (by - ay) * i / n) for i in range(1, n + 1)]
    return out


# East 2000 m, north 1500 m, west 2000 m, south 1000 m = 6500 m
LOOP = [(0, 0), (2000, 0), (2000, 1500), (0, 1500), (0, 500)]
GPX = '<?xml version="1.0" encoding="UTF-8"?>\n<gpx version="1.1" creator="Northstar test fixture" xmlns="http://www.topografix.com/GPX/1/1">\n'


def track():
    pts = walk(LOOP, 25)
    lines = []
    for i, (x, y) in enumerate(pts):
        along = i * 25
        ele = 100 + 80 * along / 3500 if along <= 3500 else 180 - 60 * (along - 3500) / 3000
        lat, lon = pos(x, y)
        lines.append(f'<trkpt lat="{lat:.7f}" lon="{lon:.7f}"><ele>{ele:.1f}</ele></trkpt>')
    lat, lon = pos(500, -300)
    return (GPX + "<metadata><name>Fixture loop</name></metadata>\n"
            f'<wpt lat="{lat:.7f}" lon="{lon:.7f}"><name>Fixture fuel</name><sym>Gas Station</sym></wpt>\n'
            "<trk><name>Fixture loop</name><trkseg>\n" + "\n".join(lines) + "\n</trkseg></trk></gpx>\n")


def ride():
    """A recording at 10 m/s: leaves the loop at 1500 m, up to 400 m away, back at 1800 m, on to 2800 m. Two GPS jumps of 80 m."""
    pts = walk([(0, 0), (1500, 0), (1500, -400), (1800, 0), (2000, 0), (2000, 800)], 10)
    for i in (40, 90):
        pts[i] = (pts[i][0], pts[i][1] + 80)
    lines = []
    for i, (x, y) in enumerate(pts):
        lat, lon = pos(x, y)
        lines.append(f'<trkpt lat="{lat:.7f}" lon="{lon:.7f}"><ele>100.0</ele><time>2026-06-01T08:{i // 60:02d}:{i % 60:02d}Z</time></trkpt>')
    return (GPX + "<metadata><name>Fixture ride</name></metadata>\n<trk><name>Fixture ride</name><trkseg>\n"
            + "\n".join(lines) + "\n</trkseg></trk></gpx>\n")


def map_data():
    """What the offline map would say around the loop."""
    def way(tags, *corners):
        return {"tags": tags, "points": [[round(v, 7) for v in pos(*c)] for c in corners]}

    def node(tags, x, y):
        return {"tags": tags, "at": [round(v, 7) for v in pos(x, y)]}

    return {
        "ways": [
            way({"highway": "tertiary", "surface": "asphalt"}, (0, 3), (2000, 3)),
            way({"highway": "track", "tracktype": "grade2"}, (2000, 0), (2000, 1500)),
            way({"highway": "track", "tracktype": "grade4"}, (2000, 1500), (800, 1500)),
            way({"highway": "path"}, (800, 1500), (0, 1500)),
            way({"highway": "residential"}, (1000, -200), (1000, 200)),  # crosses the first leg
            way({"highway": "path"}, (1300, 9), (1300, 200)),  # ends beside the first leg
        ],
        "nodes": [
            node({"barrier": "gate"}, 2000, 700),
            node({"ford": "yes"}, 1400, 1500),
            node({"barrier": "bollard"}, 1300, 9),  # on the side path, not in the way
        ],
    }


BYWAYS = [  # route, type, note, line
    ("F/1", "BOAT", "", [(200, 0), (600, 0)]),
    ("F/1", "BOAT", "", [(640, 0), (900, 0)]),  # short gap: one stretch with the line before
    ("F/2", "BOAT", "", [(1120, -300), (1120, 300)]),  # only crosses the loop
    ("F/3", "BOAT", "", [(1300, 0), (1500, 0)]),
    ("F/3", "BOAT", "", [(1700, 0), (1900, 0)]),  # long gap: a stretch of its own
    ("F/4", "BOAT", "", [(2000, 100), (2000, 1400)]),
    ("F/5", "BOAT", "The order prohibits use of this route by any motor vehicle", [(1900, 1500), (100, 1500)]),  # closed
    ("F/6", "BR", "", [(0, 1400), (0, 600)]),  # a bridleway, never shown
]
DATASET = {
    "typeField": "ROW_TYPE", "routeFields": ["ROUTENO"], "noteField": "NOTE", "types": ["BOAT"], "color": "#AEEA00",
    "closed": [{"name": "Fixture lane", "routes": ["F/5"], "status": "permanent", "source": "made up"}],
}


def kml():
    out = ['<?xml version="1.0" encoding="UTF-8"?>', '<kml xmlns="http://www.opengis.net/kml/2.2"><Document>']
    for route, kind, note, line in BYWAYS:
        coords = " ".join(f"{lon:.7f},{lat:.7f}" for lat, lon in (pos(*p) for p in line))
        data = "".join(f'<Data name="{k}"><value>{v}</value></Data>' for k, v in (("ROUTENO", route), ("ROW_TYPE", kind), ("NOTE", note)))
        out.append(f"<Placemark><ExtendedData>{data}</ExtendedData><LineString><coordinates>{coords}</coordinates></LineString></Placemark>")
    return "\n".join(out + ["</Document></kml>", ""])


def tiles(kml_file, dataset):
    """The tiles of the last zoom level as the real pack builder draws them: x, y, PNG."""
    lines = build_pack.without_closed(build_pack.read_lines(kml_file, dataset), dataset["closed"], {})
    color = tuple(int(dataset["color"][i:i + 2], 16) for i in (1, 3, 5)) + (255,)
    return build_pack.render([[build_pack.merc(*p) for p in l] for l in lines], color, build_pack.MAX_ZOOM)


def main():
    byways = OUT / "byways"
    byways.mkdir(parents=True, exist_ok=True)
    (OUT / "loop.gpx").write_text(track(), "utf-8", newline="\n")
    (OUT / "loop-ride.gpx").write_text(ride(), "utf-8", newline="\n")
    (OUT / "loop-map.json").write_text(json.dumps(map_data(), indent=1) + "\n", "utf-8", newline="\n")
    (byways / "byways.kml").write_text(kml(), "utf-8", newline="\n")
    (byways / "dataset.json").write_text(json.dumps(DATASET, indent=1) + "\n", "utf-8", newline="\n")
    for old in byways.glob("tile-*.png"):
        old.unlink()
    for x, y, png in tiles(byways / "byways.kml", DATASET):
        (byways / f"tile-{build_pack.MAX_ZOOM}-{x}-{y}.png").write_bytes(png)


if __name__ == "__main__":
    main()
