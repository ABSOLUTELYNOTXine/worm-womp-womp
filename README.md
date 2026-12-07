# WORM WOMP WOMP

A segmented marine ambush predator concept for **Minecraft 1.20.1 Forge**.

The current project concept, intended behavior and technical requirements are documented in **[PROJECT_SPEC.md](PROJECT_SPEC.md)**.

The specification covers:
- the five-segment body and purple bioluminescent visual direction;
- spawning unburied, validating a suitable site, and searching until a valid burrow is found;
- rear-first burrowing into approved soft materials, with an estimated 2×2 or 2×3 passage;
- hiding in both terrain and walls;
- reduced contact resistance in soft materials without unrestricted noclip;
- feeler contact, player activity over sand in an approximate 9×9 area, and prolonged nearby presence as detection triggers;
- gradual initial emergence followed by a fast extension and grab;
- fully procedural body, jaw and feeler movement, with no pre-authored animation clips;
- segment contact hitboxes, player capture and the current multiplayer synchronization investigation;
- relocation when a burrow becomes unsuitable, plus unresolved terrain restoration and chunk-unload behavior.

**Status:** documentation and concept only. Implementation has not started.
