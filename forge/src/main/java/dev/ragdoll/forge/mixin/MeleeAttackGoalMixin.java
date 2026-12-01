package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MeleeAttackGoal.class)
abstract class MeleeAttackGoalMixin {
    @Shadow @Final protected PathfinderMob mob;
    @Shadow protected abstract double getAttackReachSqr(LivingEntity target);

    @Redirect(method = "canUse", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/goal/MeleeAttackGoal;getAttackReachSqr(Lnet/minecraft/world/entity/LivingEntity;)D"))
    private double activeragdoll$reachWithoutPath(MeleeAttackGoal goal, LivingEntity target) {
        double reach = getAttackReachSqr(target);
        if (!BodyManager.hasPhysicalBody(target)) return reach;
        return BodyManager.withinMeleeReach(mob, target, reach, mob.distanceToSqr(target)) ? Double.POSITIVE_INFINITY : -1;
    }

    @ModifyVariable(method = "checkAndPerformAttack", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double activeragdoll$measurePhysicalReach(double distance, LivingEntity target, double originalDistance) {
        if (!BodyManager.hasPhysicalBody(target)) return distance;
        return BodyManager.withinMeleeReach(mob, target, getAttackReachSqr(target), distance) ? 0 : Double.POSITIVE_INFINITY;
    }
}
