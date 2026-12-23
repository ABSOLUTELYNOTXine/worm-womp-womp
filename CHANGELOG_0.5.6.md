# 0.5.6 — Deep-ocean target acquisition

- Replaced the 16 × 10 × 16 prey scan with a 128-block spherical scan over the connected server-player list. The earlier vertical range could not see a player swimming near the ocean surface while the worm was at deep-ocean depth.
- Kept the source's player-only prey policy and its exclusion of creative players.
- Improved no-target diagnostics: server logs now include nearest player name/distance and the count of creative players within the scan.
- Successful burrow start and all site rejection reasons are visible at INFO level.
- Includes the 0.5.5 rail speed-cap, current-pose OBB contact, feeler day/night sensitivity, current-head anchoring and ocean-floor lookup corrections.

Validation command: `gradle --no-daemon build verifyModel` on Windows / Java 17. In-game behavior still requires a live test.
