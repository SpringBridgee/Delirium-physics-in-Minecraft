package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LivingEntity.class})
abstract class HostDamageMixin {
   @Inject(
      method = {"actuallyHurt"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V",
         shift = Shift.AFTER
      )}
   )
   private void activeragdoll$reactToHealthDamage(DamageSource source, float amount, CallbackInfo ci) {
      if ((Object)this instanceof LivingEntity living && living instanceof net.minecraft.world.entity.Mob mob && BodyManager.isHost(mob)) {
         BodyManager.damageApplied(mob, source, amount);
      }
   }
}
