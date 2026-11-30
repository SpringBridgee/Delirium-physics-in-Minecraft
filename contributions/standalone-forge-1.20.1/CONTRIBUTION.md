# Standalone Forge 1.20.1 contribution

Complete shareable snapshot of Jurckz-ctrl's independently customized project, originally reconstructed from a private 0.2.1 build. Offered for review and reuse in this directory; not integrated into upstream's multi-project runtime/build. Some functionality may overlap upstream.

Includes extensible host profiles, corpse textures, skeleton meshes/UVs, outer skin layers, piglins and piglin brutes, custom weapon poses, diagonal melee swings, bow/crossbow charging and release, relaxed carrying poses, combat spine support, and a client visual running gait. Projectile synchronization uses protocol 2; client and server must use matching mod versions.

Navigation separates travel from target-facing for ranged retreat/strafing, preserves turn momentum, and avoids interrupting deliberate turns as stalled movement. Backward/pure sideways target speed is limited to 1.6 blocks/s; forward speed is capped at 3.2 blocks/s. Spine support and reduced melee lunge affect physical behavior. Visual weapon/running clips do not retime damage or replace physical leg collision shapes.

Performance changes reduce temporary arrays, merge host discovery, reject disjoint swept-limb bounds, and suppress only network-identical poses. Physics frequency and collision precision are retained. No measured TPS improvement is claimed.

Validation: the matching original development project passed gradlew.bat build, 55 tests with no failures, including native physics, geometry, animation continuity and numerical-equivalence regressions. Submitted files are compared byte-for-byte with that source. No Minecraft visual, multiplayer or full AI playtest is claimed. Native tests require local SDK/data, absent here.

Includes source/tests, localization/resources, Gradle wrapper/build setup and documentation. Private GTA exports, DLLs, private config, runtime directories, logs and compiled mod JARs are excluded. Build independently with JDK 17 and ./gradlew build after supplying required local test/runtime dependencies. This is not a dependency-free binary release.

中文：完整独立 Forge 项目更新，包含猪灵/蛮兵、武器动作、后退横移稳定性、奔跑外观及性能优化，供上游审核取用；没有直接替换上游架构。55 项测试通过，游戏观感和多人联机仍待验证。未上传私人数据、DLL 或成品。
