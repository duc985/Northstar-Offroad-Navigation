#!/usr/bin/env python3
"""Writes the made-up road network behind core/src/test/resources/fixtures/routing/W30_N10.rd5 (step 1 of 2).

    python3 tools/routing/make_fixture.py roads.osm.pbf        # needs osmium (pip)

Step 2, with a checkout of BRouter (v1.7.11): run its map creator on roads.osm.pbf as in MapcreatorTest
(OsmFastCutter, PosUnifier, WayLinker with misc/profiles2) and copy segments/W30_N10.rd5.

Everything lies in the Atlantic (10° N, 30° W) like the other fixtures. Meters east/north of the origin:

    A (0,0) ── secondary ── B (2000,0) ── secondary ── C (2000,1500)      and a gravel track A–C (2500 m)
    C ── motorway ── D (5000,1500)                                         and a secondary road C–E–F–D (7000 m)

And 20 km east, on its own, two secondary roads from G (20000,0) to H (24000,0): straight (4000 m) and winding (about 5400 m).
"""
import math, sys

import osmium

LAT0, LON0, M = 10.0, -30.0, 111_195.0
NODES = {1: (0, 0), 2: (2000, 0), 3: (2000, 1500), 4: (5000, 1500), 5: (2000, 3500), 6: (5000, 3500), 7: (1000, 0), 8: (3500, 3500)}
WAYS = [
    ([1, 7, 2, 3], {"highway": "secondary", "surface": "asphalt"}),
    ([1, 3], {"highway": "track", "tracktype": "grade2", "surface": "gravel"}),
    ([3, 4], {"highway": "motorway"}),
    ([3, 5, 8, 6, 4], {"highway": "secondary", "surface": "asphalt"}),
]
# A wide arc with a bend every 150 m, 60 m to either side, drawn every 25 m
WINDING = [(20000 + x, 500 * math.sin(math.pi * x / 4000) + 60 * math.sin(2 * math.pi * x / 300)) for x in range(25, 4000, 25)]
NODES.update({9: (20000, 0), 10: (24000, 0), 11: (19500, 0), 12: (24500, 0), **{100 + i: p for i, p in enumerate(WINDING)}})
WAYS += [
    ([11, 9, 10, 12], {"highway": "secondary", "surface": "asphalt"}),
    ([9, *range(100, 100 + len(WINDING)), 10], {"highway": "secondary", "surface": "asphalt"}),
]
meta = {"version": 1, "changeset": 1, "uid": 1, "user": "fixture", "timestamp": "2026-01-01T00:00:00Z"}
w = osmium.SimpleWriter(sys.argv[1])
for i, (x, y) in NODES.items():
    lon = LON0 + x / (M * math.cos(math.radians(LAT0)))
    w.add_node(osmium.osm.mutable.Node(id=i + 100, location=(lon, LAT0 + y / M), **meta))
for i, (refs, tags) in enumerate(WAYS):
    w.add_way(osmium.osm.mutable.Way(id=i + 1000, nodes=[r + 100 for r in refs], tags=tags, **meta))
w.close()
