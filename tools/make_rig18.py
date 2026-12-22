"""Build a local experimental, CC-BY-SA rig sidecar from the pinned static GLB."""
import argparse
from collections import Counter
import hashlib
import json
from math import sqrt
from statistics import median
import struct
import sys

if __package__:
    from . import asset_prereqs as src
else:
    import asset_prereqs as src

OUT = src.GLB.parent / "rig"
MANIFEST = OUT / "rig18.json"
WEIGHTS = OUT / "weights.bin"
VERSION = 1
ID = "ecorche-ranked-rig-v1"
PARENTS = [-1, 0, 1, 1, 3, 4, 1, 6, 7, 0, 9, 10, 0, 12, 13]
NAMES = ["pelvis", "spine", "head", "upper_arm.L", "forearm.L", "hand.L",
         "upper_arm.R", "forearm.R", "hand.R", "thigh.L", "shin.L", "foot.L",
         "thigh.R", "shin.R", "foot.R"]


def diff(a, b):
    return tuple(x - y for x, y in zip(a, b))


def mean_point(*points):
    return tuple(sum(axis) / len(axis) for axis in zip(*points))


def unit(v):
    n = sqrt(sum(x * x for x in v))
    if n == 0:
        raise ValueError("Degenerate landmark axis")
    return tuple(x / n for x in v)


def dot(a, b):
    return sum(x * y for x, y in zip(a, b))


def positions(doc, binary, node):
    primitive = doc["meshes"][node["mesh"]]["primitives"][0]
    a = doc["accessors"][primitive["attributes"]["POSITION"]]
    view = doc["bufferViews"][a["bufferView"]]
    start = view["byteOffset"] + a.get("byteOffset", 0)
    return list(struct.iter_unpack("<hhhxx", binary[start:start + a["count"] * 8]))


def landmark(points, upper=None, band=0.16):
    if upper is not None:
        lo = min(p[1] for p in points)
        hi = max(p[1] for p in points)
        cutoff = hi - band * (hi - lo) if upper else lo + band * (hi - lo)
        points = [p for p in points if (p[1] >= cutoff if upper else p[1] <= cutoff)]
    return tuple(median(v) for v in zip(*points))


def make_joints(points):
    """Approximate pivots from neighbouring bone end-surface samples, not manual clinical landmarks."""
    get = lambda name, upper=None: landmark(points[name], upper)
    pelvis = get("Sacrum")
    spine = get("Third lumbar vertebra")
    head = get("Atlas")
    arms = []
    legs = []
    ends = {}
    for side in ("Left", "Right"):
        arm = get(side + " humerus", True)
        elbow = mean_point(get(side + " humerus", False), get(side + " radius", True),
                           get(side + " ulna", True))
        wrist = mean_point(get(side + " radius", False), get(side + " ulna", False))
        hand_end = mean_point(get(side + " second metacarpal bone", False),
                              get(side + " fifth metacarpal bone", False))
        hip = get(side + " femur", True)
        knee = mean_point(get(side + " femur", False), get(side + " tibia", True))
        ankle = mean_point(get(side + " tibia", False), get(side + " talus", True))
        toe_name = side + " first metatarsal bone"
        toe = get(toe_name) if toe_name in points else (ankle[0], ankle[1] - 300, ankle[2] + 700)
        arms += [arm, elbow, wrist]
        legs += [hip, knee, ankle]
        ends[side] = (hand_end, toe)
    return [pelvis, spine, head] + arms + legs, ends


def distal_rules(joints, ends):
    result = {}
    for side, arm, leg in [("Left", 3, 9), ("Right", 6, 12)]:
        for start, last, kind, root, widths in [
            (arm, ends[side][0], "arm", 1, (950, 700, 420)),
            (leg, ends[side][1], "leg", 0, (1150, 850, 500)),
        ]:
            points = joints[start:start + 3] + [last]
            parents = [root, start, start + 1]
            result[side, kind] = [
                (parents[i], start + i, points[i],
                 unit(diff(points[min(i + 1, 3)], points[max(0, i - 1)])), widths[i])
                for i in range(3)
            ]
    result["Midline", "torso"] = [
        (0, 1, joints[1], (0, 1, 0), 1000),
        (1, 2, joints[2], (0, 1, 0), 700),
    ]
    return result


def rigid(j):
    return j, j, 255, 0


