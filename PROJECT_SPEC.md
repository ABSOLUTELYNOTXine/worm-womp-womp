# WORM WOMP WOMP — Project Concept and Technical Specification

> This document records the project concept, intended behavior and implementation status. Current-status sections and versioned implementation records distinguish implemented systems from planned behavior.

Version numbering follows the release sequence 0.5.1 through 0.5.9, then 0.6.x and 0.7.x feature releases. Never create version 0.5.10.

## 1. Project Overview

**Target platform:** Minecraft 1.20.1, Forge.

**Concept:** A large, purple, segmented ambush predator inspired by marine polychaete worms such as the Bobbit worm. It is its own animal, not a Kraken reskin and not a thirty-block boss.

The creature primarily hunts players, but nearby mobs can also trigger some of its detection behavior. It lives in deep oceans, spends most of its time buried in suitable terrain or concealed inside walls, detects nearby movement through its sensory feelers and activity on sandy ground, then emerges, grabs its target and pulls it back into its hiding place.

The AI should remain relatively simple and animal-like. The difficult and highly polished part of the project is the procedural body, physical contact, and movement quality.

## 2. Current Model and Body Layout

- The anatomy concept is built around **five major body sections**, with a distinct head and tail.
- The current committed Blockbench rig keeps the body as independently controlled groups: `head`, `seg_02`, `seg_03`, `seg_4`, `seg_05`, `seg_06` and `tail`.
- The head contains the jaws, two maxilla groups and three sensory feelers.
- Keep the current groups independent. Do not merge, rename or re-parent them as a shortcut for the first swimming implementation.
- The current `.bbmodel` contains **45 cubes and 16 group bones**.
- The model's full visible span is approximately **339 pixels** in the Blockbench coordinate space, including the projecting feelers and tail. The effective body length and final in-game scale still need to be judged in Minecraft.
- Earlier estimates of roughly 10 blocks were only planning estimates; do not treat them as the current confirmed scale.
- The repository includes the actual model and texture sources, so geometry-first placeholder integration is no longer the current state.

### Prepared Blockbench Outliner Hierarchy

The current committed model `bobbit_worm.bbmodel` contains 45 cubes. Its working hierarchy is:

```text
root
└── body
    ├── head
    │   ├── jaw_l
    │   ├── jaw_r
    │   ├── max_l
    │   ├── max_r
    │   ├── feel_1
    │   ├── feel_2
    │   └── feel_3
    ├── seg_02
    ├── seg_03
    ├── seg_4
    ├── seg_05
    ├── seg_06
    └── tail
```

The head group contains its shell, collar and side rails directly. The main jaw groups `jaw_l` and `jaw_r` contain only their moving arm / tip geometry (`arm_a`, `tip`, `arm_b`). The two cubes named `root` and `inner` that were previously placed inside each jaw group are **not jaw geometry**: they form the base of the corresponding maxilla and are children of `max_l` or `max_r`. Each maxilla group therefore owns `root`, `inner`, `max_root` and `max_tip`. The three sensory feelers each have their own group.

Correct outliner membership:
```text
head
├── jaw_l
│   ├── arm_a
│   ├── tip
│   └── arm_b
├── jaw_r
│   ├── arm_a
│   ├── arm_b
│   └── tip
├── max_l
│   ├── root
│   ├── inner
│   ├── max_root
│   └── max_tip
└── max_r
    ├── root
    ├── inner
    ├── max_root
    └── max_tip
```

### Working pivot positions

These are the current pivot coordinates in the committed `bobbit_worm.bbmodel`. They are initial rig values; inspect their rotation behavior in Blockbench before making animation code depend on them.

| Group | Pivot (X, Y, Z) |
|---|---:|
| root | (0, 0, 0) |
| body | (24.5, -115.5, -1.5) |
| head | (24.5, -60, -1.5) |
| seg_02 | (24.5, -60, -1.5) |
| seg_03 | (24.5, -97, -1.5) |
| seg_4 | (26, -134, -1.5) |
| seg_05 | (24.5, -171, -1.5) |
| seg_06 | (24.5, -208, -1.5) |
| tail | (24.5, -245, -1.5) |
| jaw_l | (26.5, -11, -11) |
| jaw_r | (26.5, -11, 8) |
| max_l | (18.5, -15, -9) |
| max_r | (18.5, -15, 6) |
| feel_1 | (40, -11, -1.5) |
| feel_2 | (38, -11.15, 8.73) |
| feel_3 | (38, -11.15, -11.86) |

Rigging rules:
- `root` is the stable model root.
- `body` is the common parent for overall body orientation, including alignment for floor and wall hiding.
- The five large body-segment groups (`seg_02` through `seg_06`) are siblings under `body`, not nested into a transform chain. `head` and `tail` are also siblings.
- The body segments are placed by the procedural path controller, so avoid accumulated parent rotations from a bone chain.
- The two maxilla groups stay independent from the main jaw groups.
- Each feeler is an independent group.
- Keep pivots at their intended attachment / joint points. Do not reset every pivot to the model origin.
- Do not create one bone per cube. Static geometry stays grouped under the logical part that owns it.
- Runtime contact AABBs are part of gameplay logic, not visual model bones.

The corrected rigging pass changed element display names, group membership and the outliner. The four maxilla-base cubes were moved from `jaw_l` / `jaw_r` into `max_l` / `max_r`; they retain their original geometry, coordinates, rotations and UV face data. All 45 source cubes retain their geometry, coordinates, rotations and UV face data. The committed Blockbench file includes a 512×512 base texture. A separate glow texture is also stored in the repository and is rendered in a dedicated full-bright emissive pass by the native renderer.

### Head and appendages

The head has:
- a movable jaw apparatus used for grabbing;
- sensory feelers that can trigger an aggressive response when touched;
- small bioluminescent details.

Do not call the jaws *chelicerae*. Chelicerae are structures associated with arachnids. Use **jaws** or **jaw apparatus** in project documentation. Use **feelers** for the sensory appendages until their final anatomical naming is settled.

## 3. Visual Direction and Bioluminescence

The intended visual direction is:
- a predominantly purple / violet body;
- subtle blue and pink iridescent variation;
- a strong segmented silhouette;
- restrained bioluminescence, especially at the tips of the feelers and around the head, with a few smaller points along the body.

The creature should not look like a brightly lit decoration. Its light can be subtle while idle and become more noticeable during detection or an attack.

Keep these two visual effects distinct:
- **Iridescence:** the surface colour shifts with lighting and viewing angle.
- **Bioluminescence:** dedicated emissive details that appear to produce their own light.

Emissive rendering does not automatically illuminate nearby world blocks. Actual light emission into the world is a separate feature and is not currently a requirement.

## 4. Spawning and the Initial Search

The creature must **not spawn already buried**.

It spawns in the water as a visible creature. It then searches for a suitable hiding place and buries itself. Finding and entering a valid hiding place is part of its normal behavior, not an optional outcome.

The creature must validate a site **before committing to it**. It checks that:
- the candidate material is allowed;
- there is sufficient depth;
- there is enough room for the creature and its planned burrow volume;
- the terrain geometry allows the creature to enter and occupy the hiding place.

It must not select a site that is too shallow or too small for its body. Until it finds a valid site, it swims and continues searching.

The search should not consist of repeatedly checking a nearby point only a few blocks away. When a candidate area is unsuitable, the creature should continue travelling and searching farther away instead of behaving as though the next valid location must be within ten blocks. No fixed travel distance is specified at this stage.

The primary habitat is the deep ocean. Exact spawn rates, depth ranges and group size have not been specified.

## 5. Burrow Materials and Site Validation

### Candidate materials

The current candidate list is:

- Sand
- Suspicious Sand
- Gravel
- Suspicious Gravel
- Dirt — proposed, but not fully confirmed

Suspicious Sand and Suspicious Gravel are explicitly part of the material discussion, not accidental omissions. Their special archaeological data must not be silently lost or corrupted by site checks or burrow creation. The exact interaction with these blocks still needs a deliberate implementation decision.

For now, “Dirt” means the ordinary Dirt block only. Grass Blocks, rooted dirt, coarse dirt and other soil-like blocks are not automatically included.

### Burrow dimensions

The planned opening / cleared volume is approximately:
- **2×2 blocks**, or
- **2×3 blocks**, depending on the final creature dimensions.

The final cross-section must be selected after the in-game scale and hitbox layout are known.

### Entering the burrow

The creature enters **rear-first**. It backs into the selected terrain rather than diving head-first.

As it moves inward and downward, the blocks occupying the required passage volume are removed. The creature then settles inside the prepared hiding place.

Only approved materials within the required passage volume may be removed. This is not permission to tunnel through arbitrary terrain.

## 6. Burrows in Walls

The creature can also hide inside walls, not only beneath horizontal ground.

Wall hiding should use the same overall burrow and procedural-body systems. The main difference is the local orientation of the creature relative to the surface.

The system needs to account for the surface normal so that the head, body segments and contact areas are oriented correctly for a vertical hiding place. Wall burrows should not require an entirely separate body controller.

The exact supported wall materials and the final shape of a wall entrance remain to be specified alongside the general terrain rules.

## 7. Movement Through Soft Materials

Sand, gravel and the other approved soft materials must not behave like an absolute movement barrier for the creature.

This does **not** mean that the creature has unrestricted noclip.

The intended contact behavior is:
- contact hitboxes still detect nearby terrain;
- approved soft materials apply weaker repulsion / resistance than solid obstacles;
- the creature may occasionally pass partly through these materials, but this should be uncommon and is not the preferred way to move;
- hard, unsuitable blocks apply stronger resistance.

The contact system should therefore use a lower repulsion response for the approved soft materials. This is a material-dependent contact response, not a global collision disable.

The exact resistance values and the final list of materials that use the reduced response will be tuned during implementation.

### Current implemented status through 0.6.1

The exposed seafloor crawler uses the movement and route behavior restored from 0.4.8. Crawl routing uses one consistent 1.05-block support-surface transition limit in both route evaluation and corridor smoothing. One-block changes remain terrain-following transitions; ledges of two blocks or more are rejected for alternate routing. The crawler does not preserve a permanent starting-height baseline and is not forced to return to its original surface after crossing terrain.

