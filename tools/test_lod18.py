"""Geometry and reproducibility checks for the GLB index-only far view."""
import hashlib
import json
import struct
import unittest

from tools import asset_prereqs as src
from tools import make_lod18 as lod
from tools import make_rig18 as rig


class LODEighteenTest(unittest.TestCase):
    def test_far_geometry_reproduces_and_reduces_without_replacing_original(self):
        raw = (src.ROOT / src.GLB).read_bytes()
        weights = json.loads(src.source(rig.MANIFEST))
        packed = (src.ROOT / rig.WEIGHTS).read_bytes()
        expected, idx = lod.generate(raw, weights, packed)
        self.assertEqual(json.loads(src.source(lod.MANIFEST)), expected)
        self.assertEqual((src.ROOT / lod.INDEX).read_bytes(), idx)
        self.assertEqual(src.SHA256, hashlib.sha256(raw).hexdigest())
        self.assertEqual(984688, expected["nearTriangles"])
        self.assertLess(expected["farTriangles"], expected["nearTriangles"] * .82)
        parsed, _ = src.parse_glb(raw)
        valid = {n["name"]: parsed["accessors"][parsed["meshes"][n["mesh"]]["primitives"][0]
                 ["attributes"]["POSITION"]]["count"] for n in parsed["nodes"] if "mesh" in n}
        offset = 0
        for row in expected["meshes"]:
            self.assertEqual(offset, row["offset"])
            self.assertLess(row["count"], row["originalCount"])
            self.assertLessEqual(row["candidateMaxDisplacementUnits"], lod.CELL * 1.733)
            self.assertEqual(0, row["candidateInvertedOrFlatFaces"])
            end = offset + row["count"] * 2
            for a, b, c in struct.iter_unpack("<HHH", idx[offset:end]):
                self.assertLess(max(a, b, c), valid[row["name"]])
                self.assertEqual(3, len({a, b, c}))
            offset = end
        self.assertEqual(offset, len(idx))


if __name__ == "__main__":
    unittest.main()
