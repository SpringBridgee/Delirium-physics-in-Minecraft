package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.compat.CombatStrike;
import dev.ragdoll.forge.compat.HundredYearsWar;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** HYW aims its collision box at each candidate separately, even for a zero-angle stab. */
@Pseudo
@Mixin(targets = "ydmsama.hundred_years_war.main.utils.BetterCombatCompatBridge", remap = false)
abstract class SoldierThrustMixin {
    @Inject(method = "getInitialTargets", at = @At("RETURN"), cancellable = true, require = 0)
    private static void activeragdoll$aimOnce(LivingEntity attacker, Entity focus, double reach,
                                              CallbackInfoReturnable<List<Entity>> cir) {
        if (!(attacker instanceof Mob soldier) || soldier.level().isClientSide
                || CombatStrike.current(soldier) != CombatStrike.SPEAR_THRUST) return;
        // Intersect the existing hostility/visibility candidates with the single aimed target.
        // Keep HYW's range, obstacle and hitbox checks, before it calculates sweeping penalties.
        cir.setReturnValue(focus != null && cir.getReturnValue().contains(focus)
                && HundredYearsWar.inThrustLine(soldier, focus) ? List.of(focus) : List.of());
    }
}
