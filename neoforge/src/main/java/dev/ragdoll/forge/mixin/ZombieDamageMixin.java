package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.TerminalInjury;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class ZombieDamageMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$hoofDrive(net.minecraft.world.phys.Vec3 input, CallbackInfo ci) {
        if ((Object) this instanceof net.minecraft.world.entity.animal.Cow cow && !cow.level().isClientSide) {
            var body = dev.ragdoll.forge.entity.CowBodyEntity.attached(cow);
            if (body != null) {
                body.drive(input);
                ci.cancel();
            }
        }
    }

    @Inject(method = "startUsingItem", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$requireGrip(net.minecraft.world.InteractionHand hand, CallbackInfo ci) {
        if ((Object)this instanceof Mob mob && dev.ragdoll.forge.body.LimbInjuries.blocksHandUse(mob, hand)) ci.cancel();
    }

    @Inject(method = "isBlocking", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$requireShieldGrip(CallbackInfoReturnable<Boolean> cir) {
        if ((Object)this instanceof Mob mob && mob.isUsingItem()
                && dev.ragdoll.forge.body.LimbInjuries.blocksHandUse(mob, mob.getUsedItemHand())) cir.setReturnValue(false);
    }

    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$checkPhysicalHead(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob && mob.level() instanceof ServerLevel level
                && !mob.noPhysics && !mob.isSleeping()) {
            Boolean suffocating = BodyManager.physicalSuffocation(mob, level);
            if (suffocating != null) cir.setReturnValue(suffocating);
        }
    }

    @Unique private float activeragdoll$beforeHealth;

    @Inject(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void activeragdoll$measureHealth(DamageSource source, float amount, CallbackInfo ci) {
        activeragdoll$beforeHealth = ((LivingEntity) (Object) this).getHealth();
    }

    @Inject(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V", shift = At.Shift.AFTER))
    private void activeragdoll$reactToHealthDamage(DamageSource source, float amount, CallbackInfo ci) {
        if ((Object) this instanceof Mob mob && BodyManager.isHost(mob)) {
            TerminalInjury.hit(mob, source, activeragdoll$beforeHealth - mob.getHealth());
            BodyManager.damageApplied(mob, source, amount);
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"))
    private void activeragdoll$revived(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && (Object) this instanceof Mob mob && !mob.level().isClientSide)
            TerminalInjury.clear(mob);
    }

    @Redirect(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;knockback(DDD)V"))
    private void activeragdoll$groundArrowKnockback(LivingEntity victim, double strength, double x, double z,
                                                    DamageSource source, float amount) {
        boolean grounded = BodyManager.groundedArrowHit(victim, source.getDirectEntity());
        double initialY = victim.getDeltaMovement().y;
        victim.knockback(strength, x, z);
        // Preserve resistance, Forge knockback hooks, horizontal recoil and any pre-existing jump.
        if (grounded && victim.getDeltaMovement().y > initialY) {
            var velocity = victim.getDeltaMovement();
            victim.setDeltaMovement(velocity.x, initialY, velocity.z);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void activeragdoll$finishArrowDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Mob mob && !mob.level().isClientSide) BodyManager.finishArrowDamage(mob, source);
    }
}
