"""Conservative intersection bound for exact rg013 standing barbell illustration.

Pure stdlib. Source wedges repaired rig asset only; no clinical or visual review implied.
Checks the shaft against every source triangle through θ ∈ [0°,93°] using sampled
triangle distances and an analytic between-sample motion bound in bar reference space.
"""
import json
from math import cos, sin, radians, hypot, sqrt
import struct
import sys

if __package__:
    from . import asset_prereqs as source, make_rig18 as rig, make_lod18 as glb
else:
    import asset_prereqs as source
    import make_rig18 as rig
    import make_lod18 as glb

GRIPS = [(2570, 7890, 1075), (-2570, 7890, 1075)]
GRIP_DISTANCE = 5140.0
SHAFT_RADIUS = 125.0
COLLAR_INNER = 5500.0
ANGLE_STEPS = 93
BONE = ((-20, -45),(-71,-29,-15),(-71,-29,-15),(-62,-52,-30),(-46,-57,-19))
FINGERS = ("thumb", "index finger", "middle finger", "ring finger", "little finger")
META = ("first", "second", "third", "fourth", "fifth")


def add(a, b):
    return tuple(x + y for x, y in zip(a, b))


def mul(a, b):
    return tuple(x * b for x in a)


def cross(a, b):
    x, y, z = a
    u, v, w = b
    return y * w - z * v, z * u - x * w, x * v - y * u


def rotate_vertex(p, center, axis, degrees):
    v = rig.diff(p, center)
    theta = radians(degrees)
    c, s = cos(theta), sin(theta)
    return add(center, add(mul(v, c), add(mul(cross(axis, v), s), mul(axis, rig.dot(axis, v) * (1 - c)))))


