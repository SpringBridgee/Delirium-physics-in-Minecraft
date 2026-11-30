# Model and physical heading fixes (2026-11-30)

- Skeleton skin: dedicated 64x32 head/body, 2x12x2 bendable limbs, no zombie hat or outer skin layers. Living hosts and corpses share this path.
- Physical walking: turn all physical parts about the pelvis at up to 0.14 radians per tick, including linear and angular velocities. Retain relative joint rotations.
- Pause forward input until sufficiently aligned; disable SDK stick instead of passing an active zero stick (which invokes random wandering).
- Support neck using SDK mask un; preserve spine balance. Apply partial arm guidance to keep forearms clear of torso. Release walking guidance on stop/reaction through the existing host lifecycle.
- Navigation fallback now turns physical pose while following horizontal navigation movement. Vanilla head look fields are no longer forcibly overwritten.

Validation: gradlew.bat test reobfJar succeeded; 31 tests, zero failures. Tests include head/chest facing four cardinal directions, limb thickness/UV layout, previous walking/arm and physics checks. Production jar contains bundled native library and SRG registration names.

Limit: no in-game visual verification in this run. Test pursuit of an iron golem, 90/180 degree path corners, skeleton corpses, and hit-to-fall transitions in the game.
