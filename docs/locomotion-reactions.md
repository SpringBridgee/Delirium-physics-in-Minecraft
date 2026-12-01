# Walking, zombie arms and animation hit geometry

Animated locomotion now samples a distance-driven gait with opposite arm/leg swing and knee flexion. It uses Entity.walkDist for phase on both client and server, rather than the client-only walkAnimation accumulator. AnimationFrames supplies the same pose to rendering, projectile intersections, blood anchors and the first physical frame.

Unarmed zombies with a live target acquire a physical body even when animatedLocomotion is enabled. Both arms follow separate reachable hand targets through native muscle constraints; they are not keyframed. A successful vanilla attack briefly increases that reach's muscle strength. The former visual ZOMBIE_READY/ZOMBIE_UNARMED overlays and the separate pointArm attack are bypassed for unarmed zombies. Weapon-bearing entities retain their existing weapon animations. Vanilla attack damage and timing remain unchanged.

Animated hosts participate in the existing arrow/TACZ per-part sweep without allocating native bodies merely for queries. The client suppresses speculative vanilla arrow hits for these hosts too. The first actual impact creates the body from AnimationFrames and applies the existing reaction. The physical rendering path does not blend through an older animated pose after impact.

NmBody.takeLocomotionPose retains the supplied current pose, transfers root movement measured from the entity's tick displacement, and limits relative limb linear/angular velocity from abrupt animation changes. Teleports and first-tick placement do not become incoming movement. The lower-level takeAnimationPose API remains available for callers that supply continuous sampled animation frames.

Regression coverage: LocomotionReactionTest checks gait arm swing and joint lengths, an abrupt clip/yaw transition at adult and baby sizes, and a physical reach responding to an impulse. LocomotionReactionGameTests checks a real arrow hitting an animated arm outside the vanilla AABB, plus native zombie reaching with no second single-arm attack. Test entities are cleaned up so the target villager cannot attract mobs from later navigation tests.

This does not add GTA IV walk clips, dynamic melee targeting outside Minecraft's selection box, or change the default-off animatedLocomotion setting. Client visual review, multiplayer timing and real TACZ compatibility still require in-game acceptance.

## Validation (2026-12-01)

Forge build/reobfuscation and all 112 JUnit/native tests passed. The existing 43 GameTests passed in their original namespace (forge/build/locomotion-existing-gametests.log). Both new GameTests passed separately with -PgameTestNamespaces=activeragdoll_animation (forge/build/locomotion-focused-gametests.log). The new namespace carries its own empty structure template. Combining the new scenes with the original suite changed the shared test layout/order and produced variable navigation failures; those combined runs are not reported as passing. An unchanged HEAD baseline also passed all 43 original tests.
