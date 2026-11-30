package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Mob.class})
abstract class MobMeleeAttackMixin {
   @Inject(
      method = {"doHurtTarget"},
      at = {@At("RETURN")}
   )
   private void activeragdoll$playPhysicalStrike(Entity target, CallbackInfoReturnable<Boolean> cir) {
      if (cir.getReturnValueZ()) {
         BodyManager.meleeAttack((Mob)(Object)this, target);
      }
   }
}
