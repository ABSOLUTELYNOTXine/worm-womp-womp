# 0.5.3 — Procedural burrowing and ambush

## Added
- Server-authoritative burrow, hidden, strike, drag and retract phases adapted from the supplied WormAmbush source.
- Tail-first shaft entry and a bounded rail for the existing six-node articulated shell solver.
- Loaded-chunk and soft-material validation for a 3×3 shaft and optional lower turn.
- Day/night collar exposure, proximity alert and model-OBB feeler contact detection.
- Jaw contact against the existing model-derived jaw OBBs.
- Bounded strike reach, one initial bite hit, timed pull and chew damage.
- NBT persistence for the burrow rail and safe restoration after saving during an active attack.
- Deterministic tests for head-to-tail rail sampling and rail-driven shell finiteness.

## Compatibility and safety
- Target remains Minecraft 1.20.1, Forge 47.4.28 and Java 17.
- Existing Blockbench model, renderer, six-node shell solver and 45 OBBs are retained.
- No GeckoLib, authored clips or child segment entities were added.
- This revision validates a passage but does not remove or replace terrain blocks. Suspicious sand/gravel are excluded.

## Not included yet
- Wall burrows, passenger-seat capture, rescue/stun handling, per-part player damage routing, the Abyss biome and marine snow.
- In-game and multiplayer behavior/performance testing.
