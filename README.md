# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: 0.6.3 adult burrow lifecycle

The 0.6.3 build retains the supplied 24-pixel feeler glow overlay from 0.6.2 and adds the first adult burrow lifecycle, a persistent 3x3 shaft, tail-first entry, two resting postures, a limited burrow ambush and night emergence.

- Forge 1.20.1 with no GeckoLib or other model-animation dependency
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Maximum health: 80 HP; damage is temporarily disabled from every source
- Exposed swimming follows long, gradual cubic courses that are free to cross chunk boundaries. Chunk coordinates are calculated from world coordinates, including negative positions, and influence deterministic course selection without defining a movement cage
- Open-water routes use individualized 29–59 degree course changes and radii up to 30 blocks, with stable per-worm turn and curvature bias layered over route-specific variation
- Obstacle alternatives include gentler and wider arcs in either direction. If a curve is obstructed, direction-aware A* searches a bounded local window that can cross multiple chunks; water and head-clearance checks remain active throughout
- Chunk boundaries are geometric coordinates, not loaded-chunk tests. The route planner does not pin the head to its current chunk or stop it from entering neighboring chunks
- Every worm derives a stable movement profile from its UUID: individual swimming/crawling speed, turn response, look-ahead, course curvature/radius, gait phase/frequency/amplitude and initial start delay
- A 2.9-block look-ahead follows the stronger curves responsively while forward thrust still scales continuously with head-to-course alignment
- Course direction and route sequence are saved with the entity; old patrol-direction data remains readable for existing saves
- Project-owned Blockbench renderer with runtime bone transforms using the Blockbench ZYX rotation order
- Six-node body follow simulation with per-link orientation, segment spacing, inertia and noise-driven secondary motion
- One shared collision rig with seven body sections and 45 per-cube OBBs. All six articulated `shell` OBBs are solid: they push other model hitboxes out of overlapping sections and take priority when repelling other living entities. Flexible feelers and the tail keep their spring-based contacts
- OBB-vs-OBB SAT prevents non-adjacent body sections from passing through one another; adjacent sections remain free to articulate at their joints
- Every structural body OBB is a zero-compliance solid. External living entities are moved out of the model volumes without counter-displacing the worm. Upward-facing contacts set grounded state and reset fall distance so an entity can stand on the model. Adjacent shell sections have a separate low-strength mutual repulsion, while their articulated links remain free to bend
- Each sensory feeler is split into a fixed base and two spring-driven links. The joints receive their own low-amplitude procedural swim motion and retain spring response to contact, so they move while swimming instead of waiting for a collision to animate them
- The orange tail tip has its own low-stiffness spring joint and yields to blocks and living entities without treating the whole tail as a rigid wall
- The crawl planner now tries a straight 28-block route first. Turning alternatives are only considered when the direct floor path is obstructed. One-block ledges remain traversable while two-block ledges require a route around them; the crawler can pitch up or down to 45 degrees when following a steep support profile
- Every body section derives yaw from its own articulated path tangent and receives a curvature-driven bank of up to 42 degrees, so turns travel through the full body instead of remaining a head-only rotation
- The model's actual feeler-bearing +X side is the dorsal side. It stays aligned with world-up while swimming and crawling, leaving the opposite belly surface facing down. Open-water movement keeps the long body axis level; only seafloor following pitches the body along terrain
- Living-entity repulsion aggregates exact OBB-vs-mob-hitbox SAT contacts into an outward vector, adds a bounded velocity impulse and keeps world-collision checks before positional correction
- The 45 model OBBs remain individual volumes. The parent entity does not receive one merged model-sized AABB.
- The six-node shell uses one position-based solver. Swimming keeps the root and every current/previous shell node on one shared Y plane during integration and disables vertical swim-wave displacement; crawling uses the same links in full 3D so they can follow the sampled floor. Link lengths, anti-fold limits, shell contacts, self-collision and look-ahead avoidance remain part of that same solver
- Curves are checked against water and the head's movement-clearance volume. Valid routes may pass through neighboring chunks without treating chunk borders as obstacles
- Open-water routes use long cubic arcs that preserve incoming and outgoing course tangents. Curves are checked against water and the head's movement-clearance volume; blocked arcs fall back to bounded A* that can cross chunk boundaries
- Head steering follows a look-ahead point along the actual curve. Vertical changes are kept out of ordinary search movement and only occur when the obstacle planner needs them
- The first head-shell link retains a separate 95-degree physical anti-fold safety guard; it does not decide the route or clamp the navigation target
- The head orientation and spring angles are interpolated from server motion snapshots on clients
- One immutable model-derived server collision snapshot per tick is reused for living-entity contacts; block and self-contact use the same OBB/SAT transforms
- F3+B draws exact oriented model-part hitboxes: green for main body, amber for details and orange for flexible appendages
- The supplied base texture replaces the previous entity texture. The supplied `bobbit_worm_glow.png` is the exact transparent UV overlay, containing 24 opaque cyan pixels across the six existing feeler-tip faces. It is packaged directly and rendered with the existing full-bright two-sided pass; no generated mask or new geometry is used
- No child PartEntity objects or per-part entity IDs
- A 0.01×0.01 no-physics parent tracking anchor; model OBBs are the custom collision geometry
- A dedicated 64-block render-distance check, independent of the tiny tracking AABB
- Third-party entity occlusion culling bypass for the long articulated model; normal camera-frustum culling remains enabled
- The three paper-thin feeler tips render only the side facing the camera in both the base and emissive passes; the opposite side is not submitted through the near-side texture
- The six selected tip faces receive full-bright emission with a wider exterior offset than the base surface, avoiding a second visible layer between the two sides
- Seafloor locomotion uses a separate terrain-aware route planner and a slower crawling gait. The head follows sampled collision-shape surfaces, and each articulated body node progressively settles to the local seafloor height with link constraints re-applied after support correction
- Crawling evaluates six long, gentle course alternatives in either direction. Detour curves span at least 15 blocks and preserve their incoming and outgoing tangents
- The active crawl route is re-checked every eight ticks through a 15-block look-ahead corridor. If newly obstructed, a new route is planned from the current heading before the head reaches the obstacle
- Crawling uses a 5.0–6.8 block individual path-following look-ahead and reduced yaw/pitch acceleration to avoid late, abrupt turns. Two-block ledges exceed the crawl step limit and are routed around rather than treated as climbable terrain
- When a floor route is exhausted, the worm searches for a collision-clear upward water escape route before using its last-resort head strike. The escape lift uses a reduced initial clearance volume so the creature can leave its floor-supported posture without immediately colliding with the seabed
- The creature gradually rolls its dorsal side, including all three feeler groups, upward as it transitions from swimming to crawling. The roll completes in about 20 ticks and is synchronized with continuously blended shell and feeler gait waves
- Verified rail pivots and feeler-tip pivot continuity at startup
- No authored animation clips, keyframes or canned movement sequences

