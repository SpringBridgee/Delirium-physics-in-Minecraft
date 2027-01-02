package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hundred Years War runs a separate attack cycle even when vanilla AI is paused. */
@Pseudo
@Mixin(targets = "ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity", remap = false)
abstract class SoldierCombatMixin {
    // Their handleAttackLogic cancels the cycle (including the damage tick) on false.
    @Inject(method = {"canExecuteCombatLogic", "performBaseMeleeDamage"}, at = @At("HEAD"),
            cancellable = true, require = 0)
    private void activeragdoll$waitUntilStanding(CallbackInfoReturnable<Boolean> cir) {
        if (BodyManager.isRecoveringFromHit((Mob) (Object) this)) cir.setReturnValue(false);
    }
}
