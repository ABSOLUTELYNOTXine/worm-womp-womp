# 0.5.4 — Complete WormAmbush source integration

## Restored from the supplied source

- Burrow attempts are gated by an acquired valid prey target and use the source retry interval; the unsupported host-only `shouldBurrow(target)` hook is mapped to this repository's current prey scan and validation.
- Tail-first burrow planning retains the source mouth offset, surface/depth calculations, loaded-chunk checks and optional lower knee.
- Removed the added requirement that every block in the complete tunnel volume belong to a narrow soft-material whitelist. The parent entity already uses the project's no-physics path; burrowing passes through terrain without destroying or replacing blocks.
- Added the ordinary head-trail follower. The controller keeps a temporary sub-step head point until the separate six-node shell solver consumes it, then rolls it back until enough distance accumulates. The trail resets on a large displacement and is trimmed in batches.
- Matched the source minimum cruising cap and explicit burrowing/hidden/strike/drag/retract node caps while retaining the current fixed six-node layout, position-based link constraints and bend solver.
- Restored the head-orientation blend toward vertical during the final fifth of burrowing, plus guards that abort safely if a burrow or attack rail becomes invalid.
- Restored the source day/night collar profile, raise/lower rates, night-scaled alert radius, vertical target bound, sneaking radius, upright head axis and procedural sway.
- Strike origin is calculated from the current point on the burrow rail.
- Kept more precise project-native feeler and jaw OBB contact instead of downgrading to approximate point spheres and a single head AABB.
- Preserved bounded strike reach, predictive lead, bite damage, timed drag/chew, retract, cooldown, flinch and safe NBT recovery.

## Validation

The existing Windows GitHub Actions build runs `gradle --no-daemon build verifyModel` on Java 17. The rail-validation test checks head-to-tail sampling, clamping, fixed head position and finite articulated node positions.

In-game and multiplayer verification are still required. The source fragment assumes host methods (`shouldBurrow`, `getSurfaceY`, `getSegmentSpacing`, `onHeadFacing`) that do not exist in this repository; they are mapped to the repository's floor sampler, six-node shell solver and smoothed entity orientation. The exact original body spacing min/max ring is represented by the existing fixed-rest-length constraint solver.
