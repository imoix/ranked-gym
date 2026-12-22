# alpha19 rg097: low cable feasibility seam

Status: independently geometry-verified, unregistered domain candidate. Exercise text already identifies the two-handed low-pulley straight-bar curl, not rope/upper pulley. No renderer change, supplied attachments, app listing, new clip status, review claim, training advice or export.

- Original primitive dimensions in the existing rig coordinate convention are visual only. A floor base, upright and twin cheeks attach the lateral low pulley axle; the grooved rim is stationary. The outgoing cable centreline is tangent to the pulley edge facing the athlete and connects in a straight line to an articulated swivel anchored at the centre of the shared, independently validated straight handle. No loose ends, plates, loaded barbell or simulated weight stack. Internal cable routing is not modelled.
- Engine API: provide a finite world-space `TechniqueCableBarFrame19(center, gripAxis)` from a single rigid bar and its coupled palm contacts. `TechniqueLowCable19.frame(...)` returns null on an invalid transform/line, otherwise exposed swivel and cable cylinders. Render `stand` once and `frame` in the same world-space/depth pass as the actor, no camera-dependent resampling. Renderer must distinguish generic stand, pulley rim and line and must not draw dumbbells or plates. Do not infer grasp from this geometry.
- `checkSampledLoop` is deliberately scoped: dense phase samples and correctly closed bar loop, conservative body capsules and separate checks against the cable, swivel and stand. The first engineering fixture uses synthetic body bounds; the independent real-mesh verifier below supplies clearance on the actual authored track. Final rendering still must verify lighting and occlusion, no visual collision or clipping, loop/repeat and emulator behaviour. SDD separately requires subject-matter professional acceptance; this work cannot supply that.


## Exact rig verification

The candidate uses the *same world-space straight two-hand geometry* as the pinned, independently verified rg013 skeleton track. It draws one bare cylindrical cable handle (radius 125, half-length 3340, known hand contacts at ±2570 in 10,000 units/m). This is a strict geometric subset of the previously proved rg013 shaft, without the barbell-specific collars and plates. The existing rest-to-top range is the entire elbow path; the return repeats that range in reverse and no limb other than the elbow tracks is reauthored. `TechniqueLowCableRig19Test` evaluates the real Kotlin sample at 513 phase points, confirming fixed feet, unchanged independent rigid hand contacts, valid cable and swivel, exact closure, and the known rest/top poses.

Reproduce the real mesh check (use the same checkout for both arguments once merged):

`python -B tools/verify_low_cable19.py --barbell-worktree <verified-rg013-checkout>`

The pinned rig/trajectory and repaired GLB weights supply 634 actual anatomy meshes, including all 28 transformed phalanges. For moving surfaces, triangle distances in the near-centre cable slab subtract cylinder radii, bounded maximum mesh/prop speeds over the 0.5° sample spacing, and an extra two source units for numeric allowance. Outside the slab, the fixed X envelope proves separation conservatively. Stand separation uses the maximum possible posed mesh depth, independent of sample spacing.

- 187 actual elbow-angle samples; 87 close projected triangle observations.
- Continuous conservative minimum cable/swivel body clearance 44.793 mm, nearest comparison left adductor at rest.
- Continuous conservative minimum fixed stand body clearance 505.983 mm.
- Straight taut segment pays out from 1026.44 to 1291.10 mm. Rigid two-hand axial mismatch was approximately 0.000014 mm in the independent verifier; Kotlin uses a separate <0.002 mm assertion.
- Offline `:domain:test` executes the four synthetic component tests plus two exact runtime-track tests.

For Android the former body-only camera is insufficient. Start the exact cable scene around yaw 60–65°, aim at world (0,8600,3900), and provide aspect-aware framing including the floor base and feet. Inspect initial composition and orbit, pause/seek/repeat, scaling, same-depth occlusion, pulley/handle recognizability, and text fallback. These tests do not supply a screenshot, APK signoff, professional review, or a claim about human bodies or equipment.
