"""Independent automated checks for the local rig sidecar (no Android, no downloaded data)."""
import hashlib
import json
import struct
import unittest

from tools import asset_prereqs as src
from tools import make_rig18 as rig


class Rig18AssetTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.raw = (src.ROOT / src.GLB).read_bytes()
        cls.manifest = json.loads(src.source(rig.MANIFEST))
        cls.binary = (src.ROOT / rig.WEIGHTS).read_bytes()

    def test_generation_is_reproducible_and_source_is_unchanged(self):
        manifest, packed = rig.generate(self.raw)
        self.assertEqual(src.SHA256, hashlib.sha256(self.raw).hexdigest())
        self.assertEqual(self.manifest, manifest)
        self.assertEqual(self.binary, packed)
        self.assertEqual(15, len(manifest["joints"]))
        self.assertEqual(634, len(manifest["meshVertexWeights"]))
        self.assertEqual(486005 * 4, len(packed))
        self.assertGreater(manifest["blendedVertices"], 10000)
        for left, right in [(3, 6), (4, 7), (9, 12), (10, 13), (11, 14)]:
            a, b = [manifest["joints"][i]["pivot"] for i in (left, right)]
            self.assertGreater(a[0], 0)
            self.assertLess(b[0], 0)
            self.assertLess(abs(a[0] + b[0]), 90)  # local geometric symmetry bound, not a clinical claim
            self.assertLess(abs(a[1] - b[1]), 90)

    def test_skeleton_meshes_rigid_and_cross_joint_meshes_blend(self):
        rows = {r["name"]: r for r in self.manifest["meshVertexWeights"]}

        def part(name):
            r = rows[name]
            off = r["offset"]
            return set(struct.iter_unpack("<BBBB", self.binary[off:off + r["vertices"] * 4]))

        for name, joint in [("Left humerus", 3), ("Right ulna", 7), ("Left femur", 9),
                            ("Left tibia", 10), ("Right talus", 14)]:
            self.assertEqual({rig.rigid(joint)}, part(name), name)
        self.assertTrue(any(a == 3 and b == 4 and 0 < w < 255
                            for a, b, w, _ in part("Left brachialis")))

    def test_all_four_thumb_adductor_heads_follow_their_palms_not_hips(self):
        rows = {r["name"]: r for r in self.manifest["meshVertexWeights"]}
        def influences(name):
            row = rows[name]
            start = row["offset"]
            return set(struct.iter_unpack("<BBBB", self.binary[start:start + 4 * row["vertices"]]))

        for side, joint in (("left", 5), ("right", 8)):
            for head in ("Transverse", "Oblique"):
                name = f"{head} head of {side} adductor pollicis"
                self.assertEqual("palm-rigid", rows[name]["chain"])
                self.assertEqual({rig.rigid(joint)}, influences(name))
            # The new protection must not rigidify tendons that bridge elbow/wrist.
            long = f"{side.title()} flexor digitorum profundus"
            self.assertEqual("arm", rows[long]["chain"])
            self.assertTrue(any(x < 255 and y < 255 for _, _, x, y in influences(long)))

        self.assertEqual({("Left flexor pollicis brevis", "left", "right", "right"),
                          ("Right flexor pollicis brevis", "right", "left", "left")},
                         {(x["mesh"], x["labelSide"], x["sourceSide"], x["attachmentSide"])
                          for x in self.manifest["displayNameSideAnomalies"]})
        self.assertEqual({rig.rigid(8)}, influences("Left flexor pollicis brevis"))
        self.assertEqual({rig.rigid(5)}, influences("Right flexor pollicis brevis"))

    def test_transition_is_continuous_and_normalised(self):
        clean = [(0, 1, (0, 0, 0), (0, -1, 0), 100)]
        track = [rig.weights((0, y, 0), clean) for y in range(110, -111, -1)]
        weights = [0 if a == 0 and b == 0 else 255 if a == 1 and b == 1 else w
                   for a, b, _, w in track]
        self.assertEqual((0, 255), (weights[0], weights[-1]))
        self.assertTrue(all(0 <= after - before <= 3 for before, after in zip(weights, weights[1:])))
        self.assertTrue(all(a + b == 255 for _, _, a, b in track))

    def test_validator_rejects_truncated_and_invalid_weight_sum(self):
        with self.assertRaisesRegex(ValueError, "weight SHA"):
            rig.validate(self.manifest, self.binary[:-4])
        bad = bytearray(self.binary)
        bad[3] = 93
        header = dict(self.manifest, weightsSha256=hashlib.sha256(bad).hexdigest())
        with self.assertRaisesRegex(ValueError, "invalid influence"):
            rig.validate(header, bad)


if __name__ == "__main__":
    unittest.main()