def anchor(points, high):
    # Match upper-median definition and 16% end bands used by TechniqueGripGeometry19.
    lo = min(p[1] for p in points)
    hi = max(p[1] for p in points)
    selection = [p for p in points if (p[1] >= hi - .16 * (hi - lo) if high else p[1] <= lo + .16 * (hi - lo))]
    return [sorted(axis)[len(axis) // 2] for axis in zip(*selection)]


def finger_rest_positions(raw):
    result = {}
    for side, sign in [("left", 1), ("right", -1)]:
        for i, digit in enumerate(FINGERS):
            previous = f"{side.title()} {META[i]} metacarpal bone"
            chain = []
            parts = ("Proximal", "Distal") if i == 0 else ("Proximal", "Middle", "Distal")
            for j, part in enumerate(parts):
                name = f"{part} phalanx of {side} {digit}"
                location = rig.mean_point(anchor(raw[name], True), anchor(raw[previous], False))
                axis = (1, 0, 0) if i > 0 else rig.unit((.45, 0, .89 * sign))
                chain.append((location, axis, BONE[i][j]))
                out = []
                for p in raw[name]:
                    for c, v, a in reversed(chain):
                        p = rotate_vertex(p, c, v, a)
                    out.append(p)
                result[name] = out
                previous = name
    return result


def dsegment(c, a, b):
    y, z = c
    ay, az = a
    by, bz = b
    dy, dz = by - ay, bz - az
    d = dy * dy + dz * dz
    t = max(0, min(1, ((y - ay) * dy + (z - az) * dz) / d)) if d else 0
    return (y - ay - t * dy) ** 2 + (z - az - t * dz) ** 2


def dtriangle(c, a, b, d):
    y, z = c
    ay, az = a
    by, bz = b
    cy, cz = d
    den = (bz - cz) * (ay - cy) + (cy - by) * (az - cz)
    if den:
        u = ((bz - cz) * (y - cy) + (cy - by) * (z - cz)) / den
        v = ((cz - az) * (y - cy) + (ay - cy) * (z - cz)) / den
        if u >= 0 and v >= 0 and u + v <= 1:
            return 0.0
    return min(dsegment(c, a, b), dsegment(c, b, d), dsegment(c, d, a))


def affects(j):
    if j in (4, 5):
        return 1
    if j in (7, 8):
        return 2
    return 0


def span(yz):
    yy, zz = zip(*yz)
    return min(yy), max(yy), min(zz), max(zz)


def corners(bounds):
    a, b, c, d = bounds
    return [(a, c), (a, d), (b, c), (b, d)]


def distance_aabb(point, bounds):
    y, z = point
    ay, by, az, bz = bounds
    return hypot(max(ay - y, 0, y - by), max(az - z, 0, z - bz))


def rotate(yz, elbow, c, s):
    y, z = yz
    ey, ez = elbow
    return ey + c * (y - ey) - s * (z - ez), ez + s * (y - ey) + c * (z - ez)


def transformed(rest, parts, c, s, elbows):
    if not parts:
        return rest
    deformed = [rotate(rest, elbows[j], c, s) for j, _ in parts]
    regular = 1 - sum(w for _, w in parts)
    return (rest[0] * regular + sum(p[0] * w for p, (_, w) in zip(deformed, parts)),
            rest[1] * regular + sum(p[1] * w for p, (_, w) in zip(deformed, parts)))


def build():
    src = (source.ROOT / source.GLB).read_bytes()
    document, geometry = source.parse_glb(src)
    manifest = json.loads(source.source(rig.MANIFEST))
    weights = (source.ROOT / rig.WEIGHTS).read_bytes()
    rig.validate(manifest, weights)
    source.need(manifest["generatorRevision"] == "palm-attachment-2", "Use repaired A18 weights")
    raw = {n["name"]: rig.positions(document, geometry, n) for n in document["nodes"] if "mesh" in n}
    fingers = finger_rest_positions(raw)
    rim = max(abs(p[0]) for points in (list(raw.values()) + list(fingers.values())) for p in points)
    source.need(rim < 3400.0, "Anatomy escapes x envelope; new plate clearance assessment needed")
    elbows = {j["index"]: tuple(j["pivot"][1:]) for j in manifest["joints"] if j["index"] in (4,7)}
    elbows = {1: elbows[4], 2: elbows[7]}
    common = rig.mean_point(elbows[1], elbows[2])
    e_delta = hypot(*(rig.diff(elbows[1], elbows[2])))
    g_yz = GRIPS[0][1:]
    path_yz = [rotate(g_yz, common, cos(-radians(93) * i / 1200), sin(-radians(93) * i / 1200)) for i in range(1201)]
    y0, y1, z0, z1 = span(path_yz)
    # Maximum point-to-ideal-axis discrepancy within the absolute body x-envelope.
    # Each real hand is ≤e_delta from the common rotation center's ideal counterpart.
    # Therefore shaft projection can tilt ≤2*e_delta/GRIP_DISTANCE; use an extra unit
    # for discretization and the dot-product correction of a tilted projected line.
    tilt = 2 * e_delta * (rim + 30) / GRIP_DISTANCE + 1.0
    source.need(rim + 25 < COLLAR_INNER, "Plate/collar enters anatomy x envelope")
    by_name = {m["name"]:m for m in manifest["meshVertexWeights"]}
    runtime = []
    static_pruned = 0
    for n in document["nodes"]:
        name = n["name"]
        if name not in raw:
            continue
        pts = fingers.get(name, raw[name])
        rest = [(y,z) for x,y,z in pts]
        box = span(rest)
        row = by_name[name]
        p = row["offset"]
        packed = list(struct.iter_unpack("<BBBB", weights[p:p + 4 * row["vertices"]]))
        moved = []
        groups = set()
        max_speed = 0.0
        for v,(a,b,w0,w1) in zip(rest,packed):
            active = [(affects(j), w/255.0) for j,w in [(a,w0),(b,w1)] if w and affects(j)]
            moved.append(active)
            groups.update(j for j,_ in active)
            fixed = 1 - sum(w for _,w in active)
            if fixed > .000001:
                groups.add(0)
            # Relative speed in the co-rotating centered bar plane. A rigid hand
            # point's relative speed is just the (tiny) different elbow pivot.
            speed = fixed * hypot(*rig.diff(v,common)) + sum(
                w * hypot(*rig.diff(elbows[j],common)) for j,w in active)
            max_speed = max(max_speed,speed)
        primitive = document["meshes"][n["mesh"]]["primitives"][0]
        if groups == {0}:
            # Shaft trajectory is fully contained in this box (±5 raw units
            # slack beyond the sampled path far exceeds the arc's step error).
            safe = 5 + SHAFT_RADIUS + tilt
            lo,hi,back,front = box
            if hi < y0-safe or lo > y1+safe or front < z0-safe or back > z1+safe:
                static_pruned += 1
                continue
        triangles = glb.inherit_faces(document,geometry,primitive)
        runtime.append((name,rest,box,moved,groups,max_speed,triangles))
    return runtime, elbows, common, tilt, static_pruned, len(fingers)


def verify():
    runtime, elbows, common, tilt, static_pruned, digits = build()
    samples = ANGLE_STEPS + 1
    half_step = radians(93 / ANGLE_STEPS) * .5
    minimum = float("inf")
    nearest = ""
    at = None
    min_fingers = {}
    contact_error = 0.0
    inspected = 0
    for i in range(samples):
        radians_i = -radians(93) * i / ANGLE_STEPS
        c,s = cos(radians_i),sin(radians_i)
        a = rotate(GRIPS[0][1:],elbows[1],c,s)
        b = rotate(GRIPS[1][1:],elbows[2],c,s)
        center = rig.mean_point(a,b)
        contact_error = max(contact_error, (hypot(GRIP_DISTANCE,*rig.diff(a,b)) - GRIP_DISTANCE) / 2.0)
        for name,rest,box,moves,groups,speed,faces in runtime:
            is_digit = " phalanx of " in name and ("finger" in name or "thumb" in name)
            expanded = SHAFT_RADIUS + tilt + speed * half_step
            if is_digit:
                # Report attachment locality per named digit, not just whole-body noncontact.
                expanded += 95.0
            hull = [corner for j in groups for corner in
                    (corners(box) if j == 0 else [rotate(p,elbows[j],c,s) for p in corners(box)])]
            if distance_aabb(center, span(hull)) > expanded + 100:
                continue
            deformed = rest if groups == {0} else [transformed(p,w,c,s,elbows) for p,w in zip(rest,moves)]
            if distance_aabb(center, span(deformed)) > expanded + 100:
                continue
            closest = float("inf")
            for a,b,d in faces:
                tri = (deformed[a],deformed[b],deformed[d])
                if distance_aabb(center, span(tri)) > expanded+100:
                    continue
                inspected += 1
                closest = min(closest, dtriangle(center,*tri))
            closest = sqrt(closest)
            gap = closest - SHAFT_RADIUS - tilt - speed * half_step
            if gap < minimum:
                minimum, nearest, at = gap, name, i
            if is_digit:
                key = name.split(" of ")[1]
                observed_upper = closest - SHAFT_RADIUS + tilt + speed * half_step
                score = min_fingers.get((key, i), float("inf"))
                if observed_upper < score:
                    min_fingers[key, i] = observed_upper

    source.need(contact_error <= 0.01, "Rigid-bar two-palm axial contact error exceeded")
    source.need(minimum > 0, f"Possibly intersecting live geometry {nearest} at {at} degrees; bound {minimum}")
    source.need(len(min_fingers) == len(FINGERS) * 2 * samples, "Some digit not close to both intended grasps")
    worst_named_contact_gap = max(min_fingers.values())
    source.need(worst_named_contact_gap <= 85.0, "Bar falls too far from a named gripping digit")
    print(f"Checked {samples} full elbow-angle samples and between-sample clearance; inspected {inspected} candidate triangles")
    print(f"Body outside collars and plates by x envelope; static broad phase pruned {static_pruned} meshes; {digits} posed phalanges")
    print(f"Rigid bar vs two hand anchors max axial residual {contact_error:.8f} raw units")
    print(f"Conservative minimum shaft clearance: {minimum*.1:.3f} mm ({nearest}, {at} degrees)")
    print(f"Maximum per-digit estimated closest standoff: {worst_named_contact_gap*.1:.3f} mm (skin absent)")
    print("PASS: triangle and continuous angle bounds for the proved generated geometry; rendered/expert checks still required.")


if __name__ == "__main__":
    try:
        verify()
    except (KeyError, OSError, ValueError) as exc:
        print("BARBELL GEOMETRY FAILED: " + str(exc), file=sys.stderr)
        sys.exit(1)
