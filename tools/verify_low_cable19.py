"""Reproduce the rg097 conservative clearance check on the actual authored anatomy and path.

Run this script with --barbell-worktree pointing at the verified rg013 tree (from a merged
checkout, pass that same checkout). Uses its exact read-only GLB/weights/finger math.
"""
import argparse
from hashlib import sha256
import json
from math import cos, hypot, radians, sin, sqrt
from pathlib import Path
import re
import struct
import sys

sys.dont_write_bytecode = True
RIG_HASH = "ce1d2f7c7c3785ed6601ffb1cbce6927d3ec22f4c267325068b13d4292b48969"
BAR_HASH = "9cc2a06b46cdeb93b297ab8bd80ec2f2ad1d14e7f4daF4ad93c3ca4ed71f7288".lower()
ROOT = Path(__file__).resolve().parents[1]
DOMAIN = Path("domain/src/main/kotlin/dev/rankedgym")
STEPS = 186
HALF_STEP = radians(93 / STEPS) * .5
KOTLIN_SLOP = 2.0
REPORT_BOUND = 500.0


def check(ok, why):
    if not ok:
        raise ValueError(why)


def verify_hash(path, expected):
    actual = sha256(path.read_bytes()).hexdigest()
    check(actual == expected, f"Unexpected {path.name} revision {actual}")
    return actual


def bounds(points):
    u, v = zip(*points)
    return min(u), max(u), min(v), max(v)


def box_sq(a, b):
    return max(0, a[0]-b[1], b[0]-a[1])**2 + max(0, a[2]-b[3], b[2]-a[3])**2


def cross(a,b,c):
    return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])


def intersects(a,b,c,d):
    return box_sq(bounds((a,b)),bounds((c,d))) <= 1e-16 and (
        cross(a,b,c) * cross(a,b,d) <= 0 and cross(c,d,a) * cross(c,d,b) <= 0
    )


def segment_triangle(a,b,tri,maths):
    c,d,e = tri
    if any(intersects(a,b,s,t) for s,t in ((c,d),(d,e),(e,c))):
        return 0.0
    return min(maths.dtriangle(a,c,d,e), maths.dtriangle(b,c,d,e),
               *(maths.dsegment(p,a,b) for p in tri))


def geometry(verify, cfg):
    source, arig, glb = verify.source, verify.rig, verify.glb
    raw_glb = (source.ROOT / source.GLB).read_bytes()
    document, blob = source.parse_glb(raw_glb)
    manifest = json.loads(source.source(arig.MANIFEST))
    weights = (source.ROOT / arig.WEIGHTS).read_bytes()
    arig.validate(manifest, weights)
    check(manifest["generatorRevision"] == "palm-attachment-2", "Unexpected binding revision")
    by_name = {m["name"]:m for m in manifest["meshVertexWeights"]}
    nodes = [n for n in document["nodes"] if "mesh" in n]
    raw = {n["name"]:arig.positions(document, blob, n) for n in nodes}
    fingers = verify.finger_rest_positions(raw)
    pivot = {j["index"]:tuple(j["pivot"][1:]) for j in manifest["joints"] if j["index"] in (4,7)}
    elbows = {1:pivot[4], 2:pivot[7]}
    check(max(hypot(*(a-b for a,b in zip(verify.GRIPS[0][1:],e))) for e in elbows.values()) < cfg["speed"],
          "Bar-centre speed assumption exceeded")
    full_z_upper = float("-inf")
    runtime = []
    nface = nlayer = 0
    for n in nodes:
        name = n["name"]
        points = fingers.get(name, raw[name])
        m = by_name[name]
        p = m["offset"]
        packed = list(struct.iter_unpack("<BBBB", weights[p:p+4*m["vertices"]]))
        check(len(points)==len(packed), "Mesh and weight length mismatch")
        rest = [(y,z) for x,y,z in points]
        moving = []
        # Convex combination of weighted vertices. X is invariant under the two X-only elbow pivots.
        max_speed = 0.0
        for q,(a,b,w0,w1) in zip(rest,packed):
            ws = [(verify.affects(j),w/255.0) for j,w in ((a,w0),(b,w1)) if w and verify.affects(j)]
            moving.append(ws)
            radii = [hypot(*(s-t for s,t in zip(q,elbows[j]))) for j,_ in ws]
            max_speed = max(max_speed,sum(w * l for (_,w),l in zip(ws,radii)))
            upper = (1-sum(w for _,w in ws))*q[1]+sum(
                w*(elbows[j][1]+l) for (j,w),l in zip(ws,radii))
            full_z_upper = max(full_z_upper,upper)
        broad = max(cfg["swivel_radius"],cfg["cable_radius"])+REPORT_BOUND+(5000+max_speed)*HALF_STEP+KOTLIN_SLOP
        if min(v[0] for v in points) > broad or max(v[0] for v in points) < -broad:
            continue
        mesh = document["meshes"][n["mesh"]]
        check(len(mesh["primitives"]) == 1, "Unexpected mesh primitive count")
        tris = glb.inherit_faces(document,blob,mesh["primitives"][0])
        nface += len(tris)
        kept = [t for t in tris if min(points[i][0] for i in t) <= broad and max(points[i][0] for i in t) >= -broad]
        nlayer += len(kept)
        if kept:
            runtime.append((name,rest,moving,max_speed,kept))
    print(f"Assets: {len(nodes)} meshes, {len(fingers)} articulated phalanges, repaired weights {manifest['weightsSha256']}")
    print(f"Slab broad phase retained {len(runtime)} meshes, {nlayer}/{nface} triangles after mesh pruning")
    return runtime, elbows, full_z_upper


