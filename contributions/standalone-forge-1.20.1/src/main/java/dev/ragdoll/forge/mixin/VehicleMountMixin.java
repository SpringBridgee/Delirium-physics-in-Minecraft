package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Entity.class})
abstract class VehicleMountMixin {
   @Inject(
      method = {"startRiding(Lnet/minecraft/world/entity/Entity;Z)Z"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void activeragdoll$keepVehicleImpactsOnFoot(Entity vehicle, boolean force, CallbackInfoReturnable<Boolean> cir) {
      if (!force && BodyManager.blocksVehicleMount((Entity)(Object)this, vehicle)) {
         cir.setReturnValue(false);
      }
   }
}