def weights(pos, rules):
    for proximal, distal, center, axis, width in rules:
        x, y, z = pos
        u, v, w = center
        d = (x - u) * axis[0] + (y - v) * axis[1] + (z - w) * axis[2]
        if d <= -width:
            return rigid(proximal)
        if d < width:
            t = (d + width) / (2 * width)
            b = round(255 * t * t * (3 - 2 * t))
            return proximal, distal, 255 - b, b
    return rigid(rules[-1][1])


ARM_TERMS = (
    "deltoid", "brachii", "brachialis", "brachioradialis", "coracobrachialis",
    "anconeus", "supinator", "pronator", "carpi", "palmaris", "digitorum profundus",
    "digitorum superficialis", "pollicis", "indicis", "digiti minimi", "lumbrical",
    "interosse", "retinaculum of hand", "retinaculum of wrist",
)
# Short intrinsic palm meshes, distinct from long forearm flexors/extensors
# that actually bridge the wrist. Source label/side is retained for attribution.
PALM_TERMS = (
    "adductor pollicis", "abductor pollicis brevis", "flexor pollicis brevis",
    "opponens pollicis", "opponens digiti minimi", "abductor digiti minimi of",
    "flexor digiti minimi brevis", "palmaris brevis", "interossei of", "lumbricals of",
)

LEG_TERMS = (
    "glute", "iliopsoas", "iliacus", "piriformis", "obturator", "gemellus", "adductor",
    "pectineus", "gracilis", "sartorius", "vastus", "rectus femoris", "femoris",
    "semimembranosus", "semitendinosus", "gastrocnemius", "soleus", "tibialis",
    "fibularis", "perone", "plantaris", "popliteus", "hallucis", "calcaneal",
    "flexor digitorum longus", "extensor digitorum longus", "iliotibial", "tensor fasciae latae",
)


def classify_mesh(node, points, joints):
    name = node["name"].lower()
    meta = node["extras"]
    x, y, _ = landmark(points)
    side = {"left": "Left", "right": "Right"}.get(meta["side"], "Midline")
    arm = 3 if side == "Left" else 6
    leg = 9 if side == "Left" else 12
    if meta["layer"] == "skeleton":
        if side != "Midline":
            if "humerus" in name:
                return "rigid", arm
            if "radius" in name or "ulna" in name:
                return "rigid", arm + 1
            if "femur" in name:
                return "rigid", leg
            if any(token in name for token in ("patella", "tibia", "fibula")):
                return "rigid", leg + 1
            if y < 1100:
                return "rigid", leg + 2
            if 5650 < y < 9250 and abs(x) > 1580:
                return "rigid", arm + 2
        return "rigid", 2 if y >= joints[2][1] else 1 if y >= joints[1][1] else 0
    if side != "Midline":
        # In the pinned reference posture the palms are low and lateral beside the
        # hips (raw |x|~2300–3200). A y-only split or a broad "adductor" token is
        # wrong for adductor pollicis. Opposite-signed legacy labels on the two
        # flexor pollicis brevis meshes do not override physical attachment.
        lateralWrist = 1750 < abs(x) and 6800 < y < 10100
        physicalSide = ("Left" if x > 0 else "Right") if lateralWrist else side
        wrist = joints[5 if physicalSide == "Left" else 8]
        if lateralWrist and any(token in name for token in PALM_TERMS):
            sign = 1 if physicalSide == "Left" else -1
            if all(px * sign > 1700 and 6700 <= py <= wrist[1] + 250 for px, py, _ in points):
                return "palm-rigid", 5 if physicalSide == "Left" else 8
        if lateralWrist:
            return "arm", physicalSide
        if y < 8000 or any(token in name for token in LEG_TERMS):
            return "leg", side
        if (abs(x) > 1670 and y < 14300) or any(token in name for token in ARM_TERMS):
            return "arm", side
    return "torso", "Midline"