- Adult lifecycle: swim, crawl and search the seabed, excavate a burrow, rest inside, then leave and swim away when the entrance or supporting walls become unusable.
- The burrow is a straight 3x3 vertical shaft up to 24 layers deep. It removes one 3x3 layer every four ticks from the surface downward while the articulated body turns gradually toward vertical and backs tail-first into the opening.
- Excavation is limited to approved sediment blocks and the natural overworld base-stone tag; ores, bedrock and other block types are rejected. A placed block using one of the same whitelisted block states cannot be distinguished from natural terrain.
- Each adult selects either a deep hidden resting posture or a head-out posture with its maxillae and mandibles spread. A filled entrance or insufficient surrounding wall support makes the burrow unusable and triggers an exit followed by swimming relocation.
- At night, the hidden posture can slowly extend by two or three articulated sections. The full 3x3 water column must provide at least seven blocks for a two-section extension or ten for a three-section extension; when only two fit, a three-section preference falls back to two.
- Mandibles and maxillae retract while swimming, crawling and fully hidden. They open when the head is exposed, then the mandibles snap shut during the burrow ambush. A hidden worm can attack when a player looks into the opening; this is not yet a general chase attack outside the burrow.

Use the spawn egg, or run:

```mcfunction
/summon womp_womp:bobbit_worm
```