During crawling, model OBB block-contact solving remains disabled, matching 0.4.8. Floor following is handled by the original crawl controller and articulated shell support solver. Swimming retains model-derived block contacts, and living-entity collision handling continues to use the model-derived physical collision snapshot.

The creature retains 80 HP. Every model cube has an explicit damage class stored on its OBB. The parent entity keeps its compact 0.01×0.01 tracking anchor and is not exposed as one merged target box. The client tests the attack ray against the 45 individual interaction OBBs; the server repeats the exact ray test, checks block occlusion and reach, and applies only the struck part's damage class. Physical OBBs remain separate from interaction OBBs.

Custom server simulation now exits when the entity is no longer alive, and failed open-water route searches advance their deterministic candidate sequence and preferred direction. Living-entity collision processing first checks each worm's immutable union hitbox bounds as a broadphase only. Actual overlap and repulsion vectors are calculated from OBB-versus-entity-hitbox SAT contacts. A bounded outward velocity impulse accompanies a block-safe positional correction. The crawler also derives segment yaw from local path tangents, banks into turns by up to 42 degrees and can pitch along terrain up to 45 degrees while keeping its feeler-bearing dorsal side toward the upper side of the terrain frame. Open-water swimming keeps the long body axis horizontal, handles waypoint-height differences through a separate vertical velocity controller, and keeps the dorsal side upright instead of pitching the whole body toward every vertical waypoint.

## 8. Leaving an Unusable Burrow and Searching Again

If the current hiding place becomes unsuitable, the creature emerges and searches for another valid one.

It should not simply move to the next nearby patch of sand. It should travel farther and continue searching until it finds a site that passes the same depth, material and available-space checks used for its initial burrow.

Swimming is therefore primarily associated with:
- the initial search after spawning;
- relocation after the current burrow becomes unsuitable.

The creature should spend most of its life hidden, so swimming remains relatively uncommon.

### What happens to the old burrow?

The possibility of restoring the old terrain after the creature leaves is still open. This may be useful to avoid leaving the ocean floor full of permanent holes, but it must not be treated as a decided behavior yet.

No implementation should silently assume that old burrows are always left open or always restored. The desired cleanup / restoration rule is pending.

## 9. Detection

The creature has three planned detection triggers.

### 9.1. Contact with the feelers

When a player touches the sensory feelers:
- the creature detects the contact;
- it becomes aggressive immediately;
- it begins emerging / lunging and attempts to grab the target.

This is the most direct trigger.

### 9.2. Player activity on sand within a 9×9 area

The creature can detect a player moving across sand within an approximately **9×9-block area** around its hiding place.

This is a detection rule, not a requirement for a visible sand-displacement effect. No moving-sand visuals or ambient sand particles are currently specified.

After detecting the player, the creature emerges and attempts to attack.

### 9.3. A player or mob remains nearby for too long

If a player or mob stays within the detection area long enough, the creature also detects it.

This trigger uses a slower emergence:
1. The creature begins to emerge gradually.
2. The head and first segment become visible.
3. Once at least one segment has emerged, the movement accelerates sharply.
4. The remaining body follows quickly and the creature attacks.

The contrast between slow initial emergence and the sudden acceleration is intentional.

The exact timer, detection-area origin and reset conditions can be tuned during implementation. The 9×9 area is an approximate intended area, not a confirmed final hitbox.

## 10. Attack and Procedural Grab

The attack must be driven by the procedural model, not by a collection of pre-authored attack animations.

The intended sequence is:
1. The head turns and aims toward the target.
2. The jaws open and orient toward the calculated grab point.
3. The creature rapidly extends toward the target.
4. The jaws close around the grab point.
5. If the grab succeeds, the target is held.
6. The creature pulls the captured target back toward its hiding place.

### Procedural jaw targeting

The jaws should respond to the target's position relative to the head:
- calculate the target position in world space;
- transform it into the head's local coordinate space;
- calculate target positions and orientations for the movable jaw parts;
- smoothly move the jaw parts toward those targets;
- transition into the holding position when the grab succeeds.

The jaws should not simply play a fixed open-bite-close animation.

## 11. Player Capture and Seat

When the creature successfully grabs a player, the player is attached automatically to an invisible seat point. The current concept is to use an invisible ArmorStand as the seat carrier.

Requirements:
- boarding happens automatically as part of the grab;
- the player does not need to press Shift to start the capture;
- the passenger must not use the default sitting pose;
- the passenger position is controlled by the grab point on the creature's head;
- when released, the passenger is dismounted and the temporary seat carrier is removed.

The intended result is similar in principle to the passenger handling used by Create: Kraken, but the implementation must target Forge 1.20.1 rather than assuming that 1.21.1 code can be copied directly.

The exact handling of mob capture is not yet specified to the same level as player capture.


### Body-part damage profile

0.5.3 assigns an explicit damage class to every model-derived OBB. The parent entity retains its compact tracking anchor rather than an oversized merged target box. Per-cube OBB definitions remain separate model-space interaction and physical volumes.

- Maximum health is 80 health points (40 hearts).
- Jaw and maxilla parts `jaw_l`, `jaw_r`, `max_l` and `max_r` are protected from ordinary impacts and play a distinct impact sound.
- Main `shell` hitboxes on the head and articulated body sections have a fixed 3.0 damage value.
- Vulnerable non-shell details, sensory feelers and tail parts have a fixed 1.0 damage value.
- Missing damage classifications fail model validation, so new model cubes cannot silently inherit a default value.

The precise vanilla impact sound for jaw/maxilla hits and final damage tuning remain subject to live gameplay review.
### Breaking free by stunning the creature

A successful grab must be interruptible. The player cannot dismount by pressing Shift, but the creature can be forced to release its captive when it receives enough qualifying damage during the grab / hauling state.

Initial stun proposal:

- Track qualifying damage received during the active attack and capture, using a bounded rolling window rather than a permanent meter.
- **12 damage points within 40 ticks** from vulnerable shell hits are the starting stun threshold.
- Reaching the threshold interrupts the current attack, releases the passenger at a checked safe position near the burrow entrance / last safe point, and puts the worm into a **60-tick stun**.
- A jaw hit that is immune to damage cannot fill the stun meter. Weak feeler/detail hits do not contribute to this first version of the stun threshold.
- The captive cannot be immediately re-captured during the short release-protection window.
- Another player must have a reliable way to rescue the captive by damaging the worm. Whether a captive can also land a valid attack from the held position is an additional interaction to test; Shift is never an escape action.

Initial captive damage proposal:

- A successful bite / grab deals **4.0 damage points once**.
- The hauling movement itself deals no repeated damage ticks. The danger comes from being held and pulled toward the burrow, leaving a rescue window.
- After the captive is fully inside the burrow, the creature may deal **2.0 damage points every 40 ticks** while holding it. This stops immediately when the creature is stunned or the captive is released.

The bite and post-capture values are provisional. The capture must remain interruptible before the captive is carried fully into the burrow, and the release position must never place the player inside solid terrain.

### Procedural jaw movement during a grab

The jaws currently have an open resting pose. Their movement during a grab must be calculated from local target vectors, not authored keyframes, animation clips or a fixed canned sequence.

The intended directional progression is:

1. **Prepare upward:** the jaw parts move upward in the head's local two-dimensional working plane, away from their open resting positions.
2. **Converge sideways:** the two sides move toward one another, with each side targeting the opposing side of the jaw apparatus.
3. **Fold downward and inward:** the upper approach vectors guide the jaw parts down into the body's interior, closing around the grab point rather than simply meeting in front of the mouth.
4. **Clamp and hold:** once the grab is confirmed, jaw motion relative to the head stops completely. No idle sway, spring recoil or procedural noise may continue while the jaws are locked.

Each stage is represented by a live local-space vector target. Smooth acceleration, damping and bounded angular velocity move the jaw parts toward those targets. Transitions are triggered by the actual grab / contact state, not by playing a timed animation. The jaw hitboxes must use the same transforms as the visible geometry. When the hold is released or interrupted, the jaws return smoothly to their open resting position.

The final two-dimensional working plane, vector axes, pivots and exact target points must be derived from the current Blockbench rig. Do not assume that the current open pose is already a correctly rigged neutral pose.

### Motion smoothness and server performance

The procedural body and jaw system must remain smooth without causing a noticeable server tick-rate drop, including when multiple worms are active.

Requirements:

- Keep the server authoritative for body positions, collisions, hit resolution, capture and stun state. Clients interpolate received motion; they must not run a second independent gameplay simulation.
- Use bounded, reusable movement-history buffers. Body segments follow the recorded path at their intended spacing instead of teleporting directly toward the latest head position.
- Use acceleration, damping and turn-rate limits for head direction, body following, jaw vectors and pull movement. Avoid instant velocity or rotation changes except where a discrete collision correction is required.
- Route searches run only when a route is needed, exhausted or invalidated. Do not run a full A* search or scan a large terrain volume every tick.
- Keep pathfinding node visits, collision iterations and candidate-hitbox checks explicitly bounded. Reuse the per-tick collision snapshot for all relevant collision and damage queries.
- Do not create or destroy temporary passenger entities repeatedly during the capture. Create the invisible ArmorStand carrier only for an active player capture and remove it on every release, stun, death, unload or disconnect path.
- Avoid unbounded entity, block or chunk scans. Any search must have a defined spatial and iteration limit.
- Profile at least 1, 5 and 10 simultaneously active worms, including swimming, floor movement, burrowing, collision and a player-capture scenario. Record server MSPT/TPS as well as client frame rate; a visually smooth client does not prove that server simulation is inexpensive.

No exact per-entity millisecond budget is set yet. First measure the real workload on the target Forge 1.20.1 server, then optimize the measured hot paths instead of adding speculative complexity.

## 12. Fully Procedural Movement — Non-Negotiable Requirement

