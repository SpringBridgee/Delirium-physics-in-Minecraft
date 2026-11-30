package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.IronGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.At.Shift;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({IronGolem.class})
abstract class IronGolemAttackMixin {
   @Inject(
      method = {"doHurtTarget"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
         shift = Shift.AFTER
      )}
   )
   private void activeragdoll$transferLaunch(Entity target, CallbackInfoReturnable<Boolean> cir) {
      BodyManager.golemLaunch(target);
   }
}
