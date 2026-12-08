# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: native procedural swimmer

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1 with no GeckoLib dependency
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Intermittent swimming bursts separated by idle periods
- Native Blockbench model renderer with runtime body-segment transforms
- Six-node body follow simulation with segment spacing, inertia and noise-driven secondary motion
- Model-derived oriented hitboxes with SAT overlap tests and player penetration correction
- Separate full-bright emissive pass for the glow-mask texture
- No authored animation clips, keyframes or canned movement sequences

Use the spawn egg, or run:

```mcfunction
/summon womp_womp:bobbit_worm
```

## Non-negotiable movement and physics rules

All creature movement must be calculated live at runtime. No authored animation clips, keyframes, timelines, canned poses, animation presets or fixed-loop substitutes are allowed. The body must follow its actual movement path with segment spacing, inertia, damping and physical response. Jaws and feelers must also react to live targets and contacts.

The finished creature must have accurate per-part interaction hitboxes **and** separate physical collision volumes that follow the procedural body. One large entity AABB is not sufficient.

GeckoLib or another rendering library may only assist with geometry / rig rendering and effects such as emissive textures. It must not own or play movement. The simple bone sway in 0.1.0 is temporary test movement, not the accepted final system.

## Model and textures

- `bobbit_worm.bbmodel`: current Blockbench source
- `bobbit_worm.png`: base texture
- `bobbit_worm_glow.png`: glow-mask source rendered by the native full-bright emissive pass

The committed model contains **45 cubes and 16 bone groups**. Its Blockbench source is packaged as a runtime resource; both rendering and hitbox geometry are derived from the same model.

## Build

**Target:** Minecraft 1.20.1, Forge 47.4.28, Java 17. No external animation or model-rendering library is required.

With Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The GitHub Actions workflow builds on `windows-2022` with Java 17 and uploads the resulting mod JAR as a workflow artifact.

## Not in 0.1.0 yet

Burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing, passenger capture and runtime segment hitboxes remain planned work. The current prototype has a no-physics 0.01×0.01 root tracking anchor. Its separate body hitboxes are generated from the Blockbench cubes and resolve player penetration. Block collision response, non-player entity collision, burrowing, wall hiding, attacks, grabbing and capture remain future stages.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.
