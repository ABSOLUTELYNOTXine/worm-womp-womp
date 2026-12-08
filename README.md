# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design requires fully runtime-computed body movement, accurate articulated hitboxes, physical collision response, sensory feelers, burrowing and grabbing. Authored animation clips and keyframes are strictly prohibited.

## Current prototype: 0.1.0

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1; GeckoLib 4.4.5 is currently used for model / rig rendering and the emissive layer, not as the movement system
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Water-bound movement, random swimming and smooth swimming look control
- Temporary code-driven bone offsets for a basic visual test; this is not the final procedural motion system
- Separate emissive glow-mask texture for the feeler markings
- No authored animation clips or keyframes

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
- `bobbit_worm_glow.png`: glow-mask source; packaged as GeckoLib's `_glowmask` texture

The committed model contains **45 cubes and 16 bone groups**. The current outliner and pivot information are recorded in [PROJECT_SPEC.md](PROJECT_SPEC.md).

## Build

**Target:** Minecraft 1.20.1, Forge 47.4.28, Java 17. GeckoLib 4.4.5 is currently a model / rendering dependency only; its animation-clip system is not part of the design.

With Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The GitHub Actions workflow builds on `windows-2022` with Java 17 and uploads the resulting mod JAR as a workflow artifact.

## Not in 0.1.0 yet

Burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing, passenger capture and runtime segment hitboxes remain planned work. The current swimming prototype is only a first integration base. Its simple code-driven bone sway is temporary and does not satisfy the final procedural-motion requirement. Accurate segment hitboxes, physical collision volumes and the full runtime procedural body controller are still required.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.