## Non-negotiable movement and physics rules

All creature movement must be calculated live at runtime. No authored animation clips, keyframes, timelines, canned poses, animation presets or fixed-loop substitutes are allowed. The body must follow its actual movement path with segment spacing, inertia, damping and physical response. Jaws and feelers must also react to live targets and contacts.

The finished creature must have accurate per-part interaction hitboxes **and** separate physical collision volumes that follow the procedural body. One large entity AABB is not sufficient.

The model loader, renderer, procedural transform system and collision rig are project-owned. No external model-animation or rendering library is used. Segment transforms are rendered relative to the shared head-root frame, preserving the model's Blockbench pivot hierarchy. The base-texture pass uses no dynamic living-entity overlay on the custom geometry; the separate bobbit_worm_glow.png pass uses a full-bright cutout render type and submits both sides of the six feeler-tip UV faces. The entity keeps its compact 0.01×0.01 tracking anchor and is not exposed as one oversized target box. Exact client and server ray selection against the 45 model OBBs is retained for later combat, but damage is disabled: the entity rejects every incoming damage source and the per-part damage handler is inactive. The six named shell OBBs are the rigid collision surfaces; they repel other articulated hitboxes on different sections and take priority when separating external living entities. F3+B shows the exact model-derived OBBs.

## Model and textures

- `bobbit_worm.bbmodel`: current Blockbench source
- `bobbit_worm.png`: supplied base texture
- `bobbit_worm_glow.png`: supplied transparent 512×512 UV overlay with exactly 24 opaque cyan pixels, packaged directly and rendered with a full-bright, two-sided cutout pass and Z-offset

The committed model contains **45 cubes and 23 bone groups**, including six additional feeler joints and one independent tail-tip joint. Its Blockbench source is packaged as a runtime resource; both rendering and hitbox geometry are derived from the same model.

## Version numbering

Use the short release sequence **0.5.1 through 0.5.9**, then move to **0.6.0** and continue with **0.6.x** patch releases such as **0.6.3**. Do not create a 0.5.10 release.

## Build

**Target:** Minecraft 1.20.1, Forge 47.4.28, Java 17. No external animation or model-rendering library is required.

With Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The GitHub Actions workflow builds on `windows-2022` with Java 17 and uploads the resulting mod JAR as a workflow artifact.

## Still planned after 0.6.3

The first adult burrow cycle and a basic ambush from an occupied burrow are now implemented. Still planned: the dedicated Abyss biome, marine snow, broader aggression and prey pursuit outside the burrow, full grabbing/passenger capture, and live-client tuning of burrow fit, mouth articulation and terrain behavior. The current implementation does not add juvenile worms or reproduction. The terrain planner, bilateral floor settling and staged obstacle response still need live-client tuning on stepped, sloped and enclosed underwater terrain. The terrain routing, push response, burrow transitions and body movement still need in-game and multiplayer testing. General pursuit and attack behavior while swimming or crawling outside a burrow is not connected yet.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.


## 0.3.15: grounded crawling and individual movement

- The head/root is actively held at the collision-shape floor anchor below it. Future route waypoint height controls neither lift nor buoyancy; routes steer horizontal movement only.
- Upward and downward drift are corrected every server tick with a bounded vertical hold. During a temporary floor-search miss, vertical drift is cleared while the creature reacquires the floor; only a longer loss of support returns it to swimming.
- Crawl navigation rejects large vertical gaps from the floor anchor.
- Each entity receives stable UUID-derived movement traits: swim/crawl speed, turn response and acceleration, route curvature and radius, look-ahead, gait frequency/amplitude/phase, initial route sequence and start delay. Identical UUIDs reproduce identical traits; different worms do not share a single movement rhythm.


## 0.3.16: terrain-following shell contact

