package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Entity.class})
abstract class HostFallMixin {
   @Inject(
      method = {"move"},
      at = {@At("HEAD")}
   )
   private void activeragdoll$startBeforeFallMovement(MoverType type, Vec3 movement, CallbackInfo ci) {
      if (movement.y <= -0.16 && type == MoverType.SELF) {
         Entity var5 = (Entity)(Object)this;
         if (var5 instanceof net.minecraft.world.entity.Mob mob && BodyManager.isHost(mob)) {
            BodyManager.beforeFallMove(mob, movement.y);
         }
      }
   }
}
