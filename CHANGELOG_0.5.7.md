# 0.5.7 — Autonomous burrowing and jaw passenger capture

- Restored the original autonomous crawl search: after 80 continuous ticks of seafloor crawling, the worm attempts a tail-first burrow regardless of player presence or game mode. Player acquisition remains for hidden alert and ambush only.
- Replaced the near-vertical pose's discontinuous world-up reference with a yaw-stable dorsal frame for the subsurface head and articulated links.
- Synchronized the subsurface state to clients so the stable frame is also used when rendering the hidden worm.
- Bite confirmation now requires the midpoint between the exact `jaw_l.tip` and `jaw_r.tip` OBB centres to enter the prey's bounds.
- Replaced velocity pulling toward the entity root with a single passenger seat positioned at the current jaw-tip midpoint on server and client.
- Excluded the captured passenger from ordinary shell-separation displacement and added release handling for dismount, burrow exit, capture completion, and stale NBT-restored passengers.
- Added deterministic checks for the autonomous 80-tick trigger, model jaw-tip geometry, midpoint calculation and near-vertical frame continuity.

Validation command: `gradle --no-daemon build verifyModel` on Windows / Java 17. Live in-game and multiplayer behavior still requires testing.
