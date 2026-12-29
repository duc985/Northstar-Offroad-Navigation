# Synthetic test fixtures

Made-up places in the Atlantic (10° N, 30° W) – **no real tracks, rides or byways**. Never put real GPX files here.
Written by `python3 tools/fixtures/make_fixtures.py`; the comments there say what lies where.

| File | What it is | Used by |
|---|---|---|
| `loop.gpx` | 6.5 km track: 2000 m east, 1500 m north, 2000 m west, 1000 m south | all below |
| `loop-map.json` | ways, gates and a ford around it, as the offline map would say | `TrackAnalysisFixtureTest` |
| `loop-ride.gpx` | recorded ride that leaves the loop and comes back, with two GPS jumps | `BackToTrackFixtureTest` |
| `byways/` | rights-of-way data (KML) with a closed route, a gap and a crossing, and the tiles the pack builder draws from it | `TrackDotsFixtureTest`, `tools/overlays/tests` |