> **NON-NEGOTIABLE: FULLY PROCEDURAL MOTION.** There must be no authored animation clips, keyframes, timelines, animation presets, canned poses or pre-scripted movement sequences anywhere in the finished creature. This includes idle, swimming, turning, burrowing, emerging, attacking, grabbing, jaw movement and feeler movement. Every transform must be calculated at runtime from the creature's actual movement state, path history, target positions, contact data and physical response. A loop of fixed sine waves or a sequence of stored poses is not an acceptable substitute for the procedural body system.
>
> This requirement is an architectural constraint, not a preference or a later polish task. Do not weaken it for convenience, implementation speed or because an animation library makes authored clips easier.


**The creature will have no pre-authored animation clips. All movement and poses must be calculated procedurally.**

This applies to:
- body locomotion;
- turning;
- burrowing and emerging;
- lunging;
- jaw movement;
- feeler movement;
- pulling a captured target;
- retreating into a burrow;
- swimming.

Do not create conventional keyframed animation clips as substitutes for the procedural system.

The word **procedural** here means live runtime calculation, not merely that code starts or blends a prebuilt animation.

Strict implementation rules:
- Do not add animation JSON clips, keyframe tracks, timelines, animation controllers that play authored sequences, canned movement states or stored pose sequences.
- Do not use fixed looping sine-wave offsets as the final body-motion solution. A limited oscillatory term may only be used as a physically grounded secondary effect inside the full controller; it must not replace path following, inertia, collision response or segment dynamics.
- The head's movement path and physical state drive the body. Each segment follows the recent path at its own spacing, with tangent-based orientation, delayed response, inertia, damping and controlled compression / extension.
- Jaw and feeler motion is calculated from live targets, contacts and physical response, not selected from a list of prebuilt poses.
- A rendering or model library may be used only for geometry, rig access and rendering features such as emissive layers. It must not own, define or play the creature's movement. Its animation-clip pipeline is not part of this project's architecture.
- The current simple sine-based offsets in the 0.1.0 prototype are temporary visual test movement only. They are explicitly **not** the accepted final procedural system and must be replaced.

**Reference standard:** use the articulated movement and physical interaction quality sought in Create: Kraken as a technical quality reference: convincing runtime procedural movement, precise body-part hitboxes and real physical contact behavior. The implementation must still be designed for this project's Forge 1.20.1 target; do not blindly copy code written for another Minecraft version.


### Segment movement

A preferred foundation is a history of the head's movement path:
- record the recent head trajectory;
- place the body segments at defined distances along that path;
- orient each segment using the local direction / tangent of the path;
- allow movement to propagate from the front toward the rear;
- make each segment follow the route actually taken instead of teleporting directly toward the preceding segment's current position.

This should allow the body to follow turns and move through constrained spaces more naturally.

### Secondary motion and body dynamics

The procedural controller should support:
- segment inertia;
- delayed following during turns;
- controlled body compression and extension;
- head stabilization;
- independent, delayed feeler movement;
- jaw inertia and smooth targeting;
- residual motion that gradually settles after the main movement stops.

The target is highly polished, convincing movement comparable to high-end game creature animation. This is a visual and motion-quality target; it does not require an unnecessarily complex AI.

### One body system for different orientations

Burrowing, hiding in walls, emerging, lunging and swimming should share the same procedural foundation. Their target paths and surface orientations differ, but the underlying five-segment body controller should remain common.

## 13. Segment Hitboxes and Contact

### Required hitbox and physics layers

The finished creature requires both of the following. They serve different purposes and neither can be replaced by the entity's root AABB:

1. **Interaction / hit-detection hitboxes:** accurate body-part volumes associated with the head and each major segment. They must follow the current procedural transforms and support the correct local segment being contacted or hit.
2. **Physical collision volumes:** runtime body volumes used for actual physical response against terrain and nearby entities. They must produce local contact, repulsion, obstruction response and movement constraints rather than treating the whole creature as one point or one oversized box.

Both layers must remain aligned with the visible procedural body. They may share segment transform data, but their purposes must remain explicit; do not collapse them into one giant AABB. The exact shapes and broad-phase optimization can be chosen during implementation, but accurate per-part behavior and physical interaction are requirements, not optional polish.

The root entity AABB may remain compact for Minecraft entity bookkeeping. Inflating a render-culling box does not count as implementing physical collision or segment hitboxes.

The current entity uses a tiny tracking AABB, so its render-distance check must not rely on that physical size. Keep a normal mob-scale render distance independently of the tracking anchor. The long articulated model also opts out of third-party entity occlusion culling; normal camera-frustum culling must continue to use the expanded render bounds.


The creature must not rely on one enormous AABB as the sole hitbox for its entire long body.

The intended layout is:
- a compact root bounding box for the main Minecraft Entity;
- separate small contact hitboxes associated with the five body segments;
- dedicated head contact and grab areas;
- contact shapes derived from the current procedural segment positions.

### Contact response

When a player or mob touches a body segment, it receives a small impulse away from the local contact point. The body should not pull targets toward the root entity's center.

Normal body contact uses soft, local repulsion. The head and jaws use separate grab logic rather than sharing the ordinary segment-repulsion behavior.

### Multiplayer synchronization is an open engineering issue

The first native implementation is in place:
- the body is simulated on the server;
- six body-node offsets are sent through SynchedEntityData every second tick;
- the client interpolates those offsets for rendering;
- block and living-entity collision queries use server-side OBBs derived from the same segment transforms.

This is a starting transport and collision implementation, not a claim that multiplayer is fully validated. Test packet behavior, client interpolation, chunk unload / reload and collision consistency before treating the synchronization design as final.

## 14. Swimming

Swimming is a relatively uncommon state. The creature is primarily a burrowing ambush predator, not a constantly patrolling swimmer.

### Exploratory swimming and course behavior

- The bobbit worm is primarily a sedentary ambush predator in a burrow. Exposed travel is a relocation/search state, not a permanent patrol routine.
- Until seafloor crawling and burrowing exist, exposed movement uses a chunk-local patrol loop rather than long-distance straight travel.
- Derive the current chunk from the head's world X/Z coordinates, including for negative coordinates. Do not use whether the chunk is currently loaded as a substitute for its geometric boundaries.
- Keep the head's route inside the 16×16 XZ area of its patrol chunk, with a 1.5-block safety margin for its local movement volume after an initial inward transition when spawning near an edge. A loop around the chunk center uses a radius of roughly 4.8–5.15 blocks.
- Build the loop from successive curved arcs. Each route normally turns about 48–72 degrees; tighter turns, a large reverse turn and a change of orbit direction are valid adaptive responses to obstacles, not rare cooldown-gated events.
- Keep all A* fallback cells inside the same patrol chunk. Vertical movement remains available only when a local obstacle requires it.
- The articulated body is longer than one chunk, so the head route is chunk-bounded but trailing body sections may extend across adjacent chunk borders. Do not shorten or clip the model to fake whole-body containment.
- Generate each unobstructed patrol arc as a cubic Bézier curve whose starting tangent follows the previous route and whose ending tangent follows the next orbit tangent.
- Validate every curve against water, the head's local movement-clearance volume and the patrol chunk boundary. If an arc is blocked, try alternate local arcs, then use direction-aware A* inside the same chunk.
- Ordinary exploratory curves remain at the current height. Vertical movement is for obstacle avoidance only, not periodic diving or random depth changes.
- Follow short patrol arcs with a 2.2-block look-ahead point. The target heading must evolve progressively over the curve, not jump at individual waypoints.
- Scale propulsion continuously from positive head-to-course alignment. Never apply forward thrust while the head faces away from the course.
- Keep the physical head-to-first-shell anti-fold safety constraint separate from the navigation controller. It is only a failure guard, not a steering strategy.
- Preserve inertial shell follow, natural lateral movement and independent appendage physics. The body must follow the actual curved trajectory rather than remain aligned to a single straight forward vector.

The currently established reasons for swimming are:
- searching for a suitable burrow after spawning;
- searching for a replacement when the current burrow becomes unsuitable.

The creature continues swimming and searching until it finds a site that passes its depth, material and space checks. It must not commit to an unsuitable site and then become stuck unable to burrow.

Exact swimming speed and path selection can be tuned during implementation. Swimming should not become the creature's default long-term behavior.

## 15. Terrain Safety and Special Blocks

Burrow creation must be constrained:
- use an explicit allowlist of approved materials;
- remove only blocks within the required passage volume;
- do not tunnel through arbitrary solid blocks;
- handle Suspicious Sand and Suspicious Gravel deliberately so their archaeological data is not silently lost;
- avoid scanning or modifying large world volumes every tick;
- validate the full candidate site before beginning the burrowing process.

The exact rule for drops or restoration of blocks removed during burrowing has not been decided.

## 16. Deep-Ocean Biome

The creature's intended home is a dedicated deep-ocean biome / region provisionally referred to as **Abyss**. This is a working label, not a final in-game biome name.

### Placement and region size

- The biome should occur in the deep ocean around approximately **Y = -50**.
- It should form a substantial, coherent region, with a target minimum footprint of roughly **300×300 blocks** rather than tiny scattered patches.
- Large-scale placement should use a **Voronoi-style region layout** to create natural-looking irregular boundaries.
- Plain unconstrained random Voronoi seeds do not guarantee a minimum cell width or area. The region layout therefore needs controlled seed spacing / constrained placement and a size validation step if the 300×300 minimum is to be enforced.
- The exact vertical range, horizontal shape, spacing between regions and edge transitions remain to be tuned.

### Terrain and atmosphere

- Do not use ordinary Deepslate as the characteristic terrain of this biome.
- The biome is planned around two custom terrain blocks. Their final names, textures, material properties and exact roles are not specified yet.
- Visibility underwater should be very low.
- Use a dark underwater fog / colour treatment to establish the abyssal atmosphere.
- The seabed should remain readable at close range. Avoid making the entire scene uniformly black.

### Marine snow

Add a custom ambient particle effect inspired by marine snow:
- small, pale suspended particles drift slowly through the water;
- movement should be gentle and slightly varied, rather than a stream of identical straight falling particles;
- the visual language should resemble ordinary underwater ambient particles, but with its own size, opacity, colour and motion variation;
- density should remain restrained and should be limited to the deep-ocean biome;
- particles are environmental decoration only and do not represent a gameplay detection system.

The effect should help the player perceive depth and suspended matter in the water without obscuring the worm or its feelers.