def generate(raw):
    src.need(hashlib.sha256(raw).hexdigest() == src.SHA256, "Pinned source GLB changed")
    doc, binary = src.parse_glb(raw)
    pts = {n["name"]: positions(doc, binary, n) for n in doc["nodes"] if "mesh" in n}
    joints, ends = make_joints(pts)
    rules = distal_rules(joints, ends)
    offsets = []
    weights_buf = bytearray()
    contributors = Counter()
    attachment_overrides = []
    display_name_anomalies = []
    blended = 0
    for n in doc["nodes"]:
        name = n["name"]
        if name not in pts:
            continue
        points = pts[name]
        chain, link = classify_mesh(n, points, joints)
        if chain in ("rigid", "palm-rigid"):
            rows = [rigid(link)] * len(points)
            if chain == "palm-rigid":
                inferred = "left" if link == 5 else "right"
                prefix = name.lower().split(" ", 1)[0]
                if prefix in ("left", "right") and prefix != inferred:
                    display_name_anomalies.append({"mesh": name, "labelSide": prefix,
                        "sourceSide": n["extras"]["side"], "attachmentSide": inferred})
                if inferred != n["extras"]["side"]:
                    attachment_overrides.append({
                        "mesh": name, "sourceSide": n["extras"]["side"], "attachmentSide": inferred,
                        "reason": "entire mesh in opposite source wrist/palm envelope",
                    })
        else:
            joint_rules = rules[link, chain]
            rows = [weights(pos, joint_rules) for pos in points]
        offsets.append({"name": name, "offset": len(weights_buf), "vertices": len(rows), "chain": chain})
        for a, b, wa, wb in rows:
            weights_buf.extend((a, b, wa, wb))
            contributors[NAMES[a]] += wa > 0
            contributors[NAMES[b]] += wb > 0
            blended += a != b and wa != 0 and wb != 0
    need = src.need
    need(all(contributors.values()) and len(contributors) == len(NAMES), "joint with no weighted vertices")
    need(blended > 0, "no blended muscle vertices")
    manifest = {
        "version": VERSION, "id": ID, "status": "experimental-unreviewed",
        "generatorRevision": "palm-attachment-2", "attachmentSideOverrides": attachment_overrides,
        "displayNameSideAnomalies": display_name_anomalies,
        "sourceSha256": src.SHA256, "license": "CC-BY-SA-4.0",
        "weightsSha256": hashlib.sha256(weights_buf).hexdigest(),
        "bytesPerVertex": 4, "encoding": "joint0, joint1, weight0, weight1 (u8, sum 255)",
        "quantizedUnitsPerMetre": 10000, "coordinateSystem": "+Y up, +Z front, +X anatomical left",
        "joints": [{"index": i, "id": name, "parent": PARENTS[i],
                    "pivot": [round(v, 3) for v in joints[i]]} for i, name in enumerate(NAMES)],
        "jointVertexInfluences": dict(contributors), "blendedVertices": blended,
        "meshVertexWeights": offsets,
    }
    validate(manifest, weights_buf)
    return manifest, weights_buf


def validate(manifest, payload):
    need = src.need
    need(manifest["version"] == VERSION and manifest["id"] == ID
         and manifest["sourceSha256"] == src.SHA256 and manifest["bytesPerVertex"] == 4,
         "unsupported rig ID/version/layout/source")
    need(hashlib.sha256(payload).hexdigest() == manifest["weightsSha256"], "invalid weight SHA-256")
    need([j["parent"] for j in manifest["joints"]] == PARENTS and
         [j["id"] for j in manifest["joints"]] == NAMES, "joint hierarchy changed")
    cursor = 0
    for row in manifest["meshVertexWeights"]:
        need(row["offset"] == cursor and row["vertices"] > 0, "discontinuous mesh weights")
        cursor += 4 * row["vertices"]
        need(cursor <= len(payload), "mesh weights outside payload")
    need(cursor == len(payload), "trailing weight bytes")
    need(all(a < len(NAMES) and b < len(NAMES) and wa + wb == 255
             and (wa == 0 or wb == 0 or PARENTS[b] == a)
             for a, b, wa, wb in struct.iter_unpack("<BBBB", payload)), "invalid influence")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="regenerate only the experimental sidecar")
    args = parser.parse_args()
    try:
        manifest, parts = generate((src.ROOT / src.GLB).read_bytes())
        manifest_str = json.dumps(manifest, indent=2, ensure_ascii=False) + "\n"
        if args.write:
            (src.ROOT / MANIFEST).write_text(manifest_str, encoding="utf-8", newline="\n")
            (src.ROOT / WEIGHTS).write_bytes(parts)
        else:
            src.need(manifest_str == src.source(MANIFEST) and parts == (src.ROOT / WEIGHTS).read_bytes(),
                     "embedded rig sidecar not reproducible")
        print(f"{ID}: {len(NAMES)} joints, {len(parts)//4} weighted vertices, "
              + f'{manifest["blendedVertices"]} smoothly blended (unreviewed).')
        return 0
    except (ValueError, KeyError, IndexError, OSError, struct.error) as exc:
        print("Rig error: " + str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())