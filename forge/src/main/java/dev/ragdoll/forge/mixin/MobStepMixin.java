package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MoveControl.class)
abstract class MobStepMixin {
    @Accessor("mob") protected abstract Mob activeragdoll$mob();
    @Accessor("wantedX") protected abstract double activeragdoll$wantedX();
    @Accessor("wantedY") protected abstract double activeragdoll$wantedY();
    @Accessor("wantedZ") protected abstract double activeragdoll$wantedZ();

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Mob;blockPosition()Lnet/minecraft/core/BlockPos;"))
    private void activeragdoll$paceStairSteps(CallbackInfo ci) {
        activeragdoll$mob().setSpeed(activeragdoll$mob().getSpeed() * BodyManager.stairPace(activeragdoll$mob(), activeragdoll$wantedX(), activeragdoll$wantedZ()));
    }

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/control/JumpControl;jump()V"), cancellable = true)
    private void activeragdoll$walkOntoLowStep(CallbackInfo ci) {
        if (BodyManager.walkInsteadOfJump(activeragdoll$mob(), activeragdoll$wantedX(), activeragdoll$wantedY(), activeragdoll$wantedZ())) ci.cancel();
    }
}
