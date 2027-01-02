package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.Duels;
import dev.ragdoll.forge.compat.HundredYearsWar;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity", remap = false)
abstract class SoldierTargetMixin {
    // HYW has an independent leap on incoming damage and a retreat goal between attacks.
    @Inject(method = "shouldTryDodge", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void activeragdoll$meetBlade(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        Mob soldier=(Mob)(Object)this;
        if (source.getDirectEntity() instanceof LivingEntity attacker && source.getEntity()==attacker
                && Duels.closeMelee(soldier,attacker)) cir.setReturnValue(false);
    }

    @Inject(method = "shouldRetreatFromTarget", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void activeragdoll$holdLine(CallbackInfoReturnable<Boolean> cir) {
        Mob soldier=(Mob)(Object)this;
        if (Duels.closeMelee(soldier,HundredYearsWar.target(soldier))) cir.setReturnValue(false);
    }

    @Inject(method = "setHywTarget", at = @At("RETURN"), remap = false, require = 0)
    private void rememberAimTarget(LivingEntity target, CallbackInfo ci) {
        Mob soldier = (Mob)(Object)this;
        if (!soldier.level().isClientSide && target != null && HundredYearsWar.holdingGun(soldier))
            HundredYearsWar.rememberTarget(soldier, target);
    }
}
