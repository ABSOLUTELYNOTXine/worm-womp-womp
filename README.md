# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: 0.4.10 stable floor support and complete OBB contacts

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1 with no GeckoLib or other model-animation dependency
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Exposed swimming follows long, gradual cubic courses that are free to cross chunk boundaries. Chunk coordinates are calculated from world coordinates, including negative positions, and influence deterministic course selection without defining a movement cage
- Open-water routes use individualized 29–59 degree course changes and radii up to 30 blocks, with stable per-worm turn and curvature bias layered over route-specific variation
- Obstacle alternatives include gentler and wider arcs in either direction. If a curve is obstructed, direction-aware A* searches a bounded local window that can cross multiple chunks; water and head-clearance checks remain active throughout
- Chunk boundaries are geometric coordinates, not loaded-chunk tests. The route planner does not pin the head to its current chunk or stop it from entering neighboring chunks
- Every worm derives a stable movement profile from its UUID: individual swimming/crawling speed, turn response, look-ahead, course curvature/radius, gait phase/frequency/amplitude and initial start delay
- A 2.9-block look-ahead follows the stronger curves responsively while forward thrust still scales continuously with head-to-course alignment
- Course direction and route sequence are saved with the entity; old patrol-direction data remains readable for existing saves
- Project-owned Blockbench renderer with runtime bone transforms using the Blockbench ZYX rotation order
- Six-node body follow simulation with per-link orientation, segment spacing, inertia and noise-driven secondary motion
- One shared Kraken-style collision rig with seven body sections and 45 per-cube OBBs; every model cube participates in physical block and living-entity contacts
- OBB-vs-OBB SAT prevents non-adjacent body sections from passing through one another; adjacent sections remain free to articulate at their joints
- Every structural body OBB is a zero-compliance solid. External living entities are moved out of the model volumes without counter-displacing the worm. Upward-facing contacts set grounded state and reset fall distance so an entity can stand on the model. Adjacent shell sections have a separate low-strength mutual repulsion, while their articulated links remain free to bend
- Each sensory feeler is split into a fixed base and two spring-driven links. The joints receive their own low-amplitude procedural swim motion and retain spring response to contact, so they move while swimming instead of waiting for a collision to animate them
- The orange tail tip has its own low-stiffness spring joint and yields to blocks and living entities without treating the whole tail as a rigid wall
- The six-node shell uses a separate position-based solver: inertial movement and a progressive swimming wave are integrated first, then link lengths and a soft anti-fold bend limit are projected iteratively. The solver does not pull the body toward a straight heading line; shell contact, self-collision and look-ahead avoidance remain connected to the same nodes
- Curves are checked against water and the head's movement-clearance volume. Valid routes may pass through neighboring chunks without treating chunk borders as obstacles
- Open-water routes use long cubic arcs that preserve incoming and outgoing course tangents. Curves are checked against water and the head's movement-clearance volume; blocked arcs fall back to bounded A* that can cross chunk boundaries
- Head steering follows a look-ahead point along the actual curve. Vertical changes are kept out of ordinary search movement and only occur when the obstacle planner needs them
- The first head-shell link retains a separate 95-degree physical anti-fold safety guard; it does not decide the route or clamp the navigation target
- The head orientation and spring angles are interpolated from server motion snapshots on clients
- One immutable model-derived server collision snapshot per tick is reused for living-entity contacts; all 45 model OBBs resolve block contacts during swimming and crawling. After rigid and flexible contacts, every crawling node including the head is projected back above its sampled floor support, so a ceiling or side contact cannot drive the body through the seabed
- F3+B draws exact oriented model-part hitboxes: green for main body, amber for details and orange for flexible appendages
- The supplied base texture replaces the previous entity texture. The supplied `bobbit_worm_glow.png` is generated from the exact 24 visible pixel coordinates and colors in `src/main/glow/bobbit_worm_glowmask.pixels`. Its full-bright pass is restricted to the six marked north/south faces on the three feeler tips and places the glow outside each matching base face
- No child PartEntity objects or per-part entity IDs
- A 0.01×0.01 no-physics parent tracking anchor; model OBBs are the custom collision geometry
- A dedicated 64-block render-distance check, independent of the tiny tracking AABB
- Third-party entity occlusion culling bypass for the long articulated model; normal camera-frustum culling remains enabled
- The three paper-thin feeler tips render only the side facing the camera in both the base and emissive passes; the opposite side is not submitted through the near-side texture
- The six selected tip faces receive full-bright emission with a wider exterior offset than the base surface, avoiding a second visible layer between the two sides
- Seafloor locomotion uses a separate terrain-aware route planner and a slower crawling gait. The head follows sampled collision-shape surfaces, and each articulated body node progressively settles to the local seafloor height with link constraints re-applied after support correction
- Crawling evaluates six long, gentle course alternatives in either direction. Detour curves span at least 15 blocks and preserve their incoming and outgoing tangents
- The active crawl route is re-checked every eight ticks through a 15-block look-ahead corridor. If newly obstructed, a new route is planned from the current heading before the head reaches the obstacle
- Crawling uses a 5.0–6.8 block individual path-following look-ahead and reduced yaw/pitch acceleration to avoid late, abrupt turns. One-block rises are followed as terrain and the crawler returns to its stored starting surface height after the bump; changes of two blocks or more are routed around
- When a floor route is exhausted, the worm searches for a collision-clear upward water escape route before using its last-resort head strike. The escape lift uses a reduced initial clearance volume so the creature can leave its floor-supported posture without immediately colliding with the seabed
- The creature gradually rolls its dorsal side, including all three feeler groups, upward as it transitions from swimming to crawling. The roll completes in about 20 ticks and is synchronized with continuously blended shell and feeler gait waves
- Verified rail pivots and feeler-tip pivot continuity at startup
- No authored animation clips, keyframes or canned movement sequences

