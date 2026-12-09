# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: 0.3.10 balanced exploratory swimming

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1 with no GeckoLib or other model-animation dependency
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Exposed search movement is mostly steady, with small course corrections as the default, ordinary turns at intervals and rare sharper changes. Each decision is made relative to the worm's current heading, not pulled toward its original spawn direction
- Every open-water route is built as a smooth cubic curve with its starting tangent aligned to the previous course and its ending tangent aligned to the new search course. The curve is checked for full-body clearance before use
- If the preferred curve is obstructed, direction-aware A* builds a safe detour, charging for sharp turns and vertical movement. Vertical transitions are reserved for obstacles, are strongly penalized and remain bounded to four blocks
- A look-ahead path follower aims five blocks along the curve, so the head starts turning progressively instead of changing direction at a waypoint. Forward thrust scales continuously with course alignment
- Course choices are deterministic per entity and route sequence. Gentle corrections dominate, ordinary turns change the course by 7–17 degrees, and rare 24–42 degree turns have a 700-tick minimum cooldown. Route handoff preserves the final tangent. This is exposed search/relocation behavior, not the worm's permanent lifestyle
- Project-owned Blockbench renderer with runtime bone transforms using the Blockbench ZYX rotation order
- Six-node body follow simulation with per-link orientation, segment spacing, inertia and noise-driven secondary motion
- One shared Kraken-style collision rig with seven body sections and 45 per-cube OBBs; every model cube participates in physical block and living-entity contacts
- OBB-vs-OBB SAT prevents non-adjacent body sections from passing through one another; adjacent sections remain free to articulate at their joints
- Every structural body OBB is a zero-compliance solid. External living entities are moved out of the model volumes without counter-displacing the worm. Upward-facing contacts set grounded state and reset fall distance so an entity can stand on the model. Adjacent shell sections have a separate low-strength mutual repulsion, while their articulated links remain free to bend
- Each sensory feeler is split into a fixed base and two spring-driven links. The joints receive their own low-amplitude procedural swim motion and retain spring response to contact, so they move while swimming instead of waiting for a collision to animate them
- The orange tail tip has its own low-stiffness spring joint and yields to blocks and living entities without treating the whole tail as a rigid wall
- The six-node shell uses a separate position-based solver: inertial movement and a progressive swimming wave are integrated first, then link lengths and a soft anti-fold bend limit are projected iteratively. The solver does not pull the body toward a straight heading line; shell contact, self-collision and look-ahead avoidance remain connected to the same nodes
- The exposed search pattern uses current-heading-relative course decisions: small corrections are common, ordinary turns are less frequent, and sharp turns are uncommon events separated by a cooldown
- Clear water routes use a cubic curve that preserves the incoming and outgoing course tangents. Curves are checked against full-body clearance; blocked curves fall back to direction-aware A* detours
- Head steering follows a look-ahead point along the actual curve. Vertical changes are kept out of ordinary search movement and only occur when the obstacle planner needs them
- The first head-shell link retains a separate 95-degree physical anti-fold safety guard; it does not decide the route or clamp the navigation target
- The head orientation and spring angles are interpolated from server motion snapshots on clients
- One immutable model-derived server collision snapshot per tick is reused for living-entity contacts; block and self-contact use the same OBB/SAT transforms
- F3+B draws exact oriented model-part hitboxes: green for main body, amber for details and orange for flexible appendages
- The supplied base texture replaces the previous entity texture. The supplied `bobbit_worm_glow.png` is generated from the exact 24 visible pixel coordinates and colors in `src/main/glow/bobbit_worm_glowmask.pixels`, uses existing model UVs, and is rendered separately after the base batch through a full-bright emissive pass
- No child PartEntity objects or per-part entity IDs
- A 0.01×0.01 no-physics parent tracking anchor; model OBBs are the custom collision geometry
- A dedicated 64-block render-distance check, independent of the tiny tracking AABB
- Third-party entity occlusion culling bypass for the long articulated model; normal camera-frustum culling remains enabled
- Single additive full-bright emissive glow pass without depth writes
- Degenerate Blockbench planes rendered as separated two-sided surfaces to prevent coplanar depth conflicts
- Verified rail pivots and feeler-tip pivot continuity at startup
- No authored animation clips, keyframes or canned movement sequences

Use the spawn egg, or run:

```mcfunction
/summon womp_womp:bobbit_worm
```

## Non-negotiable movement and physics rules

All creature movement must be calculated live at runtime. No authored animation clips, keyframes, timelines, canned poses, animation presets or fixed-loop substitutes are allowed. The body must follow its actual movement path with segment spacing, inertia, damping and physical response. Jaws and feelers must also react to live targets and contacts.

The finished creature must have accurate per-part interaction hitboxes **and** separate physical collision volumes that follow the procedural body. One large entity AABB is not sufficient.

The model loader, renderer, procedural transform system and collision rig are project-owned. No external model-animation or rendering library is used. The entity's root AABB is only a tiny server/client tracking anchor. All 45 Blockbench cubes have individual oriented collision volumes, grouped by their owning articulated section. F3+B shows the exact model-derived OBBs. Vanilla crosshair targeting and damage routing through those OBBs remain separate work.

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

## Not in 0.3.10 yet

Seafloor crawling, burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing and passenger capture remain planned work. The current meandering route is only an interim exposed search/relocation pattern until seafloor crawling and burrow behavior are implemented. The current rig exposes exact OBB overlap and ray-segment queries from the same model geometry used by the renderer. Player and living-entity separation uses the immutable server snapshot. Block-contact correction uses segment-specific compliance and velocity response. Self-collision resolves non-adjacent OBB overlap, while flexible feelers and the tail tip receive spring impulses instead of pushing living entities away as rigid obstacles. Feelers expose a server-side recent-contact signal for future aggression logic, but the aggression/attack behavior is not connected yet. The revised motion still needs live-client tuning, especially shell contact at uneven terrain, path selection around complex underwater terrain, and feeler response at varied approach speeds. Vanilla crosshair selection and damage routing through individual OBBs are not yet connected. This still needs in-game and multiplayer testing and tuning.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.
