# 0.5.5.1 — Burrow trigger and surface lookup correction

- Replaced crawl-pathfinder floor sampling in burrow planning with the loaded chunk's `OCEAN_FLOOR` heightmap. Crawl navigation's full-body water and collision-clearance requirements no longer block an otherwise valid no-clip burrow site.
- Added server diagnostics for target acquisition and the absence of an eligible prey.
- Preserved the source's `PREY_PLAYERS_ONLY = true` behavior: creative players and mobs do not trigger an ambush.
- Records that the source fragment references an external `shouldBurrow(target)` hook but does not include its implementation; the current adapter uses valid nearby-prey acquisition.

Windows / Java 17 CI must pass `gradle --no-daemon build verifyModel`. In-game testing remains required.