def path(verify, angle, elbows, cfg):
    c,s = cos(angle),sin(angle)
    left,right = (verify.rotate(grip[1:],elbows[j],c,s) for j,grip in enumerate(verify.GRIPS,1))
    center = tuple((a+b)*.5 for a,b in zip(left,right))
    separation = tuple(a-b for a,b in zip(left,right))
    distance = hypot(5140,*separation)
    y,z = center
    ey,ez = cfg["pulley_center"]
    dy,dz = y-ey,z-ez
    r = cfg["cable_radius"]+cfg["sheave_radius"]
    d2 = dy*dy+dz*dz
    check(4500 <= y <= 15000 and 0 <= z <=6500 and dy>r and dz<-r and d2>r*r, "Path outside model envelope")
    radial = r*r/d2
    tangent = r*sqrt(d2-r*r)/d2
    exit = ey+dy*radial+dz*tangent, ez+dz*radial-dy*tangent
    ly,lz = exit[0]-y,exit[1]-z
    length = hypot(ly,lz)
    direct = ly/length,lz/length
    check(ly<0 and lz>0 and abs(sum(a*b/distance for a,b in zip(separation,direct))) <= .12, "Excess swivel tilt")
    eye = y+direct[0]*cfg["swivel_length"],z+direct[1]*cfg["swivel_length"]
    check(min(exit[0],eye[0]) > cfg["base_top"]+cfg["cable_radius"]+85 and
          max(exit[1],eye[1])+cfg["cable_radius"] < cfg["cheek_front"] and
          min(y,eye[0])-cfg["swivel_radius"] > 85 and length-cfg["swivel_length"] >= 800, "Pulley hardware clash")
    check(abs((exit[0]-ey)*direct[0]+(exit[1]-ez)*direct[1]) < 1e-7, "Cable not tangent")
    return c,s,center,eye,exit,length-cfg["swivel_length"],distance


def load_config():
    source = (ROOT/DOMAIN/"TechniqueLowCable19.kt").read_text(encoding="utf-8")
    def scalar(key):
        return float(re.search(rf"const val {key} = ([0-9]+)f",source).group(1))
    def vec(key):
        return tuple(float(x) for x in re.search(key+r"RigVector18\((-?[0-9]+)f, (-?[0-9]+)f, (-?[0-9]+)f\)",source).groups())
    base = vec(r"base = TechniqueCableBox19\(")
    cheek = vec(r"cheekLeft = TechniqueCableBox19\(")
    base_ext = vec(r"base = TechniqueCableBox19\(RigVector18\([^)]+\), ")
    cheek_ext = vec(r"cheekLeft = TechniqueCableBox19\(RigVector18\([^)]+\), ")
    return dict(pulley_center=vec(r"private val pulleyCenter = ")[1:],
                cable_radius=scalar("CABLE_RADIUS"),sheave_radius=scalar("SHEAVE_RADIUS"),
                swivel_length=scalar("SWIVEL_LENGTH"),swivel_radius=scalar("SWIVEL_RADIUS"),
                handle_radius=scalar("HANDLE_RADIUS"), handle_half=scalar("HANDLE_HALF_LENGTH"),
                body_margin=scalar("BODY_MARGIN"),speed=4000.0,base_top=base[1]+base_ext[1],
                base_front=base[2]-base_ext[2],cheek_front=cheek[2]-cheek_ext[2])


