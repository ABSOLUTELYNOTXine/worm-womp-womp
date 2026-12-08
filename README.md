# WORM WOMP WOMP

A deep-ocean creature project for **Minecraft 1.20.1 Forge**.

The creature is a large segmented marine ambush predator. The long-term design focuses on procedural body movement, sensory feelers, burrowing and grabbing rather than conventional pre-authored animation clips.

## Current prototype: 0.1.0

The first prototype establishes the creature in the world as a swimming entity.

- Forge 1.20.1 with GeckoLib 4.4.5
- Registered Bobbit Worm entity and a creative-tab spawn egg
- Natural spawning in deep-ocean biomes, below Y = -30
- Water-bound movement, random swimming and smooth swimming look control
- Procedural body-section sway, head bob and independent feeler movement
- Separate emissive glow-mask texture for the feeler markings
- No pre-authored animation clips

Use the spawn egg, or run:

```mcfunction
/summon womp_womp:bobbit_worm
```

## Model and textures

- `bobbit_worm.bbmodel`: current Blockbench source
- `bobbit_worm.png`: base texture
- `bobbit_worm_glow.png`: glow-mask source; packaged as GeckoLib's `_glowmask` texture

The committed model contains **45 cubes and 16 bone groups**. The current outliner and pivot information are recorded in [PROJECT_SPEC.md](PROJECT_SPEC.md).

## Build

**Target:** Minecraft 1.20.1, Forge 47.4.28, Java 17, GeckoLib 4.4.5.

With Gradle 8.8 installed:

```powershell
gradle --no-daemon build
```

The GitHub Actions workflow builds on `windows-2022` with Java 17 and uploads the resulting mod JAR as a workflow artifact.

## Not in 0.1.0 yet

Burrowing, wall hiding, terrain modification, the dedicated Abyss biome, marine snow, detection, attacks, grabbing, passenger capture and runtime segment hitboxes remain planned work. The current swimming prototype is the base to build those systems on.

## Project specification

See [PROJECT_SPEC.md](PROJECT_SPEC.md) for the full creature concept, movement requirements, terrain rules, biome design and open implementation decisions.
