# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: 0.3.12 chunk-aware open-water roaming

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1 with no GeckoLib or other model-animation dependency
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Exposed swimming follows long, gradual cubic courses that are free to cross chunk boundaries. Chunk coordinates are calculated from world coordinates, including negative positions, and influence deterministic course selection without defining a movement cage
- Ordinary routes turn roughly 18–25 degrees over a 40–48 block curve radius. Their longer paths reduce the frequency of direction changes while preserving a continuous broad looping course
- Obstacle alternatives include gentler and wider arcs in either direction. If a curve is obstructed, direction-aware A* searches a bounded local window that can cross multiple chunks; water and head-clearance checks remain active throughout
- Chunk boundaries are geometric coordinates, not loaded-chunk tests. The route planner does not pin the head to its current chunk or stop it from entering neighboring chunks
- A 3.8-block look-ahead follows the longer curves while forward thrust still scales continuously with head-to-course alignment
- Course direction and route sequence are saved with the entity; old patrol-direction data remains readable for existing saves
- Project-owned Blockbench renderer with runtime bone transforms using the Blockbench ZYX rotation order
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

## Not in 0.3.11 yet

Seafloor crawling, burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing and passenger capture remain planned work. The current chunk-local circular patrol is only an interim exposed search behavior until seafloor crawling and burrow behavior are implemented. The current rig exposes exact OBB overlap and ray-segment queries from the same model geometry used by the renderer. Player and living-entity separation uses the immutable server snapshot. Block-contact correction uses segment-specific compliance and velocity response. Self-collision resolves non-adjacent OBB overlap, while flexible feelers and the tail tip receive spring impulses instead of pushing living entities away as rigid obstacles. Feelers expose a server-side recent-contact signal for future aggression logic, but the aggression/attack behavior is not connected yet. The revised motion still needs live-client tuning, especially shell contact at uneven terrain, path selection around complex underwater terrain, and feeler response at varied approach speeds. Vanilla crosshair selection and damage routing through individual OBBs are not yet connected. This still needs in-game and multiplayer testing and tuning.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.
