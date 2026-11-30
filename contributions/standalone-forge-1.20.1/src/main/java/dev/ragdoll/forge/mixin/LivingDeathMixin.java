package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LivingEntity.class})
abstract class LivingDeathMixin {
   @Inject(
      method = {"die"},
      at = {@At("TAIL")}
   )
   private void activeragdoll$becomeCorpse(DamageSource source, CallbackInfo ci) {
      LivingEntity self = (LivingEntity)(Object)this;
      if (!self.level().isClientSide && self.isDeadOrDying()) {
         RagdollForge.onDeath(self, source);
      }
   }
}
