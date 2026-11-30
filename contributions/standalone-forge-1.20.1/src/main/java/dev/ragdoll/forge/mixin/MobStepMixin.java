package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({MoveControl.class})
abstract class MobStepMixin {
   @Shadow(remap = false)
   @Final
   protected Mob f_24974_;
   @Shadow(remap = false)
   protected double f_24975_;
   @Shadow(remap = false)
   protected double f_24976_;
   @Shadow(remap = false)
   protected double f_24977_;

   @Inject(
      method = {"tick"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/Mob;blockPosition()Lnet/minecraft/core/BlockPos;"
      )}
   )
   private void activeragdoll$paceStairSteps(CallbackInfo ci) {
      if (BodyManager.walkingOnStairs(this.f_24974_)) {
         this.f_24974_.setSpeed(this.f_24974_.getSpeed() * 0.82F);
      }
   }

   @Inject(
      method = {"tick"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/ai/control/JumpControl;jump()V"
      )},
      cancellable = true
   )
   private void activeragdoll$walkOntoLowStep(CallbackInfo ci) {
      if (BodyManager.walkInsteadOfJump(this.f_24974_, this.f_24975_, this.f_24976_, this.f_24977_)) {
         ci.cancel();
      }
   }
}
