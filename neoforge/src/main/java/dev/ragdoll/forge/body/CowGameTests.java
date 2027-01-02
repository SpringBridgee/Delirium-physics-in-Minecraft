package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.CowBodyEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;
import dev.ragdoll.forge.AnimationOptions;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3f;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class CowGameTests {
    private CowGameTests() {}

    private static Cow spawn(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Cow cow = h.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        cow.setNoAi(true);
        cow.setYRot(0);
        cow.setYHeadRot(0);
        cow.yBodyRot = 0;
        return cow;
    }

    private static AABB lane(GameTestHelper h) {
        return new AABB(h.absolutePos(new BlockPos(0, 0, 0))).inflate(4.5);
    }

    private static CowBodyEntity one(GameTestHelper h) {
        var bodies = h.getLevel().getEntitiesOfClass(CowBodyEntity.class, lane(h));
        h.assertTrue(bodies.size() == 1, "expected one physical cow, got " + bodies.size());
        return bodies.get(0);
    }

    private static void checkJoints(GameTestHelper h, CowPose pose, boolean bent) {
        var copy = CowPose.decode(pose.encode());
        h.assertTrue(copy != null && copy.center().distanceTo(pose.center()) < .001, "invalid cow frame");
        float[] a = copy.angles();
        int flexed = 0;
        for (int i = 0; i < 4; i++) {
            int k = 2 + 3 * i;
            double bend = (a[k + 1] - a[k]) * (i < 2 ? -1 : 1);
            if (bend > .05) flexed++;
            h.assertTrue(bend >= -.001 && bend < 2.24, "cow leg " + i + " bent " + bend);
            h.assertTrue(Math.abs(a[k + 2]) < .69 && Math.abs(a[k] - pose.angles()[k]) < .001,
                    "splay or quantization error");
        }
        if (bent) h.assertTrue(flexed >= 2, "collapsed cow has rigid legs");
    }

    private static void shoot(GameTestHelper h, Vec3 at) {
        var arrow = new Arrow(h.getLevel(), at.x, at.y, at.z - 1.7, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
        arrow.setDeltaMovement(0, 0, 2.3);
        arrow.setBaseDamage(.5);
        h.getLevel().addFreshEntity(arrow);
        arrow.tick();
        h.assertTrue(arrow.isRemoved(), "arrow passed through the cow or bounced");
    }

    private static int stains(Entity owner) {
        return owner.getPersistentData().getList(BloodMarks.KEY, Tag.TAG_COMPOUND).size();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "cow_arrow")
    public static void arrowsFollowThePhysicalCowAndCorpse(GameTestHelper h) {
        Cow cow = spawn(h);
        h.runAfterDelay(4, () -> {
            var body = one(h);
            h.assertTrue(CowBodyEntity.attached(cow) == body, "no physical body before hit");
            shoot(h, body.pose(1).center());
            h.assertTrue(cow.getHealth() < cow.getMaxHealth() && body.arrows().size() == 1, "arrow not attached");
            h.assertTrue(stains(cow) == 1, "expected one wound per damaging arrow");
        });
        h.runAfterDelay(32, () -> {
            var body = one(h);
            h.assertTrue(body.arrows().size() == 1, "lost arrow on recovery");
            cow.kill();
            h.assertTrue(body.isCorpse() && body.isPickable() && body.arrows().size() == 1, "lost corpse arrow");
            h.assertTrue(stains(body) == 1, "lost or duplicated wound on death");
        });
        h.runAfterDelay(69, () -> {
            var body = one(h);
            Vec3 start = body.pose(1).center();
            shoot(h, start);
            h.assertTrue(body.arrows().size() == 2, "corpse did not receive second arrow");
            h.assertTrue(stains(body) == 2, "second arrow left no corpse wound");
            h.runAfterDelay(7, () -> {
                h.assertTrue(body.pose(1).center().z > start.z + .035, "second arrow did not move corpse");
                body.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 55, batch = "cow_rebuild")
    public static void cowKeepsLimbArrowAcrossBodyRebuild(GameTestHelper h) {
        Cow cow = spawn(h);
        h.runAfterDelay(4, () -> {
            var body = one(h);
            var pose = body.pose(1);
            var shin = CowParts.part(pose, 3);
            Vec3 point = shin.world(new Vec3(0, -.19, 0));
            shoot(h, point);
            h.assertTrue(body.arrows().size() == 1 && body.arrows().get(0).getInt("part") == 3,
                    "arrow missed the lower hind leg");
            var mark = cow.getPersistentData().getList(BloodMarks.KEY, Tag.TAG_COMPOUND).getCompound(0);
            h.assertTrue(mark.getInt("Part") == 3 && mark.getString("Kind").equals("arrow")
                    && Math.abs(-mark.getDouble("Y") / 16 - body.arrows().get(0).getFloat("y")) < .001,
                    "wound and arrow disagree on the shin contact");
            var attached = body.arrows().get(0).copy();
            body.discard();
            h.runAfterDelay(5, () -> {
                var rebuilt = one(h);
                h.assertTrue(rebuilt != body && rebuilt.arrows().size() == 1 && attached.equals(rebuilt.arrows().get(0)),
                        "lost or changed the stuck arrow while restoring the body");
                cow.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 90, batch = "cow_push")
    public static void livingAndDeadCowReceiveContact(GameTestHelper h) {
        Cow cow = spawn(h);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var forward = new Vec3(0, 0, .21);
        h.runAfterDelay(5, () -> {
            var body = one(h);
            var start = body.pose(1).center();
            player.setPos(cow.position().add(0, 0, -.77));
            CowBodyEntity.bump(h.getLevel(), player, forward);
            h.assertTrue(stains(cow) == 0, "pushing a living cow caused a wound");
            h.runAfterDelay(5, () -> {
                h.assertTrue(body.pose(1).center().z > start.z + .1 && cow.getHealth() == cow.getMaxHealth(),
                        "walking into cow failed, start=" + start + ", now=" + body.pose(1).center() + ", cow=" + cow.position());
                cow.kill();
            });
        });
        h.runAfterDelay(50, () -> {
            var body = one(h);
            var start = body.pose(1).center();
            player.setPos(start.add(0, -.37, -.82));
            CowBodyEntity.bump(h.getLevel(), player, forward);
            h.runAfterDelay(8, () -> {
                var after = body.pose(1).center();
                h.assertTrue(after.z > start.z + .075, "walking failed to move sleeping corpse");
                h.assertTrue(body.hurt(player.damageSources().playerAttack(player), 4), "corpse rejected melee");
                h.assertTrue(stains(body) == 1, "expected one melee wound after a harmless push");
                h.runAfterDelay(7, () -> {
                    h.assertTrue(after.distanceTo(body.pose(1).center()) > .15, "melee failed to move corpse");
                    body.discard();
                    player.discard();
                    h.succeed();
                });
            });
        });
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 80, batch = "cow_tacz")
    public static void taczRoundMovesCowCorpse(GameTestHelper h) {
        h.assertTrue(net.neoforged.fml.ModList.get().isLoaded("tacz"), "Missing integration for CowGameTests");
        Cow cow = spawn(h);
        cow.kill();
        h.runAfterDelay(42, () -> {
            var body = one(h);
            Vec3 start = body.pose(1).center();
            var shooter = h.spawn(EntityType.ARMOR_STAND, new BlockPos(0, 1, 0));
            try {
                dev.ragdoll.forge.test.RagdollGameTests.fireTacz(h, shooter, "ak47", start.add(0, 0, -1.8), start);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            h.runAfterDelay(8, () -> {
                h.assertTrue(body.pose(1).center().z > start.z + .045, "TACZ failed to move cow corpse");
                shooter.discard();
                body.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 70, batch = "cow_mode")
    public static void cowSwitchesWalkingModes(GameTestHelper h) {
        Cow cow = spawn(h);
        h.runAfterDelay(4, () -> {
            h.assertTrue(CowBodyEntity.attached(cow) != null, "missing default physical gait");
            AnimationOptions.ENABLED.set(true);
        });
        h.runAfterDelay(8, () -> {
            try {
                h.assertTrue(CowBodyEntity.attached(cow) == null, "animation switch did not release cow");
                int count = BodyManager.shoveNear(h.getLevel(), cow.position(), new Vec3(0, 0, 1), 65, cow.getEyePosition());
                h.assertTrue(count >= 1 && CowBodyEntity.attached(cow) != null, "command shove ignored animated cow");
            } finally { AnimationOptions.ENABLED.set(false); }
        });
        h.runAfterDelay(36, () -> {
            h.assertTrue(CowBodyEntity.attached(cow) != null, "physical walking stopped after recovery");
            cow.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 265, batch = "cow_fall")
    public static void liveCowTopplesAndGetsUpAfterSideImpact(GameTestHelper h) {
        Cow cow = spawn(h);
        double floor = cow.getY();
        CowBodyEntity[] original = {null};
        boolean[] down = {false};
        int[] steady = {0};
        // Register observations up front. Adding hundreds of callbacks from
        // inside the shove callback can rehash GameTest's active scheduler.
        h.runAfterDelay(24, () -> {
            var body = one(h);
            h.assertTrue(original[0] == null, "duplicate side impact");
            original[0] = body;
            var start = body.pose(1).center();
            h.assertTrue(start.y > floor + .98, "unsupported at rest");
            CowBodyEntity.shoveNear(h.getLevel(), cow.position(), new Vec3(1, 0, 0), 60,
                    start.add(-1.5, 0, 0));
        });
        for (int tick = 25; tick < 249; tick++) {
            h.runAfterDelay(tick, () -> {
                var body = original[0];
                h.assertTrue(body != null && cow.isAlive() && CowBodyEntity.attached(cow) == body
                        && !body.isRemoved() && !body.isCorpse(), "lost the living body");
                CowPose pose = body.pose(1);
                float up = pose.rotation().transform(new Vector3f(0, 1, 0)).y;
                // A tumbling animal can land a block below the starting pad.
                Vec3 center = pose.center();
                var ground = h.getLevel().clip(new ClipContext(center, center.add(0, -1.5, 0),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cow));
                boolean supported = ground.getType() == HitResult.Type.BLOCK;
                double height = center.y - ground.getLocation().y;
                if (supported && height < .57 && Math.abs(up) < .5) down[0] = true;
                steady[0] = down[0] && supported && up > .97 && height > .99 && height < 1.15
                        && Math.abs(cow.getY() - ground.getLocation().y) < .05 ? steady[0] + 1 : 0;
                if (steady[0] >= 25) {
                    h.assertTrue(cow.position().subtract(center).horizontalDistance() < .05, "host left the body");
                    checkJoints(h, pose, false);
                    cow.discard();
                    h.succeed();
                }
            });
        }
        h.runAfterDelay(249, () -> h.fail(down[0] ? "did not stand up" : "never fell onto its side"));
    }

    @GameTest(template = "empty5x5", batch = "cow_run")
    public static void nativeCowRunsAndLosesSupport(GameTestHelper h) {
        checkStride(h, .38, 29, true);
    }

    @GameTest(template = "empty5x5", batch = "cow_walk")
    public static void nativeCowWalksWithAlternatingSupport(GameTestHelper h) {
        checkStride(h, .195, 41, false);
    }

    private static void checkStride(GameTestHelper h, double input, int ticks, boolean drop) {
        Cow cow = spawn(h);
        double floor = cow.getY();
        cow.setPos(cow.position().add(0, 0, -1));
        try (var rig = new CowPhysics(cow, BodyManager.nm())) {
            for (int i = 0; i < 20; i++) rig.step(h.getLevel(), cow);
            Vec3 start = rig.pose().center();
            int ahead = 0, behind = 0, alternating = 0;
            int[] crossings = new int[4], side = new int[4];
            CowPose previous = rig.pose(), current = previous;
            for (int i = 0; i < ticks; i++) {
                rig.drive(cow, new Vec3(0, 0, input));
                rig.step(h.getLevel(), cow);
                var pose = current.sample(previous, rig.pose(), .5f);
                previous = current;
                current = rig.pose();
                h.assertTrue(pose.center().y > floor + .75 && pose.rotation().transform(new Vector3f(0, 1, 0)).y > .85,
                        "fell on flat ground");
                // Check the visible sole after interpolation. Merely changing knee angles
                // also passed for a cow with both forelegs permanently stretched forward.
                if (i < 5) continue;
                int forward = 0, back = 0;
                for (int l = 0; l < 4; l++) {
                    int j = 2 + l * 3;
                    double offset = -CowPose.UPPER * (Math.sin(pose.angles()[j]) + Math.sin(pose.angles()[j+1]));
                    int direction = offset > .09 ? 1 : offset < -.09 ? -1 : 0;
                    if (direction == 0) continue;
                    if (direction == 1) forward |= 1 << l;
                    else back |= 1 << l;
                    if (side[l] == -direction) crossings[l]++;
                    side[l] = direction;
                }
                ahead |= forward;
                behind |= back;
                alternating |= forward & ((back & 5) << 1 | (back & 10) >> 1);
            }
            h.assertTrue(ahead == 15 && behind == 15 && alternating == 15,
                    "missing fore/aft swing or alternating steps: " + ahead + "/" + behind + "/" + alternating);
            for (int l = 0; l < 4; l++) {
                h.assertTrue(crossings[l] >= 2 && crossings[l] <= 6, "leg " + l + " reversed " + crossings[l] + " times");
            }
            h.assertTrue(current.center().z > start.z + 1, "no forward travel: " + current.center().subtract(start));
            if (drop) {
                for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
                    h.setBlock(new BlockPos(x, 0, z), Blocks.AIR);
                for (int i = 0; i < 10; i++) rig.step(h.getLevel(), cow);
                h.assertTrue(rig.pose().center().y < floor + .6, "stayed suspended after floor removal");
            }
        }
        cow.discard();
        h.succeed();
    }

    @GameTest(template = "empty5x5", batch = "cows")
    public static void cowPoseIsContinuousAtClientTickBoundaries(GameTestHelper h) {
        CowPose[] frames = new CowPose[4];
        for (int i = 0; i < frames.length; i++) {
            float[] a = new float[CowPose.COUNT];
            CowPose.leg(a, 0, i * .2, i * .17, -.1);
            frames[i] = new CowPose(new Vec3(i, 1, 0), new org.joml.Quaternionf().rotationY(i * .4f), a);
        }
        var end = frames[1].sample(frames[0], frames[2], 1);
        var start = frames[2].sample(frames[1], frames[3], 0);
        h.assertTrue(end.center().distanceTo(start.center()) < .00001
                && Math.abs(end.rotation().dot(start.rotation())) > .99999, "torso jumped between samples");
        Vec3 arrow = new Vec3(.11, -.25, .05);
        h.assertTrue(CowParts.part(end, 3).world(arrow).distanceTo(CowParts.part(start, 3).world(arrow)) < .00001,
                "attached arrow jumped between samples");
        for (int i = 0; i <= 10; i++) {
            float t = i / 10f;
            var pose = frames[1].sample(frames[0], frames[2], t);
            h.assertTrue(Math.abs(pose.center().x - (.5 + t)) < .00001, "uneven speed within a tick");
        }
        h.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 80, batch = "cows")
    public static void cowDeathTransfersPoseAndDropsOnce(GameTestHelper h) {
        Cow cow = spawn(h);
        double floor = cow.getY();
        cow.hurt(cow.damageSources().generic(), 2);
        var body = one(h);
        h.runAfterDelay(4, () -> {
            CowPose before = body.pose(1);
            cow.invulnerableTime = 0;
            cow.hurt(cow.damageSources().generic(), 20);
            h.assertTrue(one(h) == body && body.isCorpse() && cow.isInvisible(), "corpse lost physical ownership");
            h.assertTrue(before.center().distanceTo(body.pose(1).center()) < .001, "death reset pose");
        });
        h.runAfterDelay(48, () -> {
            CowPose pose = one(h).pose(1);
            checkJoints(h, pose, true);
            double height = pose.center().y - floor;
            float upright = pose.rotation().transform(new Vector3f(0, 1, 0)).y;
            h.assertTrue(height > .28 && height < .6 && Math.abs(upright) < .85,
                    "cow did not settle on side, height=" + height + " up=" + upright);
            int beef = h.getLevel().getEntitiesOfClass(ItemEntity.class, lane(h)).stream()
                    .filter(e -> e.getItem().is(Items.BEEF)).mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(beef >= 1 && beef <= 3, "unexpected beef count " + beef);
            h.assertTrue(cow.isRemoved(), "original cow still exists");
            body.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty5x5", batch = "cows")
    public static void cowBodyRestsOnSlabsAndFallsWhenRemoved(GameTestHelper h) {
        Cow cow = spawn(h);
        double floor = cow.getY();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE_SLAB);
        cow.setPos(cow.getX(), floor + .5, cow.getZ());
        cow.yBodyRot = 90;
        cow.setYHeadRot(90);
        try (var rig = new CowPhysics(cow, BodyManager.nm())) {
            rig.release();
            for (int tick = 0; tick < 50; tick++) rig.step(h.getLevel(), null);
            CowPose resting = rig.pose();
            double height = resting.center().y - floor;
            h.assertTrue(height > .78 && height < 1.08, "slab contact height=" + height);
            checkJoints(h, resting, true);
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
                h.setBlock(new BlockPos(x, 1, z), Blocks.AIR);
            for (int tick = 0; tick < 40; tick++) rig.step(h.getLevel(), null);
            double drop = resting.center().y - rig.pose().center().y;
            h.assertTrue(drop > .36 && drop < .64, "removing the supporting slab moved the body by " + drop);
        }
        cow.discard();
        h.succeed();
    }

    @GameTest(template = "empty5x5", batch = "cows")
    public static void cowPhysicsLeavesCalvesAndOtherSpeciesAlone(GameTestHelper h) {
        Cow calf = spawn(h);
        calf.setBaby(true);
        calf.hurt(calf.damageSources().generic(), 1);
        var mooshroom = h.spawn(EntityType.MOOSHROOM, new BlockPos(3, 1, 3));
        mooshroom.hurt(mooshroom.damageSources().generic(), 1);
        h.assertTrue(h.getLevel().getEntitiesOfClass(CowBodyEntity.class, lane(h)).isEmpty(),
                "calf or mooshroom was taken over");
        calf.discard();
        mooshroom.discard();
        h.succeed();
    }
}
