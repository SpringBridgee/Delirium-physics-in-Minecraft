package dev.ragdoll.forge.body;

import dev.ragdoll.forge.test.RagdollGameTests;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class HostLifecycleGameTests {
    private HostLifecycleGameTests() {}

    @GameTest(template = "empty5x5", batch = "host_resume")
    public static void malformedSuspendedPoseFallsBackOnce(GameTestHelper h) {
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setBaby(false);
        var broken = new CompoundTag();
        broken.putDouble("X", 2);
        mob.getPersistentData().put(SuspendedPose.KEY, broken);
        var host = BodyManager.ensure(mob, h.getLevel());
        h.assertTrue(host != null && host.body.finite(), "missing fields did not recover to a fresh body");
        h.assertTrue(!mob.getPersistentData().contains(SuspendedPose.KEY), "bad snapshot would be retried");
        h.assertTrue(BodyManager.ensure(mob, h.getLevel()) == host, "fallback allocated a second body");
        mob.discard();
        h.succeed();
    }

    @GameTest(template = "empty5x5", batch = "host_resume")
    public static void invalidSuspendedRotationKeepsLimbLoss(GameTestHelper h) {
        var source = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 2));
        source.setBaby(false);
        var host = BodyManager.ensure(source, h.getLevel());
        SuspendedPose.save(host);
        var saved = source.getPersistentData().getCompound(SuspendedPose.KEY).copy();
        var parts = saved.getList("Parts", Tag.TAG_DOUBLE);
        h.assertTrue(parts.size() == host.body.bodyStateLength(), "saved incompatible snapshot");
        for (int i = 3; i < 7; i++) parts.set(i, DoubleTag.valueOf(0));
        source.discard();
        var target = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(3, 1, 2));
        target.setBaby(false);
        target.getPersistentData().put(SuspendedPose.KEY, saved);
        int mask = (1 << Skeleton.R_UARM) | (1 << Skeleton.R_LARM);
        target.getPersistentData().putInt(Dismemberment.KEY, mask);
        var restored = BodyManager.ensure(target, h.getLevel());
        h.assertTrue(restored != null && restored.body.finite(), "invalid quaternion reached the native rig");
        h.assertTrue(restored.body.severedMask() == mask, "snapshot fallback healed a severed arm");
        h.assertTrue(!target.getPersistentData().contains(SuspendedPose.KEY), "corrupt pose survived fallback");
        target.discard();
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "grip_expiry")
    public static void elbowGrazeAfterUnloadingDoesNotReviveExpiredGripFailure(GameTestHelper h) throws Exception {
        for (boolean left : new boolean[]{false, true}) {
            Mob mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(left ? 3 : 1, 1, 2));
            mob.setLeftHanded(left);
            mob.setItemInHand(InteractionHand.MAIN_HAND, RagdollGameTests.testGun("ak47"));
            var body = BodyManager.ensure(mob, h.getLevel()).body;
            int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
            LimbInjuries.hit(mob, part, .5f, -11.0 / 16);
            h.assertTrue(LimbInjuries.blocksHandUse(mob, InteractionHand.MAIN_HAND), "wrist hit did not break grip");
            // Simulate an injury expiring outside the active range, with no intervening update.
            mob.getPersistentData().putLong(left ? "RagdollLeftArmUntil" : "RagdollRightArmUntil",
                    h.getLevel().getGameTime() - 1);
            LimbInjuries.hit(mob, part, .5f, -7.0 / 16);
            h.assertTrue(!LimbInjuries.blocksHandUse(mob, InteractionHand.MAIN_HAND), "revived an expired grip failure");
            LimbInjuries.update(mob, body);
            h.assertTrue(HumanoidGun.holding(mob), "elbow graze disarmed a recovered hand");
            mob.discard();
        }
        h.succeed();
    }
}
