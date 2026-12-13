package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WaterReactionGameTests {
    private WaterReactionGameTests() {}

    @GameTest(template = "empty5x5", timeoutTicks = 200)
    public static void stationaryFloatingZombieKeepsBuoyancyAfterAnArrowHit(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 5; y++) {
                helper.setBlock(new BlockPos(x, y, z), x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.GLASS : Blocks.WATER);
            }
        }
        var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 4, 2));
        mob.setBaby(false);
        var level = helper.getLevel();
        var host = BodyManager.ensure(mob, level);
        helper.assertTrue(host != null, "could not create the submerged body");
        var body = host.body;
        double[] heightAtHit = {0};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!BodyManager.hasBody(mob) || body.floating() && body.movingSlowly(.25), "the body did not settle in water"))
                .thenExecute(() -> {
                    heightAtHit[0] = mob.getY();
                    double[] chest = {mob.getX(), mob.getY() + .9, mob.getZ()};
                    Arrow arrow = new Arrow(level, chest[0] - 1.5, chest[1], chest[2]);
                    arrow.setDeltaMovement(1.8, 0, 0);
                    helper.assertTrue(mob.hurt(level.damageSources().arrow(arrow, null), 2), "arrow was rejected");
                })
                .thenIdle(28)
                .thenExecute(() -> {
                    var current = BodyManager.hasBody(mob) ? BodyManager.ensure(mob, level) : null;
                    double drop = heightAtHit[0] - mob.getY();
                    helper.assertTrue(mob.isAlive() && (current == null || current.body.floating() && drop < .8),
                            "the body sank after the hit (drop " + drop + " blocks)");
                })
                .thenSucceed();
    }
}
