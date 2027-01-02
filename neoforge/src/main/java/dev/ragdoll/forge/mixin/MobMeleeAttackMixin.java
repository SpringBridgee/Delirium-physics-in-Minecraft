package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Duels;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
abstract class MobMeleeAttackMixin {
    @Shadow protected abstract AABB getAttackBoundingBox();

    @Inject(method = "isWithinMeleeAttackRange", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$brainMeleeReach(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
        Mob attacker = (Mob) (Object) this;
        if (!attacker.level().isClientSide && BodyManager.hasPhysicalBody(target)) {
            cir.setReturnValue(BodyManager.withinMeleeReach(attacker, target, getAttackBoundingBox()));
        }
    }

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$requireUsableArm(Entity target, CallbackInfoReturnable<Boolean> cir) {
        Mob mob = (Mob) (Object) this;
        if (BodyManager.isRecoveringFromHit(mob) || dev.ragdoll.forge.body.LimbInjuries.blocksMelee(mob)
                || Duels.request(mob, target)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "doHurtTarget", at = @At("RETURN"))
    private void activeragdoll$playPhysicalStrike(Entity target, CallbackInfoReturnable<Boolean> cir) {
        Mob mob = (Mob)(Object)this;
        if (cir.getReturnValueZ() && !Duels.applying(mob,target)) BodyManager.meleeAttack(mob, target);
    }
}
