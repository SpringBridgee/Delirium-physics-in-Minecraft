package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.nm.ImpactReactions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ImpactContactGameTests {
    private static Zombie onFloor(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var target = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        target.setBaby(false);
        target.setItemSlot(EquipmentSlot.HEAD, Items.IRON_HELMET.getDefaultInstance());
        target.setYRot(-90);
        target.yBodyRot = target.yBodyRotO = target.yHeadRot = target.yHeadRotO = -90;
        target.setOnGround(true);
        return target;
    }

    @GameTest(template = "empty5x5", batch = "impact_contacts", timeoutTicks = 30)
    public static void collisionWithStackedBlocksIsNotALowWall(GameTestHelper h) {
        wall(h, 3, ImpactReactions.WALL, false);
    }

    @GameTest(template = "empty5x5", batch = "impact_contacts", timeoutTicks = 30)
    public static void aHipStrikeOnAnExposedEdgeStartsTheWallFall(GameTestHelper h) {
        wall(h, 1, ImpactReactions.LOW_WALL, false);
    }

    @GameTest(template = "empty5x5", batch = "impact_contacts", timeoutTicks = 30)
    public static void aHardCollisionCanInterruptPhysicalWalking(GameTestHelper h) {
        wall(h, 3, ImpactReactions.WALL, true);
    }

    private static void wall(GameTestHelper h, int height, ImpactReactions expected, boolean walking) {
        if (!BodyManager.nm().staticImpactsSupported) {
            h.succeed();
            return;
        }
        var target = onFloor(h);
        // A walking rig follows vanilla movement after each solve. Start it within
        // one step of the wall to model a strong lateral collision during a stride.
        if (walking) target.setPos(target.getX() + .7, target.getY(), target.getZ());
        for (int y = 1; y <= height; y++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(4, y, z), Blocks.STONE);
        h.runAfterDelay(2, () -> {
            var host = BodyManager.ensure(target, h.getLevel());
            host.react();
            host.body.startWalking();
            if (walking) {
                host.locomotion = host.walking = true;
                host.body.walkForward(0, 1, 1.5);
            }
            host.body.kick(new double[]{18, 0, 0});
            h.succeedWhen(() -> {
                h.assertTrue(BodyManager.hasBody(target) && BodyManager.ensure(target, h.getLevel()) == host,
                        "host released before physical wall contact");
                h.assertTrue(host.impacts.current() == expected,
                        "expected " + expected + " after terrain collision, got " + host.impacts.current());
                h.assertTrue(host.body.finite(), "non-finite reaction");
            });
        });
    }

    @GameTest(template = "empty5x5", batch = "impact_contacts", timeoutTicks = 30)
    public static void aTrackedWalkerOnlyStumblesForADirectSprint(GameTestHelper h) {
        var target = onFloor(h);
        h.runAfterDelay(2, () -> {
            var host = BodyManager.ensure(target, h.getLevel());
            host.react();
            host.body.startWalking();
            host.locomotion = host.walking = true;
            var player = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
            player.setPos(target.getX() - .58, target.getY(), target.getZ());
            var box = player.getBoundingBox();
            var centre = box.getCenter();
            double[] mover = {centre.x, centre.y, centre.z, box.getXsize() / 2, box.getYsize() / 2,
                    box.getZsize() / 2, 0, 0, 5.6};
            var players = List.of(mover);
            host.impacts.bump(host, players);
            h.assertTrue(host.locomotion, "passing alongside interrupted walking");
            mover[8] = 0;
            mover[6] = 4.32;
            host.impacts.bump(host, players);
            h.assertTrue(host.locomotion, "normal walking speed triggered a stumble");
            mover[6] = 5.6;
            host.lastFeet = target.position().add(-.1, 0, 0);
            host.impacts.bump(host, players);
            h.assertTrue(host.locomotion, "moving in the same direction triggered a stumble");
            host.lastFeet = target.position();
            target.swinging = true;
            host.impacts.bump(host, players);
            h.assertTrue(host.locomotion, "an attack was interrupted");
            target.swinging = false;
            host.impacts.bump(host, players);
            h.assertTrue(!host.locomotion && host.impacts.current() == ImpactReactions.STUMBLE,
                    "direct sprint missed a physically tracked walker");
            h.succeed();
        });
    }

    @GameTest(template = "empty5x5", batch = "impact_contacts", timeoutTicks = 30)
    public static void aNewReactionTakesOverFromAStumble(GameTestHelper h) {
        var target = onFloor(h);
        h.runAfterDelay(2, () -> {
            var host = BodyManager.ensure(target, h.getLevel());
            host.react();
            host.body.shove(null, new double[]{18, 0, 0}, null);
            host.impacts.bump(host, 2);
            h.assertFalse(host.impacts.active(), "a brush started a stumble");
            host.impacts.bump(host, 5);
            h.assertTrue(host.impacts.current() == ImpactReactions.STUMBLE, "hard bump failed to start");
            host.react();
            h.assertFalse(host.impacts.active(), "a new reaction kept the old arms");
            host.impacts.bump(host, 5);
            h.assertFalse(host.impacts.active(), "contact retriggered immediately");
            h.succeed();
        });
    }
}
