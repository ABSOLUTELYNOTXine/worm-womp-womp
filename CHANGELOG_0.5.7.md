# 0.5.7 — Jaw aperture capture and vertical burrow pose

- Removed the Survival/Creative prey filter. Connected players in Survival, Adventure and Creative are valid prey; spectators remain excluded. Creative damage immunity does not prevent sensing or physical capture.
- Replaced “touch either jaw OBB” bite confirmation with a model-derived aperture between the inner jaw parts `jaw_l/arm_b` and `jaw_r/arm_a`. The aperture is rebuilt from the current oriented hitboxes, so jaw animation and head pose remain authoritative.
- The strike curve now terminates with the aperture at the predicted player center rather than moving the entity origin to the player. Strike reach is measured from the mouth aperture.
- Dragging now pulls toward the current mouth aperture after the shell solver updates the pose, not toward the head/entity origin. Range checks and chew timing remain server-authoritative.
- Jaw opening is now a phase-driven opposing articulation and is synchronized to clients; it opens for the strike and narrows for the hold.
- Removed the abrupt vertical reference-axis switch from head and segment orientation. Near-vertical poses use the preserved head azimuth, and a purely vertical look vector no longer resets yaw to an arbitrary heading.
- Added regression checks for a target centered between jaw OBBs, rejection of side/depth contacts, strike-offset rotation and continuity of the head frame approaching vertical.

Validation command: `gradle --no-daemon build verifyModel` on Windows / Java 17. CI validates the model math and compilation; an in-game test is still required to confirm timing and presentation.
