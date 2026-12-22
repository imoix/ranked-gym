"""Read-only anatomy/technique inventory; opt-in --write only updates reviewed metadata files."""
import argparse
from collections import Counter
import csv
import hashlib
import io
import json
from pathlib import Path
import re
import struct
import sys

ROOT = Path(__file__).resolve().parents[1]
GLB = Path("app/src/main/assets/ecorche.glb")
CREDITS = Path("app/src/main/assets/credits")
CATALOGUE = Path("app/src/main/java/dev/rankedgym/Catalogue.kt")
METRICS = Path("domain/src/main/kotlin/dev/rankedgym/Metrics.kt")
MANIFEST = Path("docs/research/alpha18-ecorche-manifest.json")
COVERAGE = Path("docs/research/alpha19-technique-coverage.csv")
SHA256 = "9744d3dffced835961104447d23a781ad469588289ce322d84d000e0d498326c"
URL = "https://github.com/Charleeh/ecorche/blob/main/model/ecorche.glb"
ATTRIBUTION = "https://github.com/Charleeh/ecorche/blob/main/ATTRIBUTION.md"
CURL_SOURCE = "https://www.mayoclinic.org/healthy-lifestyle/fitness/multimedia/biceps-curl/vid-20084675"
# Proposed pilot only, not an approved or clinically reviewed clip list.
PILOT = {"rg001", "rg002", "rg003", "rg006", "rg014", "rg015", "rg018",
         "rg019", "rg020", "rg029", "rg032", "rg033"}


def need(condition, message):
    if not condition:
        raise ValueError(message)


def source(path):
    return (ROOT / path).read_text(encoding="utf-8-sig")


def parse_glb(raw):
    need(len(raw) >= 28, "GLB header truncated")
    magic, version, declared = struct.unpack_from("<4sII", raw)
    need(magic == b"glTF" and version == 2 and declared == len(raw), "invalid GLB v2 header/size")
    length, kind = struct.unpack_from("<I4s", raw, 12)
    need(kind == b"JSON" and length > 0 and length % 4 == 0 and 28 + length <= len(raw),
         "invalid GLB JSON chunk")
    document = json.loads(raw[20:20 + length])
    need(isinstance(document, dict), "GLB JSON must be an object")
    bin_length, bin_kind = struct.unpack_from("<I4s", raw, 20 + length)
    need(bin_kind == b"BIN\0" and bin_length > 0 and bin_length % 4 == 0
         and 28 + length + bin_length == len(raw), "invalid GLB internal binary chunk")
    return document, memoryview(raw)[28 + length:]


def parse_muscles(kotlin):
    enum = kotlin.split("enum class Muscle", 1)[1].split("private val pattern", 1)[0]
    entries = re.findall(r'\b([A-Z]+)\s*\(\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*"([^"]+)"', enum)
    need(len(entries) == 20 and len(dict(entries)) == 20, "unexpected muscle map format/count")
    return [(k, re.compile(v, re.IGNORECASE)) for k, v in entries]


def catalogue_rows(kotlin, muscles):
    library = re.search(r'\bprivate const val library\s*=\s*"""(.*?)"""', kotlin, flags=re.S)
    need(library is not None, "catalogue literal not found")
    out = []
    for line in library.group(1).strip().splitlines():
        columns = line.strip().split("|")
        need(len(columns) == 6, "catalogue row does not have six columns: " + line)
        code, primary, gear, ru, en, additional = columns
        need(re.fullmatch(r"rg[0-9]{3}", code) and primary in muscles and gear in "BDSPCWMR"
             and len(gear) == 1 and ru and en, "invalid card fields: " + line)
        parts = [entry.partition(":") for entry in additional.split(",") if entry]
        need(len({group for group, _, _ in parts}) == len(parts)
             and all(group in muscles and sep and 0 < float(share) <= 1 for group, sep, share in parts),
             "invalid muscle shares: " + line)
        prototype = code == "rg014"
        out.append((code, gear, primary, additional, ru, en, CATALOGUE.as_posix(),
                    CURL_SOURCE if prototype else "", "snippet-unreviewed" if prototype else "none",
                    "snippet-unreviewed" if prototype else "none",
                    "procedural-no-prop" if prototype else "none", "not-reviewed",
                    "proposed-pilot" if code in PILOT else "unassigned"))
    actual = [row[0] for row in out]
    expected = [f"rg{i:03}" for i in range(1, 201)]
    need(len(actual) == len(set(actual)) and sorted(actual) == expected,
         "exactly 200 distinct built-in IDs rg001…rg200 expected")
    return sorted(out)