def run(root):
    print("Rig18:", verify_hash(root/DOMAIN/"Rig18.kt",RIG_HASH))
    print("TechniqueBarbell19:", verify_hash(root/DOMAIN/"TechniqueBarbell19.kt",BAR_HASH))
    sys.path.insert(0,str(root/"tools"))
    import verify_barbell19 as verify
    cfg = load_config()
    # A same-pivot subset of the already independently verified bare shaft (no collar/plate geometry).
    check(cfg["handle_radius"] == verify.SHAFT_RADIUS and 2570 < cfg["handle_half"] < verify.COLLAR_INNER,
          "Cable handle must preserve both exact contacts and stay inside proved bare shaft")
    # Analytic endpoint derivative bounds wrt elbow radians. Domain enforces d >= 3100.
    r, d, bar = cfg["sheave_radius"]+cfg["cable_radius"], 3100.0, cfg["speed"]
    exit_speed = r*(bar/d + r*bar/(d*d*sqrt(1-(r/d)**2)))
    eye_speed = bar + cfg["swivel_length"]*(bar+exit_speed)/(d-r)
    check(max(bar,exit_speed,eye_speed) < 5000, "Cable speed bound assumption exceeded")
    runtime, elbows, full_z_upper = geometry(verify,cfg)
    stand_gap = cfg["base_front"] - full_z_upper - KOTLIN_SLOP
    check(stand_gap > cfg["body_margin"],"Body may collide with fixed cable stand")
    minimum,pair,tri_count = REPORT_BOUND,("conservative reporting floor",""),0
    shaft_error=0.0
    length_min,length_max = float("inf"),0.0
    for i in range(STEPS+1):
        c,s,center,eye,exit,length,span = path(verify,-radians(93)*i/STEPS,elbows,cfg)
        shaft_error=max(shaft_error,abs(span-5140)*.5)
        length_min,length_max = min(length_min,length),max(length_max,length)
        for name,rest,moves,speed,faces in runtime:
            ps = [verify.transformed(v,w,c,s,elbows) for v,w in zip(rest,moves)] if speed else rest
            meshbox = bounds(ps)
            temporal = (5000+speed)*HALF_STEP+KOTLIN_SLOP
            for tag,a,b,radius in (
                ("swivel",center,eye,cfg["swivel_radius"]),
                ("cable",exit,eye,cfg["cable_radius"]),
            ):
                cutoff = (minimum+temporal+radius)**2
                box = bounds((a,b))
                if box_sq(box,meshbox) > cutoff:
                    continue
                for f in faces:
                    tri = tuple(ps[k] for k in f)
                    if box_sq(box,bounds(tri)) > cutoff:
                        continue
                    tri_count += 1
                    gap = sqrt(segment_triangle(a,b,tri,verify)) - radius - temporal
                    if gap < minimum:
                        minimum,pair = gap,(name,f"{tag} at {93*i/STEPS} degrees")
    print(f"Line lengths {length_min*.1:.2f}~{length_max*.1:.2f} mm; axial residual max {shaft_error*.1:.8f} mm")
    print(f"Conservative continuous stand clearance: {stand_gap*.1:.3f} mm (world Z envelope)")
    print(f"Conservative continuous cable/swivel clearance: {minimum*.1:.3f} mm, {pair}; {tri_count} triangle observations, {STEPS+1} poses")
    check(shaft_error <= .01 and minimum >= cfg["body_margin"],"Insufficient real geometry clearance")
    print("PASS: fixed supported sheave, no plate/collar handle subset, continuous conservative body clearance. Render/reviewer pending.")


if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--barbell-worktree",type=Path,default=ROOT)
    try:
        run(ap.parse_args().barbell_worktree.resolve())
    except (ValueError,OSError,KeyError,AttributeError) as exc:
        print(f"LOW CABLE VERIFICATION BLOCKED: {exc}",file=sys.stderr)
        sys.exit(1)
