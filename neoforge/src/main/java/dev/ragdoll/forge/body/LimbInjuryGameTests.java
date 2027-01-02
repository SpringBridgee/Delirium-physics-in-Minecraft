package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class LimbInjuryGameTests {
    @GameTest(template = "empty5x5", batch = "limb_injury")
    public static void togglingInjuriesKeepsTheOriginalGripExpiry(GameTestHelper h) {
        var option = AnimationOptions.LIMB_INJURIES;
        boolean previous = option.get();
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setBaby(false);
        mob.setLeftHanded(false);
        try {
            option.set(true);
            var body = BodyManager.ensure(mob, h.getLevel()).body;
            LimbInjuries.hit(mob, Skeleton.R_UARM, mob.getMaxHealth());
            LimbInjuries.update(mob, body);
            var right = mob.getMainArm() == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            // After the severe phase the failed grip still lasts until the wound heals.
            long expiry = h.getLevel().getGameTime() + 200;
            var data = mob.getPersistentData();
            data.putLong("RagdollRightArmUntil", expiry);
            option.set(false);
            h.assertFalse(LimbInjuries.update(mob, body), "disabled injury still owns the host");
            h.assertFalse(LimbInjuries.blocksHandUse(mob, right), "disabled grip stayed blocked");
            option.set(true);
            h.assertTrue(LimbInjuries.update(mob, body), "unexpired wound did not resume");
            h.assertTrue(LimbInjuries.blocksHandUse(mob, right), "toggling healed the wrist");
            h.assertTrue(data.getLong("RagdollRightArmUntil") == expiry, "toggling extended the injury");
            data.remove("RagdollRightArmUntil");
            h.assertFalse(LimbInjuries.update(mob, body), "healed wound stayed active");
            h.assertFalse(LimbInjuries.blocksHandUse(mob, right), "healed grip stayed blocked");
        } finally {
            option.set(previous);
            mob.discard();
        }
        h.succeed();
    }
}