- Rigid body segments no longer receive upward SAT separation impulses from the seabed while crawling. Head contact, wall contact, ceiling contact and all flexible-appendage contacts remain active.
- The articulated shell uses a one-sided terrain support constraint instead: nodes are projected out of the ground if they fall below the sampled support surface, while downward settling toward lower ground remains damped.
- Support samples cover the centre and multiple points across and along each segment footprint, so the shell follows sloped and stepped terrain rather than checking only the node's centre column.
- The terrain constraint is solved iteratively with link distances and bend limits, preserving articulated spacing while the head leads up a slope and the rear segments follow.


## 0.3.17: crawl-only block collision bypass

- While the worm is crawling, its model hitboxes no longer run block-contact separation at all. This removes repeated SAT impulses and segment snapping against the seabed. Block collision is restored automatically in swimming mode.
- The crawl root's vertical control is one-way: it can rise toward the current or upcoming floor but never receives a downward swimming velocity while crawling.
- The head samples several floor points ahead and begins rising before reaching a higher traversable surface. Articulated segments then follow the raised terrain profile.
- Shell terrain support is also one-way: nodes below the sampled floor are pushed upward, while nodes above a lower floor are never pulled downward through the terrain.


## 0.3.18: terrain-aware route selection and obstacle recovery

- Crawl root support follows sampled floor anchors in both directions. Upward correction is faster; downward settling is slower and only targets a real sampled surface.
- Head pitch follows the local floor slope with a bounded angle. Height anticipation is capped by look-ahead distance instead of snapping toward the highest point in front.
- The seafloor pathfinder tries each planned destination during its A* fallback, allowing it to choose a viable route around a blocked preferred endpoint. Two-block surface changes remain outside the crawl step limit.
- If no floor route remains, the water pathfinder searches upward and forward for a collision-clear escape route. The first lift step uses head-height clearance so the creature can leave its floor-supported posture.
- If neither navigation mode finds a route, the worm remains still unless breakable natural terrain is directly in its head strike area. It then performs three procedural recoil-and-lunge impacts, advancing block crack stages before destroying eligible blocks on impact three. The mechanic respects mobGriefing and never targets block entities or unbreakable blocks.
- Automated checks cover bidirectional root settling, bounded slope anticipation and pitch, two-block step rejection, bilateral segment support, and the three-hit crack progression.


## 0.4.8: long-range crawl obstacle recognition and smooth detours

- Give seafloor crawling its own six-plan route family, independent of open-water roaming. The plans use 18–30 degree arcs with 46–56 block radii, preserve curve tangents, and end at least 15 blocks from the current position.
- Check the active crawl route 15 blocks ahead every eight server ticks. Sample the terrain and full crawl-clearance envelope along the planned corridor; replan from the current heading when the corridor becomes obstructed.
- Increase each worm's crawl path-following look-ahead from 1.55–2.20 to 5.0–6.8 blocks. Reduce crawl yaw and pitch rates and accelerations so the head and following body begin the detour gradually.
- Expand the local seafloor A* bounds for the longer detour endpoints and increase its turn cost to favor smoother routes.
- Add deterministic checks for 15-block route coverage, minimum detour length, gentle arc limits, preserved curve tangents, and individualized longer crawl look-ahead.


## 0.5.1: restore the 0.4.8 seafloor movement

- Restore the seafloor movement and route behavior from 0.4.8. The persistent starting-height baseline introduced in 0.4.9 is removed.
- Keep the original adjacent-surface step check: a one-block surface change is traversable, while a direct two-block ledge is rejected by crawl route planning.
- Keep crawl-time model OBB block-contact solving disabled, as it was in 0.4.8. Swimming block contacts and living-entity collision handling remain intact.
- Remove the post-contact upward recovery pass added in 0.4.10. Floor following remains owned by the original crawl controller and articulated shell support solver.
- Retain the 80 HP balance change introduced in 0.4.9.

This release deliberately restores the established 0.4.8 crawl behavior rather than introducing a new movement controller.


## 0.5.2: server tick safety and collision broadphase

