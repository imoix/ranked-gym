"""Offline conservative far-view index LOD for the pinned model + rig weights.

Only short connected edges within one spatial cell and one skin-weight bucket collapse.
Coordinates, weights, materials and mesh identity are never substituted across meshes.
"""
import argparse
import hashlib
import json
from math import sqrt
import struct
import sys

if __package__:
    from . import asset_prereqs as src, make_rig18 as rig
else:
    import asset_prereqs as src
    import make_rig18 as rig

OUT = rig.OUT
MANIFEST = OUT / "lod18.json"
INDEX = OUT / "lod18.bin"
CELL = 56


def edges(a, b, c):
    return ((a, b), (b, c), (c, a))


def inherit_normals(doc, bin_chunk, primitive):
    a = doc["accessors"][primitive["attributes"]["NORMAL"]]
    v = doc["bufferViews"][a["bufferView"]]
    start = v["byteOffset"] + a.get("byteOffset", 0)
    return list(struct.iter_unpack("<bbbx", bin_chunk[start:start + 4 * a["count"]]))


def inherit_faces(doc, bin_chunk, primitive):
    a = doc["accessors"][primitive["indices"]]
    v = doc["bufferViews"][a["bufferView"]]
    start = v["byteOffset"] + a.get("byteOffset", 0)
    return list(struct.iter_unpack("<HHH", bin_chunk[start:start + 2 * a["count"]]))


def normal(a, b, c):
    x, y, z = rig.diff(b, a)
    u, v, w = rig.diff(c, a)
    return y * w - z * v, z * u - x * w, x * v - y * u


def simplify(points, normals, influences, faces, cell=CELL):
    # Preserve small anatomic details rather than simplifying all structures indiscriminately.
    if len(points) < 210 or len(faces) < 300:
        return None
    parent = list(range(len(points)))
    keys = [(x // cell, y // cell, z // cell, j0, j1, w0 // 12, w1 // 12)
            for (x, y, z), (j0, j1, w0, w1) in zip(points, influences)]
    norm_sq = [rig.dot(n, n) for n in normals]

    def root(i):
        while i != parent[i]:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    for x, y, z in faces:
        for a, b in edges(x, y, z):
            if keys[a] != keys[b]:
                continue
            if rig.dot(normals[a], normals[b]) < .75 * sqrt(norm_sq[a] * norm_sq[b]):
                continue
            i, j = root(a), root(b)
            if i != j:
                parent[max(i, j)] = min(i, j)
    root_map = [root(i) for i in range(len(points))]
    # Repair at the vertex-map level: rejected merges are undone in ALL faces that
    # use that vertex, rather than patching a single triangle and making cracks.
    original_normals = [normal(*(points[i] for i in old)) for old in faces]
    bad = set()
    for iteration in range(8):
        bad = set()
        for old, a0 in zip(faces, original_normals):
            folded = tuple(root_map[i] for i in old)
            if folded == old or len(set(folded)) != 3:
                continue
            a1 = normal(*(points[i] for i in folded))
            if a1 == (0, 0, 0) or a0 != (0, 0, 0) and rig.dot(a0, a1) <= 0:
                bad.update(i for i in old if root_map[i] != i)
        if not bad:
            break
        for i in bad:
            root_map[i] = i
    if bad:
        return None
    reduced, seen = [], set()
    for old in faces:
        a, b, c = (root_map[i] for i in old)
        if a == b or b == c or a == c:
            continue
        key = tuple(sorted((a, b, c)))
        if key in seen:
            continue
        seen.add(key)
        reduced.append((a, b, c))
    if not reduced or len(reduced) > .97 * len(faces) or len(reduced) < .2 * len(faces):
        return None
    displacement = max(rig.dot(v, v) for i, a in enumerate(root_map) for v in [rig.diff(points[i], points[a])])
    return reduced, displacement, 0


def generate(raw, weights_manifest, packed):
    src.need(hashlib.sha256(raw).hexdigest() == src.SHA256, "original GLB changed")
    rig.validate(weights_manifest, packed)
    doc, binary = src.parse_glb(raw)
    w_rows = {row["name"]: row for row in weights_manifest["meshVertexWeights"]}
    output = bytearray()
    entries = []
    total = far = 0
    for node in doc["nodes"]:
        if "mesh" not in node:
            continue
        name = node["name"]
        p = doc["meshes"][node["mesh"]]["primitives"][0]
        faces = inherit_faces(doc, binary, p)
        total += len(faces)
        w = w_rows[name]
        start = w["offset"]
        influences = struct.iter_unpack("<BBBB", packed[start:start + 4 * w["vertices"]])
        choice = simplify(rig.positions(doc, binary, node), inherit_normals(doc, binary, p), influences, faces)
        if choice is None:
            far += len(faces)
            continue
        reduced, moved_sq, abnormal = choice
        entries.append({"name": name, "offset": len(output), "count": 3 * len(reduced),
                        "originalCount": 3 * len(faces), "candidateMaxDisplacementUnits": round(sqrt(moved_sq), 2),
                        "candidateInvertedOrFlatFaces": abnormal})
        for a, b, c in reduced:
            output.extend(struct.pack("<HHH", a, b, c))
        far += len(reduced)
    src.need(entries and far < total, "no usable reduced meshes")
    manifest = {"id": "ecorche-lod18-v1", "version": 1, "status": "experimental-unreviewed",
                "sourceSha256": src.SHA256, "sha256": hashlib.sha256(output).hexdigest(),
                "sourceWeightsSha256": weights_manifest["weightsSha256"], "cellUnits": CELL,
                "nearTriangles": total, "farTriangles": far, "meshes": entries}
    return manifest, output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="regenerate only LOD index sidecar and metadata")
    args = parser.parse_args()
    try:
        source = (src.ROOT / src.GLB).read_bytes()
        weights = json.loads(src.source(rig.MANIFEST))
        packed = (src.ROOT / rig.WEIGHTS).read_bytes()
        doc, idx = generate(source, weights, packed)
        encoded = json.dumps(doc, ensure_ascii=False, indent=2) + "\n"
        if args.write:
            (src.ROOT / MANIFEST).write_text(encoded, encoding="utf-8", newline="\n")
            (src.ROOT / INDEX).write_bytes(idx)
        else:
            src.need(encoded == src.source(MANIFEST) and idx == (src.ROOT / INDEX).read_bytes(),
                     "LOD artifacts do not reproduce")
        print(f'{doc["id"]}: {doc["nearTriangles"]} full triangles, {doc["farTriangles"]} far, '
              f'{len(doc["meshes"])} meshes with a lower-index variant, {len(idx)} extra index bytes.')
        return 0
    except (ValueError, IndexError, KeyError, OSError, struct.error) as exc:
        print("LOD error: " + str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())