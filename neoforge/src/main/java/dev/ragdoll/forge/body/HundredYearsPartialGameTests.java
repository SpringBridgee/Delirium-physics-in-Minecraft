package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.forge.test.RagdollGameTests;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

/** Exercise the real HYW equipment and target APIs without linking either optional mod at startup. */
@GameTestHolder("activeragdoll_hyw")
@PrefixGameTestTemplate(false)
public final class HundredYearsPartialGameTests {
    @GameTest(template = "walkway", timeoutTicks = 80, batch = "hyw_partial_aim")
    public static void mercenaryAimsWithPartialPhysics(GameTestHelper h) throws ReflectiveOperationException {
        Mob mob = soldier(h, "tacz_mercenary", false);
        mob.setItemSlot(EquipmentSlot.MAINHAND, RagdollGameTests.testGun("ak47"));
        h.assertTrue(HundredYearsWar.holdingGun(mob), "HYW did not recognize the rifle");
        var target = opponent(h, mob, 12);
        int[] held = {0};
        h.startSequence().thenWaitUntil(() -> {
            var body = BodyManager.usesPhysicalWalking(mob) ? BodyManager.ensure(mob, h.getLevel()).body : null;
            boolean aiming = body != null && body.partialActive() && body.showingHumanoidGun()
                    && mob.onGround() && mob.getNavigation().isDone() && HundredYearsWar.target(mob) == target;
            held[0] = aiming ? held[0] + 1 : 0;
            h.assertTrue(held[0] >= 4, "mercenary did not sustain a grounded partial rifle pose");
        }).thenSucceed();
    }

    @GameTest(template = "walkway", timeoutTicks = 120, batch = "hyw_partial_pursuit")
    public static void spearmanPursuesWithPartialPhysics(GameTestHelper h) throws ReflectiveOperationException {
        Mob mob = spearman(h, true);
        var target = opponent(h, mob, 12);
        double start = mob.getZ();
        var end = new BlockPos(4, 1, 11);
        h.walkTo(mob, end, 1);
        // HYW may cancel a path when it first acquires its target.
        h.onEachTick(() -> {
            if (mob.tickCount % 10 == 0 && mob.getNavigation().isDone() && mob.distanceToSqr(target) > 5.2 * 5.2) {
                var goal = h.absolutePos(end);
                mob.getNavigation().moveTo(goal.getX() + .5, goal.getY(), goal.getZ() + .5, 1);
            }
        });
        int[] strides = {0};
        h.startSequence().thenWaitUntil(() -> {
            // Stay outside pike reach so the melee stance cannot satisfy the pursuit test.
            boolean walking = mob.distanceToSqr(target) > 5.2 * 5.2 && HundredYearsWar.target(mob) == target
                    && BodyManager.usesPhysicalWalking(mob) && HostEnvironment.walkablePath(mob)
                    && BodyManager.ensure(mob, h.getLevel()).body.partialActive();
            strides[0] = walking ? strides[0] + 1 : 0;
            h.assertTrue(strides[0] >= 4 && mob.getZ() - start > .5,
                    "no sustained partial pursuit before melee range, progress " + (mob.getZ() - start));
        }).thenSucceed();
    }

    @GameTest(template = "walkway", timeoutTicks = 80, batch = "hyw_partial_melee")
    public static void hitReleasesPartialMeleeStance(GameTestHelper h) throws ReflectiveOperationException {
        Mob mob = spearman(h, false);
        var opponent = opponent(h, mob, 5);
        // A stationary melee unit is already tracked when a player approaches.
        var host = BodyManager.ensure(mob, h.getLevel());
        h.assertTrue(host != null, "spearman did not get a physical body");
        host.body.startWalking();
        host.locomotion = true;
        int[] held = {0};
        h.startSequence().thenWaitUntil(() -> {
            boolean ready = host.combatPoseAllowed() && host.body.partialActive() && mob.getNavigation().isDone()
                    && HundredYearsWar.target(mob) == opponent && mob.distanceToSqr(opponent) < 5.2 * 5.2;
            held[0] = ready ? held[0] + 1 : 0;
            h.assertTrue(held[0] >= 4, "spearman did not sustain a partial melee stance");
        }).thenExecute(() -> {
            float hp = mob.getHealth();
            h.assertTrue(mob.hurt(h.getLevel().damageSources().mobAttack(opponent), 4) && mob.getHealth() < hp,
                    "spearman did not take the melee hit");
        }).thenExecuteAfter(1, () -> {
            h.assertTrue(mob.isAlive() && BodyManager.hasBody(mob) && BodyManager.ensure(mob, h.getLevel()) == host,
                    "impact dropped or replaced the rig");
            h.assertTrue(!host.body.partialActive() && host.body.finite() && host.body.lastHit != null,
                    "the next physics step did not yield to the full-body hit reaction");
        }).thenSucceed();
    }

    private static Mob soldier(GameTestHelper h, String id, boolean moving) {
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", id));
        h.assertTrue(type != null && type != EntityType.PIG, "missing HYW soldier " + id);
        for (int x = 0; x < 9; x++) for (int z = 0; z <= 12; z++) {
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        var mob = (Mob) h.spawn(type, new BlockPos(4, 1, 2));
        h.assertTrue(HundredYearsWar.profile(mob) != null, "missing HYW humanoid profile for " + id);
        mob.removeFreeWill();
        mob.setNoAi(!moving);
        mob.setOnGround(true);
        mob.setYRot(0);
        mob.setYHeadRot(0);
        mob.setYBodyRot(0);
        return mob;
    }

    private static Mob spearman(GameTestHelper h, boolean moving) throws ReflectiveOperationException {
        Mob mob = soldier(h, "spear_man", moving);
        mob.getClass().getMethod("setEquipment", int.class).invoke(mob, 1);
        h.assertTrue(DuelWeapon.of(mob.getMainHandItem().getItem()).longGrip, "spearman has no polearm");
        return mob;
    }

    private static Mob opponent(GameTestHelper h, Mob soldier, int z) throws ReflectiveOperationException {
        var target = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(4, 1, z));
        target.setBaby(false);
        target.setYRot(180);
        soldier.getClass().getMethod("setHywTarget", LivingEntity.class).invoke(soldier, target);
        soldier.getClass().getMethod("setForceAttackTarget", boolean.class).invoke(soldier, true);
        h.assertTrue(HundredYearsWar.target(soldier) == target, "HYW rejected the target");
        return target;
    }
}
