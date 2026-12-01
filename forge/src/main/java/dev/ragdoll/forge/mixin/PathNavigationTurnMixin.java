package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PathNavigation.class)
abstract class PathNavigationTurnMixin {
    @Shadow @Final protected Mob mob;
    @Shadow protected int tick;
    @Shadow protected int lastStuckCheck;
    @Shadow protected Vec3 lastStuckCheckPos;
    @Shadow protected long lastTimeoutCheck;

    @Invoker("resetStuckTimeout")
    protected abstract void activeragdoll$resetStuckTimeout();

    @Inject(method = "doStuckDetection", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$waitForPhysicalTurn(Vec3 feet, CallbackInfo ci) {
        if (mob.level().isClientSide || !BodyManager.steppingThroughNavigationTurn(mob)) return;
        // The feet deliberately make little progress down the route until the pelvis has turned.
        activeragdoll$resetStuckTimeout();
        lastTimeoutCheck = mob.level().getGameTime();
        lastStuckCheck = tick;
        lastStuckCheckPos = feet;
        ci.cancel();
    }
}