- Stop custom server movement and contact simulation as soon as the entity is no longer alive. Vanilla death handling remains in control of the death lifecycle.
- On a failed open-water route search, advance the deterministic route sequence and reverse the preferred course direction. A later retry therefore explores a new plan set instead of repeating the same five candidates indefinitely.
- Use the union bounds of each immutable collision snapshot as a broadphase check before iterating its 45 model-derived OBBs for flexible contacts and living-entity separation.
- Remove an unused collision record.
- Add a deterministic validation that advancing the open-water route sequence changes the generated route candidate.

The 0.4.8 seafloor movement, floor-support math, crawl controller and crawl-time block-contact policy are unchanged.


## 0.5.3: terrain climbing, whole-body banking and per-part combat

- One-block floor changes are accepted consistently by both route validation and corridor smoothing. Only changes above the 1.05-block traversal limit are routed around as ledges.
- Crawl head pitch can reach 45 degrees. The articulated segments orient from their own path tangents and bank into turns with a bounded 42-degree roll.
- The crawl frame aligns the model's feeler-bearing dorsal side toward the upper side of the terrain frame, keeping the belly directed toward the seafloor.
- Living-entity separation uses the union bounds only as a broadphase. The actual repulsion direction and strength are computed from per-cube OBB-versus-entity-hitbox SAT contacts, with a bounded outward velocity impulse and block-safe position correction.
- The server-side melee handler uses the selectable model envelope only for broad-phase targeting, then ray-tests the nearest exact OBB and applies that part's damage class. Hits through blocks and empty gaps do not count.
- The existing 80 HP health pool is retained. Main shell cubes deal 3.0 damage per accepted hit; vulnerable details, feelers and tail parts deal 1.0; jaw and maxilla parts are immune to ordinary impacts and play a distinct impact sound.
- CI model validation checks the complete 45-cube damage classification, terrain step thresholds, sloped belly-down orientation, turn banking and exact OBB repulsion math.


## 0.6.1: visible feeler glow, temporary invulnerability and shell collision

- Render the six feeler-tip UV faces with the regular entity cutout shader family, a Z-offset and full-bright lightmap so the opaque cyan pixels are visibly drawn by the same entity rendering path as the base model.
- Submit both sides of the thin feeler-tip planes in the emissive pass. Camera-facing suppression remains limited to the base-texture pass.
- Reject all incoming damage sources at the entity level. The existing per-part damage routing remains dormant until combat is re-enabled.
- Make all six named shell OBBs explicit solid colliders. Shell contact has priority when separating external living-entity hitboxes.
- In the articulated self-contact solver, shell OBBs push hitboxes belonging to other body sections away. Attached non-flexible geometry sharing the same segment transform is excluded; feelers and other flexible appendages continue to deflect through their spring joints.
- Add deterministic checks for six shell colliders, shell-only external repulsion and shell-to-other-section contact selection.


## 0.6.2: supplied feeler glow overlay only

- Package the exact supplied `bobbit_worm_glow.webp` overlay as a valid 512×512 PNG, retaining its 24 visible pixels in the six existing feeler-tip UV regions.
- Keep the existing full-bright renderer and model geometry unchanged.
- All movement, damage and collision code remains identical to 0.6.1. The experimental 0.6.2 section-local collision changes were reverted.

## 0.6.3: adult burrow lifecycle and mandible poses

- Add a 3x3 vertical burrow up to 24 blocks deep, excavated one layer every four ticks from the surface downward.
- Rotate the articulated body into the shaft as it is excavated, entering tail-first with the head held at the entrance.
- Add UUID-derived deep-hidden and head-out resting variants, persistence, entrance/support validation and exit behavior when the burrow is damaged or filled.
- Add slow night emergence of two or three sections, constrained by a full-width water-clearance check.
- Retract jaws and maxillae during swimming, crawling and hidden rest; expose them in visible postures and close the mandibles during the burrow strike.
- CI #224 passed on Windows 2022 with Java 17. A live Minecraft client check is still required for the exact model fit and appendage angles.
