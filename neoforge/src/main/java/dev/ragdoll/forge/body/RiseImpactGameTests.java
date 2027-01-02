package dev.ragdoll.forge.body;

import dev.ragdoll.nm.NmBody;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_recovery")
@PrefixGameTestTemplate(false)
public final class RiseImpactGameTests {
    @GameTest(template = "empty5x5", batch = "rise_hit", timeoutTicks = 155)
    public static void meleeDuringPushOffCanEndInBalanceSteps(GameTestHelper h) {
        for (int x = 0; x < 5; ++x) for (int z = 0; z < 5; ++z)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        mob.setBaby(false);
        mob.setOnGround(true);
        var level = h.getLevel();
        var host = BodyManager.ensure(mob, level);
        var body = host.body;
        double floor = mob.getY();
        host.react();
        body.shove(null, new double[]{0, 0, 235}, null);
        int[] rise = {0};
        double[] xAtHit = {0};
        h.onEachTick(() -> {
            if (body.phase == NmBody.Phase.GETUP) {
                if (++rise[0] == 18) {
                    h.assertTrue(body.getUpName().startsWith("CMU"), "missing capture");
                    xAtHit[0] = body.hipsMc()[0];
                    var player = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
                    player.setPos(mob.position().add(-1, 0, 0));
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                            HostEnvironment.vector(body.chestMc()));
                    h.assertTrue(mob.hurt(level.damageSources().playerAttack(player), 3), "hit rejected");
                    h.assertTrue(body.bracingRise() && !host.locomotion, "legs did not take the load " + body.getUpName());
                    h.assertTrue(mob.getHealth() < mob.getMaxHealth(), "assisted rise negated damage");
                }
                return;
            }
            if (rise[0] < 18) return;
            h.assertTrue(!body.fallen(), "ordinary push-off hit immediately floored the host");
            if (body.ticks - host.reactionTick >= 14 && body.uprightAt(floor)) {
                h.assertTrue(body.hipsMc()[0] - xAtHit[0] > .10, "host lost sideways momentum");
                mob.discard();
                h.succeed();
            }
        });
    }
}
