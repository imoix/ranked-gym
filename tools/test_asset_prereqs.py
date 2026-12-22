"""Offline tests for the asset inventory. Run from repository root with python -B -m unittest."""
import hashlib
import json
from pathlib import Path
import struct
import unittest

from tools import asset_prereqs as tool


class AssetPrereqsTests(unittest.TestCase):
    def test_glb_container_reads_two_aligned_chunks_and_rejects_truncation(self):
        content = b'{"asset":{"version":"2.0"}} '
        content += b" " * (-len(content) % 4)
        binary = b"1234"
        complete = (
            struct.pack("<4sII", b"glTF", 2, 28 + len(content) + len(binary))
            + struct.pack("<I4s", len(content), b"JSON")
            + content
            + struct.pack("<I4s", len(binary), b"BIN\0")
            + binary
        )
        document, bytes_chunk = tool.parse_glb(complete)
        self.assertEqual("2.0", document["asset"]["version"])
        self.assertEqual(binary, bytes_chunk)
        for malformed in (b"", complete[:-1], complete + b"\0", b"wire" + complete[4:]):
            with self.subTest(malformed=malformed[:5]):
                with self.assertRaises(ValueError):
                    tool.parse_glb(malformed)

    def test_strict_pin_rejects_altered_source(self):
        raw = (tool.ROOT / tool.GLB).read_bytes()
        self.assertEqual(tool.SHA256, hashlib.sha256(raw).hexdigest())
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            tool.analyse_asset(raw[:-1] + bytes([1 ^ raw[-1]]), [])

    def test_asset_facts_and_packaged_manifest_are_current(self):
        raw = (tool.ROOT / tool.GLB).read_bytes()
        rules = tool.parse_muscles(tool.source(tool.METRICS))
        observed = tool.analyse_asset(raw, rules)
        self.assertEqual(observed, json.loads(tool.source(tool.MANIFEST)))
        self.assertEqual(634, observed["meshes"])
        self.assertEqual(984688, observed["triangles"])
        self.assertEqual(0, observed["skins"])
        self.assertEqual(0, observed["animationClips"])
        self.assertEqual(171, observed["muscleRegexCounts"]["unmapped"])
        self.assertTrue(set(dict(rules)).issubset(observed["muscleRegexCounts"]))

    def test_coverage_is_complete_unreviewed_and_matches_catalogue(self):
        catalogue = tool.source(tool.CATALOGUE)
        muscles = set(dict(tool.parse_muscles(tool.source(tool.METRICS))))
        coverage = tool.catalogue_rows(catalogue, muscles)
        self.assertEqual(tool.render_csv(coverage), tool.source(tool.COVERAGE))
        self.assertEqual(200, len({row[0] for row in coverage}))
        self.assertEqual({"not-reviewed"}, {row[-2] for row in coverage})
        self.assertEqual(["rg014"], [row[0] for row in coverage if row[-3] != "none"])
        self.assertEqual(tool.PILOT, {row[0] for row in coverage if row[-1] == "proposed-pilot"})
        for wrong in (catalogue.replace("rg002|", "rg001|", 1), catalogue.replace("rg002|", "rg222|", 1)):
            with self.assertRaisesRegex(ValueError, "200 distinct"):
                tool.catalogue_rows(wrong, muscles)


if __name__ == "__main__":
    unittest.main()
