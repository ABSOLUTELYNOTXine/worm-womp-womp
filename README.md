# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: 0.3.6 solid all-part collision and active swimming

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1 with no GeckoLib or other model-animation dependency
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Water searching uses extended bounded 3D A* routes over clear water cells, with swept clearance checks, diagonal corner checks and waypoint smoothing. Route attempts are longer and more frequent so the creature spends more time swimming; burrowing is not yet implemented
- Project-owned Blockbench renderer with runtime bone transforms using the Blockbench ZYX rotation order
- Six-node body follow simulation with per-link orientation, segment spacing, inertia and noise-driven secondary motion
- One shared Kraken-style collision rig with seven body sections and 45 per-cube OBBs
- OBB-vs-OBB SAT prevents body sections from passing through one another. Adjacent rigid `shell` segments retain a small, capped mutual separation force instead of being excluded from self-contact
- All 45 physical model OBBs are solid surfaces, including shell, detail and flexible feeler parts. Players and other living entities are displaced away from every part and can stand on top; entity contact never counter-pushes any worm segment. Block contact still resolves against every part. The shell itself remains rigid
- Each sensory feeler is split into a fixed base and two independently spring-driven links. Mid and tip springs now receive continuous low-amplitude procedural motion during idle and stronger swimming motion, while still yielding to contact and transferring motion down the appendage
- The orange tail tip has its own low-stiffness spring joint and yields to blocks and living entities without treating the whole tail as a rigid wall
- The six-node shell uses a separate position-based solver: inertial movement and a progressive swimming wave are integrated first, then link lengths and a soft anti-fold bend limit are projected iteratively. The solver does not pull the body toward a straight heading line; shell contact, self-collision and look-ahead avoidance remain connected to the same nodes
- Swimming is more active, with higher speed, longer routes and shorter pauses. The head uses stronger look-ahead avoidance when the body enters its path; thrust remains interlocked with head orientation and stops while the head is misaligned. Lateral and reverse drift are discarded before translation
- The head orientation and spring angles are interpolated from server motion snapshots on clients
- One immutable model-derived server collision snapshot per tick is reused for living-entity contacts; block and self-contact use the same OBB/SAT transforms
- F3+B draws exact oriented model-part hitboxes: green for main body, amber for details and orange for flexible appendages
- The supplied feeler glow mask is represented by its exact 24 visible pixel coordinates and colors in `src/main/glow/bobbit_worm_glowmask.pixels`. Gradle generates the 512x512 PNG from this source, with four luminous pixels on each side of each of the three `tip` cubes. The mask uses the model's existing UVs and is drawn after the base-texture batch in one full-bright eyes pass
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
- `bobbit_worm.png`: supplied 512x512 creature texture used as the base layer
- `bobbit_worm_glowmask.png`: generated at build time from `src/main/glow/bobbit_worm_glowmask.pixels`, then rendered by the native additive full-bright pass

The committed model contains **45 cubes and 23 bone groups**, including six additional feeler joints and one independent tail-tip joint. Its Blockbench source is packaged as a runtime resource; both rendering and hitbox geometry are derived from the same model.

## Build

**Target:** Minecraft 1.20.1, Forge 47.4.28, Java 17. No external animation or model-rendering library is required.

With Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The GitHub Actions workflow builds on `windows-2022` with Java 17 and uploads the resulting mod JAR as a workflow artifact.

## Not in 0.3.6 yet

Burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing and passenger capture remain planned work. The current rig exposes exact OBB overlap and ray-segment queries from the same model geometry used by the renderer. Player and living-entity separation uses the immutable server snapshot. Block-contact correction uses segment-specific compliance and velocity response. Self-collision resolves non-adjacent OBB overlap, while flexible feelers and the tail tip receive spring impulses instead of pushing living entities away as rigid obstacles. Feelers expose a server-side recent-contact signal for future aggression logic, but the aggression/attack behavior is not connected yet. The revised motion still needs live-client tuning, especially shell contact at uneven terrain, path selection around complex underwater terrain, and feeler response at varied approach speeds. Vanilla crosshair selection and damage routing through individual OBBs are not yet connected. This still needs in-game and multiplayer testing and tuning.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.