def analyse_asset(raw, rules, pin=SHA256):
    digest = hashlib.sha256(raw).hexdigest()
    need(digest == pin, "unexpected source GLB SHA-256; review instead of repinning automatically")
    doc, bin_chunk = parse_glb(raw)
    need(doc.get("extensionsRequired") == ["KHR_mesh_quantization"], "changed required glTF extensions")
    need(doc.get("buffers") == [{"byteLength": len(bin_chunk)}], "expected one internal GLB buffer")
    need(not any(doc.get(k) for k in ("skins", "animations", "images", "textures")), "source is not the static source")
    nodes, meshes, access, views = (doc[k] for k in ("nodes", "meshes", "accessors", "bufferViews"))
    scene = doc["scenes"][doc["scene"]]
    need(len(doc["scenes"]) == 1 and len(scene["nodes"]) == 1, "expected one scene/root")
    hierarchy_seen = set()

    def walk(index):
        need(0 <= index < len(nodes) and index not in hierarchy_seen, "invalid/shared/cyclic node")
        hierarchy_seen.add(index)
        for child in nodes[index].get("children", []):
            walk(child)

    walk(scene["nodes"][0])
    need(len(hierarchy_seen) == len(nodes), "orphan scene nodes")
    names = [n["name"] for n in nodes]
    need(all(isinstance(n, str) and n.strip() for n in names) and len(set(names)) == len(names),
         "empty or duplicated node names")
    root_scale = nodes[scene["nodes"][0]].get("scale")
    need(root_scale == [0.0001] * 3, "unexpected source metre quantization scale")
    for n in nodes:
        keys = set(n) & {"matrix", "rotation", "translation", "scale", "skin", "weights"}
        need(keys == ({"scale"} if n is nodes[scene["nodes"][0]] else set()), "changed transform/skin layout")

    material_counts = Counter()
    mapped_meshes = Counter()
    sides = Counter()
    sources = Counter()
    layers = Counter()
    vertices = triangles = 0
    extrema = [(float("inf"), -float("inf")) for _ in range(3)]
    used_meshes, used_accessors, used_views = set(), set(), set()

    def span(accessor_id, comp, value_type, normalized, stride, target):
        need(0 <= accessor_id < len(access) and accessor_id not in used_accessors, "invalid/reused accessor")
        used_accessors.add(accessor_id)
        a = access[accessor_id]
        need(a["type"] == value_type and a["componentType"] == comp and a.get("normalized", False) == normalized
             and a.get("count", 0) > 0 and not a.get("sparse"), "unsupported source accessor")
        vi = a["bufferView"]
        need(0 <= vi < len(views) and vi not in used_views, "invalid/reused buffer view")
        used_views.add(vi)
        view = views[vi]
        begin = view.get("byteOffset", 0)
        size = view["byteLength"]
        need(view["buffer"] == 0 and view["target"] == target
             and view.get("byteStride", stride) == stride and a.get("byteOffset", 0) == 0
             and size == a["count"] * stride and begin % 4 == 0
             and 0 <= begin < begin + size <= len(bin_chunk), "incompatible renderer layout")
        return a, bin_chunk[begin:begin + size]

    for node in nodes:
        if "mesh" not in node:
            continue
        index = node["mesh"]
        need(0 <= index < len(meshes) and index not in used_meshes, "invalid/reused source mesh")
        used_meshes.add(index)
        mesh = meshes[index]
        need(mesh["name"] == node["name"] and len(mesh["primitives"]) == 1, "name/primitive layout changed")
        p = mesh["primitives"][0]
        need(p.get("mode", 4) == 4 and not p.get("targets"), "not a single static triangle primitive")
        attrs = p["attributes"]
        need(set(attrs) == {"POSITION", "NORMAL", "COLOR_0"}, "changed vertex attributes")
        a, position = span(attrs["POSITION"], 5122, "VEC3", False, 8, 34962)
        normal, _ = span(attrs["NORMAL"], 5120, "VEC3", True, 4, 34962)
        colour, _ = span(attrs["COLOR_0"], 5121, "VEC4", True, 4, 34962)
        ix, indices = span(p["indices"], 5123, "SCALAR", False, 2, 34963)
        need(a["count"] == normal["count"] == colour["count"] and ix["count"] % 3 == 0,
             "attribute counts/triangles do not match")
        need(max((i for i, in struct.iter_unpack("<H", indices))) < a["count"], "index out of bounds")
        points = list(struct.iter_unpack("<hhhxx", position))
        mins = [min(axis) for axis in zip(*points)]
        maxs = [max(axis) for axis in zip(*points)]
        need(mins == a["min"] and maxs == a["max"], "position extrema differ from vertices")
        extrema = [(min(lo, x), max(hi, y)) for (lo, hi), x, y in zip(extrema, mins, maxs)]
        vertices += a["count"]
        triangles += ix["count"] // 3
        material_counts[doc["materials"][p["material"]]["name"]] += 1
        meta = node["extras"]
        need(meta["name"] == node["name"], "unmatched extras.name")
        layers[meta["layer"]] += 1
        sides[meta["side"]] += 1
        sources[meta["source"]] += 1
        if meta["layer"] != "skeleton":
            mapped_meshes[next((g for g, rule in rules if rule.search(node["name"])), "unmapped")] += 1

    need(len(used_meshes) == len(meshes) and len(used_accessors) == len(access)
         and len(used_views) == len(views), "unused source geometry")
    anchors = ["Left scapula", "Left humerus", "Left radius", "Left ulna", "Left femur",
               "Left patella", "Left tibia", "Right femur", "Right talus"]
    need(set(anchors).issubset(names), "reference anatomy mesh missing")
    return {
        "manifestVersion": 1, "assetKind": "unmodified-upstream-static-source", "path": GLB.as_posix(),
        "origin": URL, "sha256": digest, "bytes": len(raw), "binaryBytes": len(bin_chunk),
        "licence": "CC-BY-SA-4.0", "attributionSource": ATTRIBUTION,
        "bundledAttribution": (CREDITS / "ATTRIBUTION.md").as_posix(),
        "bundledLicence": (CREDITS / "CC-BY-SA-4.0.txt").as_posix(),
        "originFrameDocumentation": {"up": "+Y", "forward": "+Z", "units": "metres"},
        "rawSnappedUnitMetres": root_scale[0],
        "worldBoundsMetres": {"min": [round(a * root_scale[i], 4) for i, (a, _) in enumerate(extrema)],
                              "max": [round(b * root_scale[i], 4) for i, (_, b) in enumerate(extrema)]},
        "nodes": len(nodes), "meshes": len(meshes), "triangles": triangles, "vertices": vertices,
        "skins": 0, "jointAttributes": 0, "morphTargets": 0, "animationClips": 0,
        "materialMeshCounts": dict(sorted(material_counts.items())),
        "layerMeshCounts": dict(sorted(layers.items())), "sideMeshCounts": dict(sorted(sides.items())),
        "sourceMeshCounts": dict(sorted(sources.items())),
        "muscleRegexCounts": dict(sorted(mapped_meshes.items())),
        "jointLandmarkReferenceMeshesNotJointNodes": anchors,
        "muscleMap": {"source": METRICS.as_posix(), "version": "static-mesh-name-regex-v1"},
    }