Use the spawn egg, or run:

```mcfunction
/summon womp_womp:bobbit_worm
```

## Non-negotiable movement and physics rules

All creature movement must be calculated live at runtime. No authored animation clips, keyframes, timelines, canned poses, animation presets or fixed-loop substitutes are allowed. The body must follow its actual movement path with segment spacing, inertia, damping and physical response. Jaws and feelers must also react to live targets and contacts.

The finished creature must have accurate per-part interaction hitboxes **and** separate physical collision volumes that follow the procedural body. One large entity AABB is not sufficient.

The model loader, renderer, procedural transform system and collision rig are project-owned. No external model-animation or rendering library is used. The entity's root AABB is only a tiny server/client tracking anchor. All 45 Blockbench cubes have individual oriented collision volumes, grouped by their owning articulated section. F3+B shows the exact model-derived OBBs. Player attack targeting and per-part damage routing through those OBBs remain separate gameplay work.

## Model and textures

- `bobbit_worm.bbmodel`: current Blockbench source
- `bobbit_worm.png`: supplied base texture
- `bobbit_worm_glow.png`: separate emissive overlay, generated at build time from `src/main/glow/bobbit_worm_glowmask.pixels` and rendered by the native full-bright additive pass

The committed model contains **45 cubes and 23 bone groups**, including six additional feeler joints and one independent tail-tip joint. Its Blockbench source is packaged as a runtime resource; both rendering and hitbox geometry are derived from the same model.

## Build

**Target:** Minecraft 1.20.1, Forge 47.4.28, Java 17. No external animation or model-rendering library is required.

With Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The GitHub Actions workflow builds on `windows-2022` with Java 17 and uploads the resulting mod JAR as a workflow artifact.

## Still planned after 0.4.10

Burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing and passenger capture remain planned work. Seafloor crawling is now implemented as a separate exposed-terrain locomotion mode; it does not yet dig into blocks or hide beneath the seabed. The current rig exposes exact OBB overlap and ray-segment queries from the same model geometry used by the renderer. Player and living-entity separation uses the immutable server snapshot. Block-contact correction uses segment-specific compliance and velocity response. Self-collision resolves non-adjacent OBB overlap, while flexible feelers and the tail tip receive spring impulses instead of pushing living entities away as rigid obstacles. Feelers expose a server-side recent-contact signal for future aggression logic, but the aggression/attack behavior is not connected yet. The terrain planner, bilateral floor settling and staged obstacle response still need live-client tuning on stepped, sloped and enclosed underwater terrain. Player attack targeting and per-part damage routing through individual OBBs remain future work. The creature's maximum-health attribute is now set to 80 HP. Predatory detection, active attacks, grabbing and passenger capture also remain future work. This still needs in-game testing and tuning.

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


## 0.4.9: one-block terrain return and complete OBB contacts

- Keep a persistent reference surface for the complete crawling session, including route replans and save/reload. A one-block rise is traversable, but it does not become a new baseline: the worm follows it and then settles back to the same surface level. A two-block or larger offset is rejected by natural-curve following, route scanning and A* and must be detoured around.
- Restore physical block-contact resolution while crawling for all 45 model-derived OBBs. Every non-flexible cube keeps its own deepest contact before corrections are accumulated by articulated node; total node correction remains bounded. The crawl support solver owns upward rigid underside support, while side walls, ceilings and flexible feeler/tail contacts continue through OBB collision.
- Set the maximum-health attribute to 80 HP. Per-part player attack damage remains future gameplay work.
- Add deterministic checks for one-block rise-and-return eligibility, rejection of a two-block height offset, and crawl OBB contact routing.

Live Minecraft testing is still required to confirm the feel of the terrain return, OBB contact alignment across all articulated sections, and contact stability in real underwater terrain.


## 0.4.10: prevent crawl support loss under block contacts

- Stop discarding upward-facing rigid OBB corrections while crawling. Bottom shell contacts now resolve like every other physical block contact.
- Add a post-contact floor-support pass after self-collision and block collision. It checks the head/root and all five articulated body nodes against the nearest valid water-covered support surface.
- Recover a node upward by at most 0.35 blocks per tick when a contact has displaced it below the support anchor. Preserve horizontal position, remove downward vertical velocity, and avoid snapping or moving nodes that are already above support or have no valid floor sample.
- Keep per-cube deepest contacts, bounded per-node correction and the original 0.4.9 one-block climb / two-block detour rule.
- Add a deterministic regression check for bounded recovery, unchanged horizontal coordinates, no downward snapping, and safe handling when there is no support sample.

The submitted logs confirm that version 0.4.9 loads and enters the world without a mod-specific exception, but they do not record the worm's spawn coordinates or per-tick motion. Actual placement on the seafloor and enclosed-terrain behavior still require an in-game confirmation.
