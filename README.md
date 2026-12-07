# WORM WOMP WOMP

A small, slightly ridiculous deep-ocean creature project for **Minecraft 1.20.1 Forge**. The name is the brand; the creature and its behavior are the important part.

The project is a five-segmented marine ambush predator. It searches for a suitable burrow, hides in soft terrain or walls, senses nearby activity, and uses a procedural body and jaw system to grab targets.

## Project notes

- **Main concept and technical specification:** [PROJECT_SPEC.md](PROJECT_SPEC.md)
- **Target:** Minecraft 1.20.1, Forge
- **Model direction:** five major segments, separate left/right jaw groups, two independent maxilla groups and three feeler groups
- **Visual direction:** natural dark reddish-brown / plum body, with a separate striped emissive texture for the feelers\n- **Habitat:** a dedicated dark deep-ocean region, provisionally called Abyss, planned around Y=-50 with controlled Voronoi-style placement and a roughly 300×300-block target minimum\n- **Environment:** two custom terrain blocks, low-visibility underwater fog and restrained marine-snow particles
- **Current model:** 42 cubes, organized into a procedural-ready Blockbench hierarchy; no embedded texture yet.
- **Initial integration:** geometry-first is fine. A simple base or placeholder texture is enough; detailed texturing is not a blocker.

## Model structure

The current Blockbench hierarchy and pivots are documented in [PROJECT_SPEC.md](PROJECT_SPEC.md). Keep the five body-segment groups as siblings under `body_root`. The head owns separate jaw and feeler groups. This matches the planned path-based procedural controller.

## Development notes

- Read the project specification before changing behavior, model structure or technical assumptions.
- Treat the specification as the current record of agreed design decisions. Do not silently turn open questions into implemented requirements.
- All creature motion is procedural. Do not add pre-authored animation clips as a shortcut.
- Keep the animal's decision-making straightforward. Prioritize convincing body motion, segment follow-through, contact and grabbing.
- Validate a burrow's material, depth and available space before the creature commits to entering it.
- The creature must keep searching until it finds a valid hiding place; do not make it settle for an unsuitable nearby location.
- Do not replace the segmented contact concept with one oversized body AABB. The final multi-hitbox synchronization design remains pending review and testing.
- Limit terrain changes to approved burrow materials. Handle suspicious blocks carefully so their stored data is not lost.
- Avoid adding unrelated mechanics or visual effects that are not part of the agreed concept.
- When a design decision changes, update the specification so the next development session has the same source of truth.

## Status

Concept and model planning are in progress. The model has a near-final blockout, while implementation and the final in-game scale are still pending.
