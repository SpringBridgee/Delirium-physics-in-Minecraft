package dev.ragdoll.forge.mixin.client;

import dev.ragdoll.forge.client.ClientBodies;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractArrow.class)
abstract class ArrowPredictionMixin {
    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$deferBodyHit(Entity target, CallbackInfoReturnable<Boolean> cir) {
        // The server sweeps the physical parts. Predicting a hit on the old box makes vanilla
        // call hurt() on the client, where it returns false and reverses the arrow.
        if (((AbstractArrow) (Object) this).level().isClientSide
                && (target instanceof RagdollEntity || target instanceof dev.ragdoll.forge.entity.CowBodyEntity
                || dev.ragdoll.forge.entity.CowBodyEntity.attached(target) != null
                || ClientBodies.get(target.getId()) != null || BodyManager.isAnimatedHost(target))) {
            cir.setReturnValue(false);
        }
    }
}