### Bioluminescent feelers as a visual exception

The feelers are intended to be the brightest recurring detail in this biome and should read as a natural visual lure.

- Keep the base feeler texture dark / muted.
- Use a separate glow-mask texture containing only the selected luminous pixels on the feeler tips. The native renderer submits only the six marked north/south faces belonging to `feel_1_tip`, `feel_2_tip` and `feel_3_tip`; it does not redraw the complete worm mesh in the emissive pass.
- For these paper-thin tip planes, draw only the side whose transformed normal faces the current camera in both the base-texture pass and the emissive pass. The back side must not appear through the near-side texture. The emissive face sits farther outward than its matching base face.
- Do not make the entire feeler continuously luminous. The dark gaps between glowing bands are part of the pattern.
- Render the glow mask as emissive / full-bright so the marked pixels remain visible in deep darkness.
- Bloom or a small halo effect may be added as an optional post-processing enhancement, isolated to the glow mask. It must not require the entire biome or the whole creature to bloom.
- Do not make the effect dependent on a specific third-party shader pack. The emissive texture must remain readable without Bloom.
- Actual light emission onto nearby blocks is not required.

The feeler glow is primarily a visual lure / identifying feature. It is not currently specified to pulse as an AI-state indicator.

## 17. Open Implementation Decisions

These are genuine unresolved implementation details. They should remain open until a decision is made or a test establishes the right behavior:

1. Final in-game scale of the current five-segment model.
2. Whether ordinary Dirt is included in the approved burrow materials.
3. The final burrow cross-section: 2×2 or 2×3.
4. The exact handling of Suspicious Sand and Suspicious Gravel while preserving their data.
5. Whether removed terrain is dropped, discarded or restored later.
6. Whether and how an abandoned burrow is closed to avoid permanently perforating the seabed.
7. The exact materials and geometry supported for wall burrows.
8. The final dimensions and implementation of the approximate 9×9 detection area.
9. The duration and reset behavior for the long-presence detection trigger.
10. The exact selection and navigation method used while searching for a valid burrow.
11. Multiplayer validation of the current SynchedEntityData node synchronization, OBB interpolation and collision consistency across chunk unload / reload.
12. Persistence and cleanup behavior when a chunk unloads while the creature is buried or relocating.
13. Final biome name, vertical range and controlled Voronoi region-generation parameters.
14. Final identities, textures and roles of the two custom deep-ocean terrain blocks.
15. Marine-snow particle appearance, spawn density and movement tuning.
16. Whether a dedicated Bloom pass is feasible and worth maintaining for the feelers; emissive-only rendering remains the baseline.
17. Final confirmation of the damage-zone mapping, especially which front shell hitboxes are vulnerable versus protected.
18. Final tuning of health, feeler/detail damage, shell damage, bite damage and post-capture damage after live combat tests.
19. Exact vanilla impact sound for jaw hits.
20. Final stun accumulation / duration values, safe passenger release placement and whether a captive can reliably attack the worm from the held position.
21. Final profiling results and performance budget for multiple simultaneously active worms.

## 18. Project Principles

- Target Minecraft 1.20.1 Forge.
- The creature should behave like an animal, not a mechanical boss.
- Keep the AI relatively simple; invest in high-quality body motion.
- All motion and poses must be procedural. No pre-authored animation clips.
- Fully procedural means runtime-computed motion only: no authored clips, keyframes, timelines, canned poses or fixed-loop substitutes.
- The final creature requires precise per-part interaction hitboxes and separate physical collision volumes that follow the procedural body.
- The Blockbench model loader, renderer, procedural transform system and hitbox rig are project-owned. Do not add GeckoLib or another external animation framework.

- Five large segments are the current model foundation.
- Do not replace the segment system with one huge AABB.
- Do not use permanent unrestricted noclip.
- Do not destroy arbitrary world blocks.
- Validate a burrow's depth, material and free volume before committing to it.
- If a site is unsuitable, keep searching rather than repeatedly choosing nearby invalid spots.
- Keep swimming relatively uncommon outside of burrow searching and relocation.
- Keep the creature distinct from Create: Kraken.
- Do not turn open questions into assumed features.
- Keep project documentation in English so future development sessions can use it consistently.

---

**Current implementation status (0.3.14 native procedural prototype):** GeckoLib has been removed from the build, runtime metadata and source tree. The creature is rendered directly from the packaged Blockbench source by a project-owned renderer, including a selective full-bright emissive pass that does not write to the depth buffer and draws only the camera-facing side of the six intended feeler-tip faces, with matching back-side suppression in the base pass. Flat Blockbench planes are rendered as separated two-sided surfaces, and zero-area faces are skipped. The root Entity remains a 0.01×0.01, no-physics tracking anchor. The previous 45 child PartEntity approach has been removed. A server-safe, model-derived collision rig now groups the 45 Blockbench cubes into seven articulated section groups. Each group obtains one shared SegmentPose (start, end and rotation) from the procedural node simulation. The renderer, hitbox transform and client debug overlay all consume that same pose. The rig computes world-space OBBs per model cube, uses their enclosing AABBs only for broad-phase candidate search, and uses OBB-vs-AABB SAT for narrow-phase contact. The server produces one immutable collision snapshot after each simulation tick; entity collision queries reuse that snapshot rather than recomputing hitbox positions during each correction pass. F3+B displays the custom OBBs in green for body pieces and amber for detail pieces. The head turns toward its navigation target before forward translation, so the head leads movement and the body trails through its existing inertial pose simulation. The 0.3.12 search controller uses chunk coordinates as geometric world-space information, including at negative coordinates, but does not constrain the head to a single chunk. Long cubic courses can cross multiple chunk borders, and the local A* fallback searches a bounded movement window that is independent of chunk boundaries. When the seafloor comes within reach, a dedicated terrain planner samples block collision-shape surfaces, rejects routes without water and body clearance, and follows floor contours with slope-aware A* fallback. Crawl speed is reduced, the head tracks the local floor height, and each articulated shell node receives a gradual support correction toward its sampled floor anchor. A synchronized crawl blend progressively rotates the dorsal side toward world-up so the three feeler groups face the water surface; the shell wave and feeler spring targets use a distinct procedural crawl gait. The crawl mode returns to swimming after losing the floor instead of remaining in a stale grounded state. Ordinary open-water courses now turn roughly 36–52 degrees along 18–26 block-radius arcs. This makes turns more decisive while keeping the course continuous across chunk borders. Chunk position contributes to deterministic route variation, while water and head-clearance checks remain the actual movement constraints. Course direction and route sequence are saved in NBT, with compatibility for older patrol-direction data. The separate 95-degree physical anti-fold guard remains independent of navigation. The first head-shell link retains a separate 95-degree physical anti-fold safety limit rather than using it to choose the navigation direction. The 0.3.4 shell motion is handled by a dedicated position-based solver. It integrates node inertia and a progressive swimming wave, then iteratively projects link lengths and a soft anti-fold bend constraint. It has no global heading-aligned force that pulls the shell into a straight line. This solver is limited to the six shell nodes; the independent feeler and tail spring joints remain separate and unchanged. Node state is synchronized every tick. Living-entity collision treats each `shell` OBB as a block-like rigid surface: the target receives the full separation correction and the worm does not receive the previous counter-displacement from that shell contact. Feelers are no longer exempt from contact against the shell on their owning section. The feeler spring constants and impulse transfer were softened so mid and tip joints yield more readily and propagate deflection down the appendage. Swimming plans local 3D A* routes through water cells with head-volume clearance checks and smoothed waypoints; the bounded horizontal search window crosses chunk borders instead of being tied to the head's current chunk. The parent entity remains outside vanilla crosshair selection. A client input handler checks attack rays against the individual model OBBs and sends a request only after an exact part intersection; the server repeats the OBB ray test, block-occlusion and reach checks before applying the selected part's damage class. Burrowing, wall attachment, attacks, grabbing, passenger capture, multiplayer stability and visual correctness in a live client remain unverified or not yet implemented. CI success and in-game testing must be recorded separately.



### 0.3.1 rigid shell, smooth steering and point-driven springs

The 0.3.0 physical foundation receives a focused stability and material pass:

- Every ordinary `shell` cube is now a rigid physical surface with zero local compliance. When a shell hits a block or another shell, the connected body section is translated by the contact solver; the shell volume itself does not compress. Soft links and non-shell structural pieces keep their separate response profiles.
- Self-contact correction treats rigid shells as immobile relative to more compliant structural pieces. When two rigid shells overlap, correction is shared between their connected body sections rather than silently skipping the contact.
- Feeler and tail-tip contacts now use their OBB support point, attachment pivot and attachment orientation. The resulting local force and lever arm create a spring torque instead of a direction-only impulse.
- Spring links use three substeps per tick, spring-damper integration, bounded angular speed and limit-aware velocity stopping. The tip joint follows the middle link with a stronger coupling while preserving an independent response.
- Heading changes use acceleration-limited yaw and pitch velocities. Swimming speed changes through bounded acceleration rather than a direct velocity blend.
- Head orientation is included in the synchronized motion snapshot and interpolated on clients. This prevents the renderer from snapping the entire articulated creature to each new head rotation.
- The body links have a maximum per-link bend angle. A look-ahead self-avoidance vector also deflects steering when the requested course points toward the worm's own trailing sections.
- The existing glow-mask texture is unchanged. The renderer now uses additive full-bright `eyes` passes twice to increase the intensity of the existing luminous markings without painting new markings into the UV mask.

Automated validation covers rigid shell material properties, spring return and angle limits, turn acceleration, bounded swim acceleration, self-avoidance and curvature limiting. These checks verify the procedural math and compilation; in-game feel, client interpolation under latency, and collisions against complex block shapes still require gameplay testing.
### 0.3.0 self-collision and elastic appendages

The 0.2.5 model-derived OBB foundation is extended with local physical response:

