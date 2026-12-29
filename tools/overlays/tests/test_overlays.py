"""Tests of the byways data tools: which routes get into a pack. No downloads, no real route data.

    python3 -m unittest discover -s tools/overlays/tests -v          (needs Pillow)
"""
import contextlib, hashlib, io, json, sys, tempfile, unittest
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[3]
sys.path[:0] = [str(ROOT / "tools/overlays"), str(ROOT / "tools/fixtures")]
import build_pack, make_fixtures, osm_closures

BYWAYS = ROOT / "core/src/test/resources/fixtures/byways"
A, B, C = ((0.0, 50.0), (0.0, 50.1)), ((1.0, 50.0), (1.0, 50.1)), ((2.0, 50.0), (2.0, 50.1))


def filtered(lines, closed=(), still_open=()):
    with contextlib.redirect_stdout(io.StringIO()):
        return build_pack.without_closed(lines, [{"routes": list(closed)}], still_open)


class ClosedRoutes(unittest.TestCase):
    def test_closed_routes_are_left_out(self):
        self.assertEqual([A, C], filtered([("1", A, ""), ("2", B, ""), ("3", C, "")], ["2"]))

    def test_a_closed_line_listed_twice_is_left_out_in_both_directions(self):
        self.assertEqual([A], filtered([("1", A, ""), ("2", B, ""), ("9", B, ""), ("9", B[::-1], "")], ["2"]))

    def test_double_lines_are_drawn_once(self):
        self.assertEqual([A], filtered([("1", A, ""), ("1", A, "")]))

    def test_a_closure_that_matches_nothing_stops_the_build(self):
        with self.assertRaisesRegex(SystemExit, "not in the data.*typo"):
            filtered([("1", A, "")], ["typo"])

    def test_a_closure_named_in_the_data_must_be_listed(self):
        for note in ("Order prohibits use of this route by any motor vehicle", "PROHIBITS use by\nall vehicles", "prohibit motorised vehicles Oct to Apr"):
            with self.subTest(note), self.assertRaisesRegex(SystemExit, "not listed as closed"):
                filtered([("1", A, note)])
            self.assertEqual([], filtered([("1", A, note)], ["1"]))
            self.assertEqual([A], filtered([("1", A, note)], still_open=["1"]))

    def test_orders_that_let_motorcycles_through(self):
        for note in ("prohibits motor vehicles having three or more wheels", "prohibits motor vehicles except motorcycles", "Width 3 m"):
            with self.subTest(note):
                self.assertEqual([A], filtered([("1", A, note)]))


class OsmRules(unittest.TestCase):
    @staticmethod
    def rule(kind, mode=None, **when):
        return {"access_type": kind, "when": {**when, **({"mode": [mode]} if mode else {})}}

    def check(self, expected, *rules):
        self.assertEqual(expected, osm_closures.denied(list(rules)))

    def test_closed(self):
        r = self.rule
        self.check("all year", r("denied", "motorcycle"))
        self.check("all year", r("denied", "motor_vehicle"))
        self.check("all year", r("denied"))
        self.check("Oct-Apr", r("denied", "motorcycle", during="Oct-Apr"))
        self.check("open only May-Sep", r("denied", "motor_vehicle"), r("allowed", "motor_vehicle", during="May-Sep"))

    def test_open(self):
        r = self.rule
        self.assertIsNone(osm_closures.denied(None))
        self.check(None, r("allowed", "motor_vehicle"))
        self.check(None, r("denied", "motor_vehicle"), r("allowed", "motorcycle"))
        self.check(None, r("denied"), r("allowed", "motor_vehicle"))
        self.check(None, r("denied", "hgv"))
        self.check(None, r("denied", "motor_vehicle", heading="backward"))


class Fixture(unittest.TestCase):
    """The made-up KML through reading, filter and drawing; the app's test (TrackDotsFixtureTest) goes on from the tiles."""
    dataset = json.loads((BYWAYS / "dataset.json").read_text("utf-8"))

    def test_only_the_wanted_type_is_read(self):
        lines = build_pack.read_lines(BYWAYS / "byways.kml", self.dataset, "X|")
        self.assertEqual({"X|F/1", "X|F/2", "X|F/3", "X|F/4", "X|F/5"}, {r for r, _, _ in lines})
        self.assertIn("prohibits", next(n for r, _, n in lines if r == "X|F/5"))

    def test_the_tiles_in_the_fixture_are_what_the_builder_draws(self):
        # Compared by line pixels: the PNG bytes differ between Pillow versions
        with contextlib.redirect_stdout(io.StringIO()):
            drawn = {f"tile-14-{x}-{y}.png": png for x, y, png in make_fixtures.tiles(BYWAYS / "byways.kml", self.dataset)}
        self.assertEqual({f.name for f in BYWAYS.glob("*.png")}, set(drawn))
        for name, png in drawn.items():
            new, old = (Image.open(io.BytesIO(b)).convert("RGBA").getchannel("A").tobytes() for b in (png, (BYWAYS / name).read_bytes()))
            different = sum((a > 127) != (b > 127) for a, b in zip(new, old))
            self.assertLess(different, 50, name)


class Datasets(unittest.TestCase):
    sets = json.loads((ROOT / "tools/overlays/datasets.json").read_text("utf-8"))
    manifest = json.loads((ROOT / "modules/overlays/src/main/assets/overlays/manifest.json").read_text("utf-8"))

    def test_every_region_has_a_license_approval_and_every_closure_a_source(self):
        for key, d in self.sets.items():
            with self.subTest(key):
                build_pack.approved(key)
                for c in d["closed"]:
                    self.assertTrue(c["name"] and c["routes"] and c["status"] and c["source"], c)
                for f in d.get("files", [d]):
                    self.assertRegex(f["sha256"], r"^[0-9a-f]{64}$")

    def test_the_list_in_the_app_says_what_the_datasets_say(self):
        self.assertEqual(set(self.sets), {p["key"] for p in self.manifest["packs"]})
        for p in self.manifest["packs"]:
            for k in ("title", "region", "kind", "source", "dataDate", "license", "attribution", "color", "lineLabel", "note"):
                with self.subTest(f"{p['key']} {k}"):
                    self.assertEqual(self.sets[p["key"]].get(k), p.get(k))

    def test_nothing_is_built_without_approval_or_from_another_file(self):
        with self.assertRaises(SystemExit):
            build_pack.approved("uk-nowhere")
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "a.kml"
            f.write_bytes(b"x")
            self.assertEqual(f, build_pack.checked(f, hashlib.sha256(b"x").hexdigest()))
            with self.assertRaisesRegex(SystemExit, "not the approved file"):
                build_pack.checked(f, "0" * 64)


if __name__ == "__main__":
    unittest.main()