def render_csv(rows):
    s = io.StringIO(newline="")
    writer = csv.writer(s, lineterminator="\n")
    writer.writerow(["id", "equipment", "primary_muscle", "additional_shares", "name_ru", "name_en",
                     "catalogue_source", "technique_source", "text_ru", "text_en", "motion",
                     "specialist_review", "proposed_scope"])
    writer.writerows(rows)
    return s.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="refresh only existing inventory outputs (never GLB)")
    args = parser.parse_args()
    try:
        rules = parse_muscles(source(METRICS))
        manifest = analyse_asset((ROOT / GLB).read_bytes(), rules)
        credit = source(CREDITS / "ATTRIBUTION.md")
        for token in ("BodyParts3D", "Z-Anatomy", "Gauthier Kervyn", "BodyExplorer", "CC BY-SA 4.0"):
            need(token in credit, "missing provenance attribution: " + token)
        need("Attribution-ShareAlike" in source(CREDITS / "CC-BY-SA-4.0.txt"), "missing packaged licence")
        rows = catalogue_rows(source(CATALOGUE), set(dict(rules)))
        outputs = {MANIFEST: json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", COVERAGE: render_csv(rows)}
        for path, computed in outputs.items():
            if args.write:
                (ROOT / path).write_text(computed, encoding="utf-8", newline="\n")
            else:
                need((ROOT / path).exists() and source(path) == computed,
                     "inventory missing or stale: " + path.as_posix())
        print("A18 source validated: {meshes} named meshes, {triangles} triangles; zero rig or clips".format(**manifest))
        print(f"A19 matrix: {len(rows)} built-in IDs; 1 unreviewed motion prototype, 0 verified texts/clips.")
        return 0
    except (KeyError, TypeError, IndexError, ValueError, OSError, struct.error) as exc:
        print("Inventory error: " + str(exc), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
