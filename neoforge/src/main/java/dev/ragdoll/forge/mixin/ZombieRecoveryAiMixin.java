package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class ZombieRecoveryAiMixin {
    @Inject(method = "serverAiStep", at = @At("RETURN"))
    private void activeragdoll$duelFootwork(CallbackInfo ci) {
        dev.ragdoll.forge.body.Duels.steer((Mob)(Object)this);
    }

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$pausePursuitWhileRecovering(CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && BodyManager.isHost(mob) && BodyManager.pauseAi(mob)) ci.cancel();
    }
}