- Non-adjacent articulated body sections are tested with OBB-vs-OBB SAT. Neighboring sections are excluded from self-separation so their intended joints can bend without being forced apart.
- Self-overlap correction is distributed across the two involved body nodes using each volume's directional compliance profile.
- Main body sections have separate X/Y/Z compliance values. The head remains the stiffest region, with compliance increasing toward the rear.
- Block and living-entity contact uses the same model-derived world OBBs. Living-entity contact pushes the target away from the local body section and transfers a smaller counter-correction into the worm's corresponding body node.
- The tail's final orange tip cube is now an independent `tail_tip` bone with its own soft spring state. Its collisions are handled as flexible contacts rather than rigid body separation.
- Each of the three feelers now has a fixed base, a simulated `mid` link and a simulated `tip` link. Each simulated link has its own damped spring joint. The distal link follows a fraction of the proximal link's displacement, allowing contact motion to propagate down the feeler.
- Blocks, players and living entities can deflect feeler links. Once contact forces stop, the spring joints return toward their neutral, slightly tensioned standing pose.
- A recent-feeler-contact tick is exposed server-side for future AI detection. No aggression, emergence or attack action is triggered by this sensor yet.
- F3+B shows flexible tail and feeler OBBs in orange; BODY remains green and DETAIL remains amber.

Automated validation checks the 23-bone / 45-cube rig, flexible joint count, directional compliance, OBB-vs-OBB overlap math, contact response and immutable collision snapshots. The CI build validates compilation and model structure, but the actual visual feel, contact tuning, multiplayer sync and behavior in a live Minecraft client remain to be tested.
### 0.2.5 shared segment collision rig

The collision architecture follows the model-derived OBB approach used by Create: Kraken. It does not create child Entity or PartEntity instances. The packaged Blockbench hierarchy is grouped into seven articulated sections: head, seg_02, seg_03, seg_4, seg_05, seg_06 and tail. All 45 cubes, including nested jaws, maxillae and sensory feelers, retain individual oriented hitboxes associated with their owning section.

Each articulated section is represented by one interpolated SegmentPose containing its start, end and rotation. The renderer and collision rig consume the same SegmentPose. The OBB center and axes are transformed from the Blockbench cube bounds relative to the section pivot. Their world AABBs are used only for broad-phase candidate selection; SAT remains the narrow-phase overlap test. Block and living-entity queries use the exact OBBs.

The logical server captures one immutable collision snapshot after the body simulation and block-contact pass. All entity collision passes for that tick reuse this same snapshot. Block contacts use the same model-derived OBB transform and SAT implementation before the snapshot is refreshed. Contact correction damps tangential node velocity and removes velocity directed into the surface with low restitution. Client F3+B debug outlines are produced from the same interpolated OBB transform and are not independent proxy entities. BODY parts are green and DETAIL parts are amber.

Swimming uses head-led steering: the head rotates toward its current navigation target, and translation follows the head's look direction with velocity damping. The existing inertial body follow and non-straight idle poses remain intact. No global straightening force or new bend constraint was added.

The rig exposes separate OBB intersection and ray-segment queries for every model cube. Player attack input uses those ray queries directly, while the 0.01×0.01 parent AABB remains only a tracking anchor and is never enlarged to the model bounds.

### 0.3.2: compliant feelers, straightened body follow and water navigation

- The three feelers retain their fixed bases and six independent spring joints. Mid and tip springs now have lower stiffness and damping, increased angular limits, higher contact impulse transfer and stronger coupling from the mid link to the tip. This is intended to make the appendages visibly give way to contact, rather than holding a stiff rod-like pose.
- Every model cube named `shell` remains a zero-compliance OBB. Against living entities, shell contact now behaves like a block: the external entity is separated from the shell, and that shell contact does not push the worm's body node away. Adjacent body sections remain jointed; shell contact is enforced against nearby flexible appendage hitboxes as well.
- Each body node receives a global heading-aligned straightening force in addition to its local segment-follow constraint. Inertial carry and noise-driven lateral movement are reduced, and the maximum angle between adjacent links is lowered to 34 degrees. This reduces accumulated curvature while preserving gradual body lag on turns.
- Water movement now uses bounded 3D A* through water-only cells. Neighbors are checked against a clearance volume sized for the head shell, diagonal steps are checked between cells to prevent corner cutting, and the resulting route is smoothed only where a fully clear water corridor exists. A blocked or invalid next step triggers a new route search.
- Automated model validation now checks the more compliant spring response, straightening behavior, tighter curvature limit and shell-to-feeler collision rule. These are code and math validations; live-client movement and collision tuning are still required.


### 0.3.3: natural body motion and visible feeler glow

- Removed the global force that pulled every body node toward the head's trailing axis.
- Restored the prior inertial carry and lateral / vertical secondary-motion amplitudes, together with the 72-degree per-link bend limit. This intentionally returns to natural articulated following rather than attempting another anti-curl straightening system.
- Replaced the sparse glow mask with the supplied 512x512 mask containing the feeler bands and luminous tips.
- The renderer now draws one additive full-bright `eyes` pass. Glow faces receive a small outward surface offset so the emissive pixels sit visibly over the base texture rather than competing at identical depth.
- Model validation checks that the glow mask has a meaningful number of non-transparent pixels, so an accidentally sparse or blank mask is caught during the build.


### 0.3.4: independent shell physics and aligned emissive rendering

- Moved shell-node integration into a dedicated solver, separate from feeler and tail spring joints.
- Integrate damped node inertia and a progressive lateral swimming wave, then iteratively solve six-node link lengths and a soft anti-fold bend constraint.
- Keep the existing custom swim routing, segment OBB rig, self-contact and block-contact passes connected to the same shell nodes.
- Flush the base-texture batch before drawing the full-bright emissive mask. Both passes now use identical vertices and UVs; the glow geometry is no longer independently offset from the shell surface.
- Add deterministic validation for finite node positions, stable link lengths and non-zero secondary body movement.


### 0.3.5: exact feeler-tip glow and safe propulsion alignment

- Preserve the supplied 512x512 glow-mask image's visible pixels as a 24-row source map in `src/main/glow/bobbit_worm_glowmask.pixels`; Gradle generates the PNG from those exact coordinates and colors. No UV scaling or shifting is applied. Each of the six rendered tip faces contains exactly four luminous pixels, for 24 non-transparent pixels total.
- Model validation checks the exact alpha-pixel count inside the north/south UV rectangles of all three feeler-tip cubes and rejects additional glow pixels elsewhere.
- Swimming propulsion is inhibited while the head is more than 35 degrees away from the selected route heading. During that interval the entity turns in place with zero translation; propulsion resumes only after alignment. The remaining velocity is projected onto the positive head-forward axis, removing lateral and reverse drift.
- The swim velocity is constrained to the positive forward component of the head direction, discarding lateral and reverse drift before moving the entity.
- Automated validation covers side-facing and backward-facing head alignment as well as forward-only velocity projection.


### 0.3.14: decisive swimming, seafloor crawling and exterior feeler glow

- Increase ordinary open-water course changes to 36–52 degrees over 18–26 block radii, raise yaw response and shorten the swim look-ahead to 2.9 blocks. Keep the curve follower, cross-chunk planning and obstacle-clearance checks; make the course changes more decisive.
- Add a dedicated seafloor route planner that samples actual block collision-shape top surfaces, requires water and body clearance above the floor, and uses slope-aware eight-direction A* when a natural floor-following curve cannot be used.
- Introduce a separate low-speed crawling state. It steers horizontally along the floor route while adjusting vertical position toward the sampled floor anchor, and returns to swimming when the seafloor is lost.
- Extend the articulated shell solver with a separate traveling crawl wave and gradual per-node seafloor support correction. Terrain is sampled once per body node per tick, outside the shell's iterative constraint loop; link lengths and bend limits are re-applied after terrain support so the collision rig does not stretch across uneven ground.
- Synchronize a crawl blend between server and client. The head, each shell segment and their shared hitbox poses progressively roll the dorsal side toward world-up over about 20 ticks. The three sensory feelers therefore face upward in the finished belly-up crawl posture. Shell-wave and six feeler-joint gait amplitude, frequency and damping are blended continuously with the same factor, including when leaving the seabed. First client sync initializes interpolation from the authoritative pose to avoid a false upright-to-belly-up snap. The crawling state and blend survive world saves.
- Fix the feeler-tip texture sandwich at its source: the renderer selects the camera-facing side of each thin tip plane in both the base and emissive passes. The far-side base surface and far-side glow are not drawn through the near-side surface. Keep the glow-mask pixels unchanged and place emission outside the selected base face.
- Add deterministic checks for decisive courses, gradual dorsal roll, crawling shell dynamics, floor-support smoothing, camera-side selection and unchanged glow-mask pixels.

Automated validation covers geometry selection, turn math, orientation math, shell gait stability, floor-support blending, first-sync-safe pose interpolation and byte-for-byte agreement between the runtime base PNG and the embedded Blockbench texture. Ground navigation and visual rendering still require a live Minecraft client for final confirmation.

### 0.3.13: exterior feeler glow and slightly longer courses

- Keep the 18–25-degree gradual turn range and increase course radii from 40–48 to 44–52 blocks, making ordinary direction changes modestly less frequent without changing the broad looping movement style.
- Keep the maximum horizontal search range compatible with the longer arc endpoints; the natural curves remain free to cross chunk boundaries.
- Restrict the full-bright glow pass to the six marked north/south faces on the three feeler-tip bones. The renderer no longer submits the complete 45-cube model a second time for the glow texture.
- Preserve the separated two-sided base surfaces needed by the paper-thin Blockbench feeler planes, but offset each emissive face farther outward than its corresponding base face. The glow is therefore composited on the exterior side instead of between the base surfaces.
- Validate the exact glow-face selection, exterior offset ordering, unchanged 24-pixel mask, and slightly longer deterministic swimming courses.

The automated checks validate source geometry, mask coordinates, face selection, and build output. The final visual result still needs confirmation in a live Minecraft client.

### 0.3.12: chunk-aware open-water roaming

