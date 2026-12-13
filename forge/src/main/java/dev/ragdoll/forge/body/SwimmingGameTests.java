package dev.ragdoll.forge.body;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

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
        }
        // The same shallow immersion with ground support is wading, not swimming.
        mob.setOnGround(true);
        helper.assertTrue(!HostTypes.swimming(mob), "shallow wading started swimming");
        mob.setPos(mob.getX(), surface + .1, mob.getZ());
        mob.setOnGround(false);
        helper.assertTrue(!HostTypes.swimming(mob), "leaving water retained swimming");
        helper.succeed();
    }

    private static void pool(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z),
                    x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.GLASS : Blocks.WATER);
        }
    }
}
