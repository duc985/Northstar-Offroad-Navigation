#!/usr/bin/env python3
"""Finds byways that OpenStreetMap marks as closed to motorcycles - hints for the "closed" lists in datasets.json.

    python3 tools/overlays/osm_closures.py segments.parquet uk-wiltshire --kml <folder>

segments.parquet: road segments with access_restrictions of the Overture Maps transportation theme (made from OpenStreetMap,
ODbL), cut to the region. A route is printed when most of it runs along segments where motorcycles are denied, all year or
in a season. Council orders come first; this only adds what they do not say. Needs pyarrow and shapely.
"""
import argparse, collections, math, sys
from pathlib import Path
from build_pack import approved, checked, read_lines

M = 111320
NEAR_M, STEP_M = 12, 25


def denied(rules):
    """'all year', a season like 'Oct-Apr', or None = open to motorcycles. Contradictions count as closed."""
    found = collections.defaultdict(set)  # (closed?, mode) -> seasons
    for r in rules or []:
        w = r.get("when") or {}
        if w.get("heading") or w.get("vehicle") or w.get("using"):
            continue
        for mode in w.get("mode") or ["all"]:
            found[r["access_type"] == "denied", mode].add(w.get("during") or "")
    if "" in found[False, "motorcycle"]:
        return None
    for mode in ("motorcycle", "motor_vehicle"):
        if "" in found[True, mode]:
            seasons = found[False, mode] - {""}
            return f"open only {'/'.join(sorted(seasons))}" if seasons else "all year"
        if found[True, mode]:
            return "/".join(sorted(found[True, mode]))
    if "" in found[True, "all"] and not found[False, "motor_vehicle"]:
        return "all year"
    return None


def main():
    # Here, so that the rules above can be tested without them
    import pyarrow.parquet as pq
    import shapely
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("segments", type=Path)
    ap.add_argument("key")
    ap.add_argument("--kml", required=True, type=Path)
    ap.add_argument("--min-share", type=float, default=0.4)
    args = ap.parse_args()
    d = approved(args.key)
    if "files" in d:
        lines = [l for f in d["files"] for l in read_lines(checked(args.kml / f"{f['code']}.kml", f["sha256"]), d, f["code"] + "|")]
    else:
        lines = read_lines(checked(args.kml, d["sha256"]), d)
    known = {r for c in d["closed"] for r in c["routes"]}
    kx = math.cos(math.radians(lines[0][1][0][1])) * M

    t = pq.read_table(args.segments, columns=["geometry", "access_restrictions"])
    closed = [(g, s) for g, a in zip(t["geometry"].to_pylist(), t["access_restrictions"].to_pylist()) if (s := denied(a)) is not None]
    geo = [shapely.transform(shapely.from_wkb(g), lambda p: p * [kx, M]) for g, _ in closed]
    tree = shapely.STRtree(geo)
    points, hits = collections.Counter(), collections.defaultdict(collections.Counter)
    for route, pts, _ in lines:
        line = shapely.LineString([(x * kx, y * M) for x, y in pts])
        n = max(3, int(line.length / STEP_M))
        for i in range(n):
            p = line.interpolate((i + 0.5) / n, normalized=True)
            points[route] += 1
            near = tree.query(p, predicate="dwithin", distance=NEAR_M)
            for s in {closed[j][1] for j in near}:
                hits[route][s] += 1
    for route, c in sorted(hits.items()):
        for season, n in c.most_common(1):
            if n / points[route] >= args.min_share:
                print(f"{route}\t{n / points[route]:.0%}\t{season}\t{'listed' if route in known else 'NEW'}")


if __name__ == "__main__":
    sys.exit(main())