- Remove the fixed 16×16 patrol boundary. The head is free to swim across chunk borders; chunk coordinates are used as world-space information and deterministic route context, not as walls.
- Replace 4.8–5.15-block-radius, 48–72-degree short arcs with 44–52-block-radius curves that turn approximately 18–25 degrees over slightly longer paths.
- Let natural curves, clearance corridors and direction-aware A* fallback cross chunk boundaries while retaining water and head-volume clearance checks.
- Increase route look-ahead to 3.8 blocks for the longer curves. Preserve continuous head-led propulsion and the articulated body-follow solver.
- Persist course direction and route sequence, while reading the previous patrol-direction NBT field for existing saves.
- Validate negative chunk-coordinate math, actual boundary crossing, longer curve lengths, lower turn angles, curve tangents, reversible course direction and deterministic plan generation.

The planner no longer confines the head to one chunk. Automated validation covers the route geometry and compilation; in-game movement across loaded terrain and behavior near unloaded chunks still require gameplay testing.

### 0.3.11: chunk-local circular patrol

- Replace destination-heading wander with a persistent local patrol region derived from the head's current chunk coordinates, using floor-based coordinate conversion that also handles negative world positions.
- Construct a loop around the 16×16 chunk center using a 4.8–5.15 block orbit radius and short cubic arcs.
- Make frequent 48–72 degree course changes normal. Do not gate decisive turns behind a rarity timer; use sharper alternative arcs and orbit reversal when obstacles require adaptation.
- Validate every curve against chunk bounds, water and the head's movement-clearance volume. Constrain A* fallback cells and smoothed corridors to the same chunk.
- Use a 2.2-block look-ahead for the short patrol arcs. Preserve head-led steering, continuous thrust and inertial body follow.
- Persist patrol chunk coordinates, orbit direction and route sequence. Keep the long articulated body intact even though its tail can extend into adjacent chunks.
- Add deterministic checks for negative-coordinate chunk math, orbit radius, repeated turning, curve tangents, chunk containment and reverse-orbit behavior.

The validation covers the patrol geometry and deterministic route planning. Live-client behavior around real underwater terrain still requires gameplay testing.


### 0.3.10: balanced exploratory course changes

- Replace the continuous target-heading pull with discrete course decisions relative to the previous route's final tangent.
- Make small course corrections the default and retain ordinary turns as a separate, less frequent behavior.
- Keep sharper 24–42 degree turns as rare events with a minimum 700-tick cooldown, allowing decisive turns without repeated zigzags or forced angle chasing.
- Retain cubic Bézier route construction, five-segment water and body-clearance validation, direction-aware A* fallback, constant-height ordinary routes and the existing look-ahead follower.
- Persist the route sequence and remaining sharp-turn cooldown so save/reload does not reset the frequency control.
- Validate the distribution of gentle, ordinary and sharp turns, both turn directions, the cooldown and curve tangency.

These checks validate deterministic course selection and curve mathematics. Live-client behavior still requires testing across open water and obstructed terrain.


### 0.3.8: intent-driven water navigation

- Preserve the previous route's final horizontal tangent and prefer a forward goal. Candidate route offsets are limited to 9, 18 and 27 degrees, and are tried only when a straighter route cannot be found.
- Replace position-only A* states with position plus incoming direction, allowing the planner to price turns instead of choosing a route solely by distance.
- Replace the 26-direction neighborhood with eight horizontal and two pure vertical transitions. Vertical movement adds a strong cost and is bounded to four blocks; normal destination goals remain at the current Y level.
- Add a look-ahead route follower that projects progress monotonically along the smoothed path and targets a point five blocks ahead, transitioning smoothly through corners instead of switching waypoint targets at the last moment.
- Scale forward thrust continuously by squared positive head-to-course alignment. Remove the 35-degree on/off thrust threshold and the 60-degree steering-target clamp. Retain a separate 95-degree physical anti-fold safety limit at the first head-shell link.
- Remove the arbitrary route-duration timeout. Replan after the path is complete or repeatedly blocked, while preserving the course tangent across successful route handoffs.
- Add deterministic checks for turn and vertical path costs, continuous thrust response, look-ahead corner tracking, monotonic route progress, shell-link spacing and anti-fold stability.

CI validates deterministic movement mathematics and compilation. The actual route quality in varied underwater terrain and the resulting in-game motion still require live-client verification.


### 0.3.7: constrained head articulation and continuous steering

- Add a hard 60-degree cone between the head heading and the first shell link, enforced both while steering and during the position-based shell solve.
- Preserve Verlet velocity when projecting the first shell node back into its allowed cone, avoiding a correction that injects artificial motion.
- Disable forward propulsion outside the existing 35-degree course-alignment threshold, with bounded deceleration and acceleration.
- Bias ordinary water-route destinations toward the current forward hemisphere and reduce random vertical slope.
- Continue to a new bounded route when the current route is exhausted instead of inserting a routine idle gap.
- Deterministic validation exercises the head-shell cone, propulsion threshold and first-link displacement during a gradual turn.

These checks validate the movement math and compile-time behavior; in-game steering quality, collision response during turns and multiplayer interpolation still require live-client testing.


### 0.3.6: active swimming and complete per-part collision

- Increase active swimming speed and acceleration, shorten idle intervals, and allow routes to continue longer. During turns, forward thrust scales with head-to-route alignment rather than freezing translation until a hard angle threshold is crossed.
- Use the same authoritative head direction for steering and the synchronized model pose so the worm does not visually face into its own body while translating.
- Add independent low-amplitude procedural movement to the six feeler joints and the tail-tip spring target. Contact-driven spring deflection remains layered on top of the active movement.
- Include every one of the 45 model-derived OBBs in block-contact and living-entity collision passes. Living entities are moved away from the creature's surfaces without moving the creature away from them; upward-facing contacts establish grounded state and reset fall distance to support standing on the model.
- Keep all structural body volumes rigid against external contact. Adjacent structural shell sections are allowed a separate low-strength self-separation correction so neighboring sections do not collapse into one another while remaining articulated.
- Render the supplied base texture and a separately named bobbit_worm_glow.png overlay. The emissive pass uses the model UVs, full-bright light and a small outward face offset; it is drawn after the base-texture batch.

CI validates compilation, the Blockbench rig and deterministic math checks. Live-client behavior, standing stability on moving surfaces, turn feel, feeler motion and multiplayer contact synchronization still require in-game testing.


## 0.3.15: floor anchoring and individual locomotion

The crawl controller no longer steers the entity root toward the Y coordinate of a future route sample. It reads the current collision-shape floor anchor beneath the head and independently computes horizontal travel and bounded vertical correction. The vertical dead zone is narrow enough to keep the head settled at the floor anchor. The floor-loss grace period allows recovery from brief sampling gaps without turning a momentary miss into a switch back to swimming.

Each worm has a UUID-derived, repeatable movement profile. It varies swim and crawl speed, turning response and acceleration, look-ahead distance, course curvature/radius, shell-wave frequency/amplitude, feeler phase and initial start delay. These values persist implicitly through the entity UUID, so reloading a world does not reroll an individual's movement style.


## 0.3.16 terrain-following collision update

During crawling, upward block-separation impulses are ignored only for rigid body segments behind the head. The head still collides with blocks, and segment side-wall and ceiling contacts remain active. This removes repeated vertical jolts from the seabed without disabling general block collision.

The shell solver replaces soft centre-point floor attraction with a one-sided terrain constraint. It projects nodes upward when they would pass below the support surface and damps downward settling when the ground falls away. Each node samples several points under its footprint, including lateral edges and the front/rear portions of the segment. These samples allow a segment to climb onto an uneven floor without treating every ground contact as a hard obstacle impulse.

Terrain support is iterated together with articulated link distances and bend limits. Regression checks cover floor-vs-wall-vs-ceiling contact routing, non-penetration along a stepped height profile, and preservation of body link lengths over a gradual ramp.


## 0.3.17: crawl-only block collision bypass

The manual block-contact resolver is skipped completely while the entity is in the crawling state. This applies to the body and flexible appendages, preventing repeated block-separation impulses from kicking the articulated shell away from the seafloor. The resolver remains enabled in swimming state.

To keep the creature from descending through the floor while block contacts are bypassed, root vertical crawl velocity is clamped to zero or positive values only. It can rise toward a higher traversable floor sample but cannot swim downward while crawling. The head samples terrain at multiple points ahead along its current heading and starts rising toward an upcoming higher surface before entering that column. Each shell node uses one-sided support projection: it can be pushed upward when below terrain, but cannot be pulled downward toward a lower floor.

Regression validation asserts that block contacts are fully bypassed only while crawling, that the root never receives negative vertical crawl velocity, and that shell support never pulls a node downward.


## 0.3.18: terrain-aware route selection and obstacle recovery

The crawler follows floor anchors in both directions. The root rises toward higher support and settles downward more slowly toward a lower support sample. If support is unavailable, the vertical controller does not invent a downward target. Head pitch is derived from the route's local surface slope, limited to 26 degrees, and height anticipation is constrained by the distance to the upcoming surface. This avoids snapping the root to the highest nearby column and reduces unnatural head articulation at one-block steps.

The seafloor planner tries each candidate course with its direction-aware A* fallback rather than giving up after a single obstructed destination. The existing 1.05-block surface transition limit remains: a two-block ledge is not considered climbable and should be bypassed. When no surface route is available, a dedicated water escape search tries collision-clear positions above and ahead of the worm. Its first upward step uses a smaller clearance volume to let the floor-supported head lift clear of the seabed.

The final fallback is a deliberate three-impact head strike. The creature pulls back, lunges forward, and repeats. Eligible natural terrain in the head's forward strike volume receives two progressive block-crack stages, then is destroyed on the third impact. The action respects the mobGriefing gamerule, excludes block entities and unbreakable blocks, and is only entered after both floor navigation and upward water escape fail. If there is no eligible obstacle, the worm remains still rather than pushing indefinitely.

Automated validation covers symmetric root floor-following, slower downward settling, bounded terrain pitch and anticipation, bilateral segment support, rejection of two-block crawl steps, and the staged impact sequence. Natural route selection, actual obstacle traversal, the visual strike motion, and multiplayer block-break feedback still require live Minecraft testing.


## 0.4.8: long-range crawl obstacle recognition and smooth detours

Seafloor crawling uses a dedicated route family rather than reusing the sharper open-water roaming arcs. Six deterministic alternatives explore gradual bends in both directions. Their turn range is 18–30 degrees, radii are 46–56 blocks, and planned endpoints are never closer than 15 blocks to the current position. Curves preserve incoming and outgoing tangents to avoid sharp steering transitions.

