package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_swimming")
@PrefixGameTestTemplate(false)
public final class SwimmingGameTests {
    @GameTest(template = "empty5x5", timeoutTicks = 160)
    public static void enteringWaterReleasesWalkingPhysics(GameTestHelper helper) {
        pool(helper);
        var mob = helper.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 3, 2));
        var host = BodyManager.ensure(mob, helper.getLevel());
        helper.assertTrue(host != null, "could not create walking body");
        host.locomotion = true;
        double[] startX = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(HostTypes.swimming(mob) && !BodyManager.hasBody(mob),
                        "water did not release walking physics"))
                .thenExecute(() -> {
                    startX[0] = mob.getX();
                    mob.setDeltaMovement(new Vec3(.12, .1, 0));
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    helper.assertTrue(!BodyManager.hasBody(mob), "swimmer was taken over again");
                    helper.assertTrue(mob.getX() > startX[0] + .05, "swimming movement was blocked");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 200)
    public static void waterReactionReturnsControl(GameTestHelper helper) {
        pool(helper);
        var mob = helper.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 3, 2));
        var host = BodyManager.ensure(mob, helper.getLevel());
        helper.assertTrue(host != null, "could not create reaction body");
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!BodyManager.hasBody(mob), "water reaction never released control"))
                .thenExecute(() -> helper.assertTrue(mob.isAlive(), "swimmer died during recovery"))
                .thenSucceed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 200)
    public static void arrowReactionKeepsBuoyancyOrReturnsControl(GameTestHelper helper) {
        WaterReactionGameTests.stationaryFloatingZombieKeepsBuoyancyAfterAnArrowHit(helper);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void swimmingPersistsAtSurfaceAndOnDeepRiverbed(GameTestHelper helper) {
        pool(helper);
        var mob = helper.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
        // Deep water must remain swimming even when vanilla reports contact with the riverbed.
        mob.setOnGround(true);
        helper.assertTrue(HostTypes.swimming(mob), "deep riverbed reverted to standing");
        double surface = BodyIO.waterSurface(helper.getLevel(), new double[]{mob.getX(), mob.getY(), mob.getZ()});
        mob.setPos(mob.getX(), surface - .2, mob.getZ());
        mob.setOnGround(false);
        for (int i = 0; i < 40; i++) {
            mob.tickCount++;
            helper.assertTrue(HostTypes.swimming(mob), "surface swimmer reverted to standing");
            var frames = AnimationFrames.sample(mob, new double[]{mob.getX(), mob.getY(), mob.getZ()}, 1);
            helper.assertTrue(frames[dev.ragdoll.nm.McRig.HEAD_B][1] < -.3,
                    "surface swimmer rendered an upright pose");
            var stroke = new AnimationFrames.Gait(i * .16f, (i + 1) * .16f, 0, 0, 0);
            double[] origin = {mob.getX(), mob.getY(), mob.getZ()};
            double[] state = McRig.renderState(AnimationFrames.sample(mob, origin, 1, stroke), origin);
            var bounds = BodyIO.bounds(state);
            helper.assertTrue(bounds.minY < surface && bounds.maxY > surface,
                    "surface stroke must straddle the waterline");
        }
        // The same shallow immersion with ground support is wading, not swimming.
        mob.setOnGround(true);
        helper.assertTrue(!HostTypes.swimming(mob), "shallow wading started swimming");
        mob.setPos(mob.getX(), surface + .1, mob.getZ());
        mob.setOnGround(false);
        helper.assertTrue(!HostTypes.swimming(mob), "leaving water retained swimming");
        helper.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void groundedHostWadesInOneWaterBlock(GameTestHelper h) {
        h.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
        h.setBlock(new BlockPos(2, 1, 2), Blocks.WATER);
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
        mob.setOnGround(true);
        h.assertTrue(!HostTypes.swimming(mob), "wading should retain the standing pose");
        h.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void lateTrackingAndCombatUseTheSameSwimmingFrame(GameTestHelper h) {
        pool(h);
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 3, 2));
        mob.setOnGround(false);
        mob.setLeftHanded(false);
        mob.setAggressive(true);
        mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        double[] origin = {mob.getX(), mob.getY(), mob.getZ()};
        var gait = AnimationFrames.gait(mob);
        var rest = AnimationFrames.sample(mob, origin, 1, gait);
        mob.tickCount += 20;
        h.assertTrue(java.util.Arrays.deepEquals(rest, AnimationFrames.sample(mob, origin, 1, gait)),
                "a different local entity clock changed the pose for the same received gait");
        h.assertTrue(!java.util.Arrays.deepEquals(rest, AnimationFrames.sample(mob, origin, 0, gait)),
                "previous and current stroke are identical");
        mob.attackAnim = mob.oAttackAnim = .5f;
        var swing = AnimationFrames.sample(mob, origin, 1, gait);
        h.assertTrue(!java.util.Arrays.equals(rest[McRig.R_HAND], swing[McRig.R_HAND])
                && java.util.Arrays.equals(rest[McRig.R_LEG], swing[McRig.R_LEG]), "sword swing lost the kick or hand motion");
        mob.attackAnim = mob.oAttackAnim = 0;
        mob.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
        var carry = AnimationFrames.sample(mob, origin, 1, gait);
        mob.startUsingItem(InteractionHand.MAIN_HAND);
        var charge = AnimationFrames.sample(mob, origin, 1, gait);
        h.assertTrue(!java.util.Arrays.equals(carry[McRig.R_HAND], charge[McRig.R_HAND]),
                "swimming suppressed crossbow charging");
        mob.stopUsingItem();
        h.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 140)
    public static void bleedingContinuesAfterSwimmerLeavesPhysics(GameTestHelper h) {
        pool(h);
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 3, 2));
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        Bleeding.gunHit(mob, body, Skeleton.BODY, body.chestMc(), 2);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!BodyManager.hasBody(mob), "expected animation handoff"))
                .thenExecuteAfter(15, () -> {
                    var wound = mob.getPersistentData().getList(Bleeding.KEY, net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
                    long remaining = wound.getLong("Until") - h.getLevel().getGameTime();
                    h.assertTrue(mob.isAlive() && !BodyManager.hasBody(mob), "swimmer was not animated");
                    h.assertTrue(remaining > 0 && Math.abs(wound.getInt("Ticks") - remaining) <= 1,
                            "wound timer stopped or advanced twice during handoff");
                    wound.putLong("Until", h.getLevel().getGameTime() + 2);
                })
                .thenExecuteAfter(4, () -> h.assertTrue(!mob.getPersistentData().contains(Bleeding.KEY),
                        "expired wound survived without a physical body"))
                .thenSucceed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void armedSwimmerKeepsStrokeAndTorso(GameTestHelper h) throws Exception {
        pool(h);
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 3, 2));
        h.assertTrue(HostTypes.swimming(mob), "expected deep water");
        double[] origin = {mob.getX(), mob.getY(), mob.getZ()};
        var rifle = dev.ragdoll.forge.test.RagdollGameTests.testGun("ak47");
        for (boolean left : new boolean[]{true, false}) {
            mob.setLeftHanded(left);
            int arm = left ? McRig.L_ARM : McRig.R_ARM;
            int hand = left ? McRig.L_HAND : McRig.R_HAND;
            for (float phase : new float[]{0, 1.57f, 3.14f, 4.71f}) {
                var gait = new AnimationFrames.Gait(phase, phase, 0, 0, 0);
                mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                var stroke = AnimationFrames.sample(mob, origin, 1, gait);
                mob.setItemInHand(InteractionHand.MAIN_HAND, rifle);
                var carry = AnimationFrames.sample(mob, origin, 1, gait);
                for (int i = 0; i < McRig.BONES; i++) {
                    if (i < arm || i > hand) h.assertTrue(java.util.Arrays.equals(stroke[i], carry[i]),
                            "gun changed the free stroke, torso or kick");
                }
                h.assertTrue(carry[hand][2] > carry[arm][2] + .09, "wrist dipped below shoulder");
                var gun = HumanoidGun.held(mob, McRig.renderState(carry, origin, HostTypes.size(mob)), true, false);
                var direction = new org.joml.Vector3f(0, 0, -1).rotate(gun.rotation());
                h.assertTrue(direction.y > .2 && direction.z > .95, "muzzle did not stay up and forward");
            }
        }
        h.succeed();
    }

    private static void pool(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z),
                    x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.GLASS : Blocks.WATER);
        }
    }
}
