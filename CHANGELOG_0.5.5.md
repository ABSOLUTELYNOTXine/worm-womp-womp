# 0.5.5 — Audit corrections to WormAmbush integration

## Corrected

- Replaced the rail follower's post-cap PBD projection with a source-style sequential chain step. Each node receives the source spacing band (80–102% of the project's fixed rest length) and the per-phase displacement cap before its new position is committed.
- Added a deterministic assertion that every rail-following node respects its per-tick displacement cap.
- Restored the source 0.45 feeler contact radius and its 25% night increase around the project's exact model-derived feeler OBBs.
- Moved feeler and jaw contact checks to a post-motion phase, after the shell solver and current-tick collision snapshot are updated.
- Anchored the burrow transition rail to the entity's current head position rather than the previous committed node-0 position.

## Architecture mapping and remaining verification

The current model uses six fixed motion nodes and one fixed rest spacing. The source's variable `getSegmentSpacing(i)` is therefore represented by the same spacing tolerance around the project's fixed rest length. The source's host-side `shouldBurrow(target)` predicate is not included in the supplied fragment; the project currently uses valid nearby-prey acquisition as its adapter.

Windows CI runs `gradle --no-daemon build verifyModel` with Java 17. The result validates compilation and deterministic model/rail checks, not in-game or multiplayer behavior.
