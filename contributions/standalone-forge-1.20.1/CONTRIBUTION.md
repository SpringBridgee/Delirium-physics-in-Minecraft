# Complete standalone Forge development project

This directory contains the complete shareable source snapshot of Jurckz-ctrl's independently developed Forge 1.20.1 project, originally reconstructed from a private 0.2.1 jar and subsequently customized. It is submitted as a standalone contribution for review/reference, not as a replacement for upstream's current architecture. Existing upstream source and build files are preserved.

Included: Java sources and tests, resources including English/Chinese localization, Gradle wrapper/build configuration, licensing and project documentation. Local GTA exports, native DLL, caches, logs, runtime directories and built binaries are excluded.

Changes include extensible host profiles, custom corpse textures, skeleton-specific 64x32 rendering and narrow limb meshes, skin outer layers and bend normals, collision/reaction adjustments, TACZ integration, coordinated physical navigation turning with momentum preservation, acceleration smoothing and neck/arm posture support. Production jar builds automatically reobfuscate and verify the entity registration mapping.

Validation: the source project passed `gradlew.bat build`: 33 tests, zero failures (30 native physics tests and 3 mesh tests). Native tests require the author's local runtime dependencies; these are intentionally absent from this contribution. No Minecraft visual/playtesting is claimed. See the source tests for exact coverage. The previous MODEL-TURN-FIX note describes an earlier 31-test checkpoint; the current navigation stability regression is also included.

Build independently from this directory with JDK 17 and `./gradlew build`. For runtime dependencies consult the upstream data setup documentation. This snapshot has not been migrated into the upstream multi-project build and may duplicate functionality already present upstream.


Rear-target navigation follow-up: large heading changes now pause forward effort with hysteresis until the chest faces the path, use a separate turn rate, and do not count as stalled navigation in BodyManager. This avoids switching to translated navigation halfway through a 180-degree turn. A regression tests acquisition of a target behind a moving body from four starting yaws, checking uprightness, turn completion and final head/chest alignment. Original project `gradlew.bat build` passed with 33 tests and production remapping; in-game validation remains pending.