The active route corridor is checked up to 15 blocks ahead every eight server ticks. The scan samples actual collision-shape support, allowed surface transitions and the full crawl clearance envelope along the path. If a block or terrain change makes the planned corridor invalid, the creature selects a new route using its current heading before reaching the obstruction. The route follower uses a longer per-individual preview distance of 5.0–6.8 blocks, with lower crawl yaw and pitch response to produce gradual head turns and let the articulated body follow the detour.

The seafloor A* search window is expanded for the longer endpoints and its turn cost is increased to prefer fewer direction changes. Automated checks validate plan lengths and radii, the 15-block look-ahead contract, curve tangent continuity and individualized follower preview distance. The scan's performance with multiple live entities, obstacle avoidance on irregular terrain, and actual in-game turn quality still require client testing.


## 0.4.9 and 0.4.10 historical notes

The 0.4.9 experiment introduced a persistent crawl-start surface baseline and changed how terrain height changes were evaluated. It also changed rigid block contacts during crawling. The 0.4.10 follow-up added a post-contact upward recovery pass. These crawl-specific changes were superseded and removed in 0.5.1 because they changed the established 0.4.8 seafloor movement behavior.

The 80 HP maximum-health change from 0.4.9 is retained.

## 0.5.1 implementation record: restore established crawling

The crawl movement, seafloor route checks, and crawl-time block-contact policy are restored from the 0.4.8 source. No new crawl movement controller or post-contact correction layer is introduced. The existing pathfinder continues to allow individual one-block surface changes and reject direct two-block ledges.


## 0.5.2 implementation record: simulation safety and collision broadphase

The custom server tick now stops after vanilla death handling marks the entity as no longer alive. Failed open-water route searches advance the saved route sequence and reverse the preferred course direction, ensuring that subsequent attempts use a different deterministic candidate set.

Living-entity collision processing rejects worm snapshots whose union bounds do not intersect the target before iterating individual model hitboxes. The detailed per-OBB SAT tests and correction behavior are unchanged. The seafloor movement, floor-support solver, and crawl-time block-contact policy remain the 0.4.8 implementation restored in 0.5.1.


## 0.5.3 implementation record: terrain, banking, external repulsion and part damage

The crawl planner now tests a straight 28-block horizontal course first and only considers turning alternatives when the direct floor path is obstructed. The crawl path smoother samples support floors across the same 2.5-block search range used by the route planner and validates adjacent surfaces with the shared 1.05-block transition threshold. This closes the previous mismatch where A* and natural-route checks allowed a one-block rise but the final corridor simplifier rejected changes above 0.85 blocks. Two-block ledges remain non-traversable and therefore use an alternate route.

The crawl pitch limit is raised to 45 degrees. Head and body segment rotations are computed from the articulated path, and each local turn contributes a bounded banking angle of up to 42 degrees. The dorsal frame is checked on horizontal and 45-degree sloped headings so the three feelers stay oriented toward the upper side while the belly faces the ground.

External living-entity collision aggregates per-cube OBB-versus-entity-hitbox SAT contacts into a weighted outward vector. The union model bounds are used only to skip distant pairs. Each response has a bounded position correction checked against world collision and a single bounded outward velocity impulse per target tick.

The 80 HP entity retains explicit per-cube damage classifications: 3.0 for non-tail shell cubes, 1.0 for vulnerable details/appendages/tail, and immunity for jaw/maxilla groups. The model validation pass visits all cubes and fails if a damage class is missing. These classifications remain separate from the entity's compact tracking bounds.

CI validates one-block acceptance and two-block rejection, the 45-degree pitch cap, belly-down alignment on slopes, bounded turn banking, exact OBB repulsion math and complete damage classification. This does not replace live Minecraft checks for climbing real block shapes, player crosshair selection, multiplayer combat or the feel of body banking.


## 0.5.3 rendering and swimming pose refactor

Open-water and idle movement now use a horizontal heading at the motion-controller boundary. The shell solver projects current and previous node positions onto the head's Y plane before velocity integration and applies no vertical swimming wave. Seafloor crawling keeps the three-dimensional path direction and floor-support solver, so slope pitch remains a crawling-only behavior. This is part of the integration path, not a post-solver body-straightening pass.

The renderer no longer applies a root head quaternion and then compensates every segment with its inverse. Each body section is placed from its world-space segment pose directly; the hitbox rig consumes the same segment poses. The base-texture render pass passes Minecraft's living-entity hurt overlay to every model face, restoring the normal red hurt flash. The separate emissive feeler pass intentionally remains full-bright and un-tinted.


## 0.5.3 render and dorsal-axis correction

The Blockbench model's three feeler roots are mounted on its local +X side. That is the model's dorsal side; the orientation frame must align local +X with the projected world-up direction, rather than using a diagonal +X/+Z approximation. The opposite side of the shell is the belly. Validation checks this dorsal vector on horizontal and sloped headings.

Restore the shared head-root render frame for Blockbench pivots. Each articulated segment is still positioned from the synchronized SegmentPose, but its transform is converted into the root-local frame before drawing. The base pass retains the standard living-entity hurt overlay. The separate bobbit_worm_glow.png pass uses the original six UV faces at full lightmap brightness, with the 24 marked pixels set to saturated opaque cyan.


## 0.5.4 implementation record: exact model-part interaction

The client attack path was connected to the 45 individual model-derived interaction OBBs. The client selects the nearest intersected part, while the server independently repeats the ray test, validates block occlusion and reach, and applies only that part's damage class. The parent entity remains a compact tracking anchor rather than a model-sized target.

## 0.5.5 implementation record: preserve separate interaction and physical geometry

The temporary player combat hook was removed so exact part selection would not be coupled to a global living-entity damage hook. The per-part interaction model, physical collision volumes and compact parent tracking bounds remain separate systems.

## 0.5.6 implementation record: level swimming and articulated hitboxes

Open-water movement uses a horizontal heading and keeps the root plus current and previous shell-node positions on the same Y plane during integration. The seafloor controller retains its full three-dimensional direction and terrain-support behavior. Precise part volumes remain model-derived and independent from the entity's parent AABB.

## 0.5.7 implementation record: OBB targeting and terrain audit

The model's physical and interaction OBBs remain per-cube volumes rather than a single merged entity box. Terrain pitch remains bounded, turn banking is constrained, and validation covers the 45 model-derived parts. The client and server use ray tests against individual OBBs rather than selecting an oversized combined target.

## 0.5.8 implementation record: server-authoritative part targeting

The client sends the selected model part through the registered interaction channel. The server validates the exact ray intersection, reach and block occlusion against its own current geometry before applying damage. Client selection alone cannot produce a hit. The crawl planner also prefers a straight 28-block floor route and considers detours only after the direct route is obstructed.

## 0.5.9 implementation record: swimming pose and renderer refactor

The shell simulation and rendered pose were refactored around synchronized motion snapshots. An intermediate renderer experiment switched to direct world-space segment transforms and added a dynamic living-entity hurt overlay. That rendering path was superseded after it produced unstable visuals and unwanted flashing. Neither the direct transform path nor the dynamic overlay is part of the 0.6.0 renderer.

## 0.6.0 implementation record: stable render frame and visible emissive faces

The renderer keeps the shared head-root frame and converts each synchronized segment pose into that root-local frame before drawing, preserving the Blockbench pivot hierarchy. The base-texture pass always uses `OverlayTexture.NO_OVERLAY`; it does not apply a dynamic living-entity hurt overlay to the custom model faces.

The separate `bobbit_worm_glow.png` pass uses `RenderType.eyes`, `LightTexture.FULL_BRIGHT` and no overlay. Its opaque cyan mask fills the full UV area of all six north/south faces on the three feeler-tip cubes, for 292 luminous pixels instead of four tiny pixels per face. The generator and model validation enforce exact six-face coverage and reject lit pixels elsewhere.

The packaged JAR version is `0.6.0`. CI validates compilation, model geometry, the full-face glow mask and resource packaging. It does not replace final visual validation in a live Minecraft client.


## 0.6.1 implementation record: temporary invulnerability and shell collision

The Bobbit Worm rejects damage from every source. Both the entity-level damage gate and the per-part damage handler are disabled, so the retained OBB ray selection cannot reduce its health or play per-part damage responses. The 80 HP attribute remains for compatibility but does not currently represent a vulnerable health pool.

The six model cubes named `shell` (head and five articulated body sections) are explicit rigid collision surfaces. External living-entity collision first evaluates these six shell OBBs as a dedicated surface and uses them to displace overlapping targets. Existing non-shell and flexible collision remains available as a fallback.

The self-contact solver treats each named shell OBB as a one-sided solid against hitboxes belonging to other articulated sections. The attached non-flexible hitboxes on the same segment are excluded because they share the segment transform and cannot be separated independently. Flexible appendages continue to deflect through their spring joints when touching the shell.

The feeler glow pass now uses `RenderType.entityCutoutNoCullZOffset`, with `LightTexture.FULL_BRIGHT` and no overlay. It uses the same entity cutout shader family as the visible base model, and submits both sides of each thin feeler-tip face instead of filtering one side using the camera direction. The texture remains limited to the six UV regions and retains all 292 opaque cyan pixels.

The packaged mod version is `0.6.1`. CI checks renderer compilation, two-sided emissive-face routing, all six shell colliders, shell-to-OBB collision selection, invulnerability code and model validation. A live-client visual check is still needed to confirm the glow is visible in-game and to tune contact strength.


## 0.6.2 implementation record: supplied glow overlay only

The supplied 512×512 transparent feeler overlay replaces the generated 292-pixel mask. Its exact 24 opaque cyan pixels remain inside the six existing feeler-tip UV faces. The overlay is packaged directly as a PNG, and model validation checks the six UV regions and exact 24-pixel count.

No movement, damage, hitbox, OBB contact, shell collision or spring physics changes are included in 0.6.2. Those systems are restored to the exact 0.6.1 source state. The only functional change from 0.6.1 is the supplied glow texture resource and the corresponding resource validation.


