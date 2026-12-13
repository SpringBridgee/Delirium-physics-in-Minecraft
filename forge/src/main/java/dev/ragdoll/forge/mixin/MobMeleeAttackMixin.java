package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
abstract class MobMeleeAttackMixin {
    @Inject(method = "isWithinMeleeAttackRange", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$brainMeleeReach(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        Mob attacker = (Mob) (Object) this;
        if (!attacker.level().isClientSide && BodyManager.hasPhysicalBody(target)) {
            cir.setReturnValue(BodyManager.withinMeleeReach(attacker, target, attacker.getMeleeAttackRangeSqr(target),
                    attacker.getPerceivedTargetDistanceSquareForMeleeAttack(target)));
        }
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$requireUsableArm(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (dev.ragdoll.forge.body.LimbInjuries.blocksMelee((Mob)(Object)this)) cir.setReturnValue(false);
    }

    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void activeragdoll$playPhysicalStrike(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) BodyManager.meleeAttack((Mob) (Object) this, target);
    }
}