## 14. Burrow lifecycle and mouth articulation (0.6.3 implementation)

- The adult-only lifecycle remains swim -> seafloor crawl/search -> dig -> occupy burrow -> leave a damaged/unusable burrow -> swim and relocate.
- A burrow is a straight vertical 3x3 shaft. The first implementation supports 24 block layers and excavates one 3x3 layer every four ticks from the surface downward. As layers are removed, the articulated body progressively rotates toward vertical and backs tail-first into the opening; the head remains at the entrance until the shaft is complete.
- Excavation is restricted to sand, red sand, gravel, clay, mud, packed mud, dirt, coarse dirt, rooted dirt, sandstone variants and the natural overworld base-stone tag. It does not mine ores, bedrock or block types outside that whitelist. A player-placed block with the same whitelisted block state is indistinguishable from natural terrain and may also be excavated. The full column is checked before digging begins.
- Burrow validity checks that the 3x3 passage remains clear and that the four surrounding support walls remain present. Filling the passage or breaking enough wall support makes the burrow unusable and starts an exit transition.
- Each worm selects a persistent resting posture when it creates a burrow: either fully hidden below the entrance or with the head section held at the entrance. The posture is derived from its UUID and relocation sequence.
- Night extension is slow and only occurs if the full 3x3 water column can accommodate the chosen two- or three-section extension. The current clearance threshold is at least seven water blocks for two sections and ten for three; a three-section choice falls back to two when only two fit. Insufficient water clearance leaves the previous resting posture unchanged. The clearance scan includes the head and appendage envelope above the leading segment.
- Swimming and seafloor crawling use retracted jaw/maxilla poses. A hidden burrow posture also keeps them retracted, including during the first part of a night extension while the head is still below the surface. A visible head posture exposes them. The strike animation opens before snapping the jaws shut.
- Burrow posture uses the existing articulated segment chain through a dedicated vertical pose path instead of applying the seafloor support solver or self-contact solver while underground. Jaw/maxilla retraction directions are derived from their left/right model pivots.
- The burrow strike is the first connected attack behavior. General hunting/pursuit while swimming or crawling outside the burrow, full grabbing/passenger capture, and juvenile/reproduction systems remain out of scope. Actual in-game checks are still required for segment alignment, the 58/27/52-degree mandible poses and exact transition timing.


## 0.7.0: procedural burrow entry, segment collision and prey retrieval

- Excavation advances one block per server tick. Each 3x3 layer is opened from the center outward, and the body solver receives the currently excavated depth instead of waiting for the entire shaft to be removed.
- Burrow movement uses the same six-node articulated chain as swimming and crawling. Each node has Verlet-style inertia, a spring target on a curved path through the opening, and fixed link/bend constraints. The old per-tick straight-line reset is removed.
- The physical model OBBs continue resolving against actual block collision shapes while the worm is in its burrow. Block corrections are alternated with chain-length constraints so each segment is prevented from remaining inside solid terrain.
- The night posture is a small head emergence with low-amplitude, phase-offset segment sway. It no longer raises multiple entire body sections as one rigid movement. The head extension is gated by a clear 3x3 water envelope.
- Presence sensing uses a square 11x11 area centered on the entrance. A living target is detected when it moves over sand/red sand or remains inside the area for 40 ticks. The prey filter includes players and living mobs while excluding the Ender Dragon and Wither.
- A detected target triggers a procedural lunge with a four-link maximum root reach. The head turns toward the target, the chain bends through the entrance control point, and block contacts constrain every body section during the extension.
- On jaw contact, the worm applies one bite and enters a dedicated holding state. The target is pulled toward the live jaw position each tick, then follows the worm as the head returns down the shaft. The target is released only after the head has been drawn back into the entrance.
- The held target is excluded from the normal shell repulsion system while attached. Target identity is transient and an interrupted grab returns to resting posture after entity reload.
- Automated validation checks the 3x3 excavation cursor and compiles the full procedural solver. Real terrain contact, target attachment against moving players, and final visual tuning still require a live Minecraft client check.


## 0.7.1: braced burrow segment, sequential emergence and jaw-contact capture

- The segment chain is no longer relocated to its fully extended burrow pose on the first attack tick. The last bracing section starts from its actual resting nodes and travels toward the entrance over multiple ticks.
- The bracing section is held by two anchored nodes and retains a 45-degree local X rotation. Its link length remains constrained while the other articulated sections follow the moving anchor with inertia and curved spring targets.
- Anchor progress is collision-gated. Before advancing, the server previews the actual oriented physical hitboxes of the bracing segment against block collision shapes. It pauses instead of pushing the segment through a wall. The 3x3 tunnel is not enlarged.
- The main lunge uses a four-link reach limit. A successful jaw contact transitions into a single full-extension peak. The peak timer starts only after the anchor reaches its maximum extension and remains there for 30 ticks, then the head and anchor retract progressively back into the same shaft.
- Capture is checked against the two actual jaw OBBs intersecting the prey hitbox. The former estimated point in front of the head is removed from the capture decision. The bite is non-lethal so small mobs are not killed before they can be hauled.
- The prey remains attached to the live jaw center while the head returns and the bracing section travels back into the burrow. It is released only when the head and anchor reach their resting positions.
- Block contacts are resolved repeatedly while burrowed. The section just before the fixed brace is corrected through its free node; the bracing segment itself is only allowed to advance to positions with clear block collision volumes.
- Burrow exit now raises the head, checks nearby water corridors, and moves the full body out before switching back to swimming. The transition completes only after the tail node has actually cleared the entrance. A blocked route waits or selects another clear direction rather than widening the hole.
- Windows CI validates the anchor link geometry and jaw-OBB contact math. Real terrain fit, the 45-degree segment pose, multiplayer target tethering, and the full enter/exit cycle still require a live Minecraft client check.

## 0.7.2: burrow-only collision profile

- Physical hitboxes for each body section now use a dedicated compact collision proxy during every burrow phase. The local cross-section is scaled to 68% while the body-axis length remains unchanged.
- The profile contracts both the shell and its attached side rails around the segment pivot. It is used only for physical collision; rendered geometry and interaction hitboxes retain their original dimensions.
- Child attachments such as jaws, maxillae and feelers are not scaled with the segment shell, so jaw contact remains based on the real model geometry.
- The current 61-pixel outer rail span would exceed a 3-block shaft even at a 45-degree horizontal projection. The reduced profile brings the calculated projection below 3 blocks without changing shaft dimensions.
- Model validation checks the compact profile and confirms that it does not shorten the body axis. Actual in-game block contact and transitions still require a live client test.

## 0.7.3: tail-first staged burrow entry

- The burrow entrance is located beneath the tail-most body node rather than beneath the head/root entity.
- During excavation the worm remains in its original seafloor position and keeps its ordinary crawling body pose. Digging no longer moves the head to the mouth or bends the whole chain down before the tunnel is ready.
- Entry is a five-stage reverse manoeuvre. The final body link turns down into the opening first; each following stage advances the braced tail pair one segment deeper while the head/root backs toward the entrance by one rest length. The head tuck begins only after the body has completed the entry.
- The head-to-tail chain follows the existing curved six-node solver between the moving head and the staged tail anchors. Each stage uses eased motion instead of a straight vertical relocation.
- The 45-degree rigid brace pose remains exclusive to prey attacks; entry uses the live segment orientation from its articulated nodes.
- The shaft remains 3x3 and 24 blocks deep. Model validation checks the five successive link positions and available shaft depth. Actual movement, collision clearances and visual timing still require a live Minecraft test.


## 0.7.5 burrow lifecycle and prey capture pass

- The worm freezes its articulated body pose while excavating at the tail, rather than continuing to generate a crawl wave in place.
- Excavation clears one complete 3x3 layer per server tick, then begins the tail-first entry sequence immediately after the final layer.
- Entry uses quintic easing at each segment handoff and a dedicated tighter burrow bend constraint to prevent the middle links folding into sharp zigzags.
- Attack extension uses damped root acceleration and a progressively rotated 45-degree brace near the entrance. Collision preview checks both pinned rear body nodes against the shaft walls and may reduce its proposed advance step instead of aborting on one blocked full step.
- A captured living target is attached as the worm's passenger and positioned at the live jaw centre, so it remains held while the worm follows a curved return path into the shaft. A velocity tether remains as a fallback for entities that cannot board.
- Retraction first follows a smooth curved path back to the mouth, then lowers the head and held target deeper into the shaft before releasing them.
- Burrow exit blends vertical rise into horizontal movement, uses a slightly less restrictive clearance profile, retries alternate directions, and can continue rising through the cleared shaft when a horizontal probe is blocked.
- Added model checks for burrow bend limits and retained the five-stage tail-first span validation.
- Windows CI validates compilation and model mathematics only; live player passenger visuals, terrain contact, and multiplayer behaviour still require an in-game test.


## 0.7.6 Tremorsaurus-style prey hold and collision-safe burrow movement

- Replaced passenger mounting with the Alex's Caves Tremorsaurus held-entity pattern: a synchronised held-entity ID, velocity tether to the mouth, suppression of the normal target render, and a dedicated mouth render pass.
- The held target is drawn with its vertical origin offset by half its height, placing its model centre at the midpoint of the two mandibles.
- The captured target takes periodic Tremorsaurus-style bite damage. The hold lasts 100 ticks (5 seconds), then the target is released and ignored for 60 ticks (3 seconds).
- Retraction no longer steers the head toward the held target. The head and rear anchors return along one collision-checked curved path, removing the target-following feedback loop that caused rapid spinning.
- Tail-first entry and retraction preview collision penetration for every rigid body segment against actual world VoxelShapes before accepting a movement step. Steps that worsen terrain penetration are rejected and prolonged blockage falls back to the exit routine.
- Strike extension also checks full-body terrain penetration before committing a head step.
- Attack brace movement advances through the largest non-worsening collision-safe increment instead of rejecting the whole movement step.
- Burrow heading turns are limited to 15 degrees per server tick, including 180-degree reversals, with a model verification check.
- Windows CI verifies compilation and model checks; client-side player framing and real in-world collision behaviour still require a Minecraft test.
