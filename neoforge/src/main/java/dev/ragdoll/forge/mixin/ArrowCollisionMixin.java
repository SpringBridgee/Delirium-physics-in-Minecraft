package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

@Mixin(AbstractArrow.class)
abstract class ArrowCollisionMixin {
    @Redirect(method = "findHitEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Lnet/minecraft/world/phys/EntityHitResult;"))
    private EntityHitResult activeragdoll$findHit(Level level, Entity entity, Vec3 from, Vec3 to, AABB area,
                                                 Predicate<Entity> canHit) {
        if (level.isClientSide) return ProjectileUtil.getEntityHitResult(level, entity, from, to, area, canHit);

        EntityHitResult closest = ProjectileUtil.getEntityHitResult(level, entity, from, to, area,
                candidate -> canHit.test(candidate) && !BodyManager.hasProjectileBody(candidate));
        // The vanilla entity result stores its position, rather than where the arrow enters its box.
        double distance = closest == null ? Double.POSITIVE_INFINITY : closest.getEntity().getBoundingBox()
                .inflate(0.3f).clip(from, to).map(from::distanceToSqr).orElse(from.distanceToSqr(closest.getLocation()));
        for (Entity target : BodyManager.projectileBodies((AbstractArrow) entity, from, to)) {
            if (!(target instanceof RagdollEntity) && !canHit.test(target)) continue;
            var hit = BodyManager.projectileContact(target, from, to);
            if (hit == null) continue;
            double at = from.distanceToSqr(hit.position());
            if (at < distance) {
                closest = new EntityHitResult(target, hit.position());
                distance = at;
            }
        }
        return closest;
    }

    // Punch adds a second, fixed vertical push after LivingEntity.hurt has already returned.
    @Redirect(method = "doKnockback", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;push(DDD)V"))
    private void activeragdoll$groundPunch(LivingEntity victim, double x, double y, double z) {
        victim.push(x, BodyManager.groundedArrowHit(victim, (AbstractArrow)(Object)this) ? 0 : y, z);
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true)
    private void activeragdoll$hitCorpse(EntityHitResult hit, CallbackInfo ci) {
        if (!(hit.getEntity() instanceof RagdollEntity ragdoll) || ragdoll.level().isClientSide) return;
        AbstractArrow arrow = (AbstractArrow) (Object) this;
        BodyManager.hitCorpseWithArrow(ragdoll, arrow);
        ragdoll.level().playSound(null, hit.getLocation().x, hit.getLocation().y, hit.getLocation().z,
                SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 1.0f, 1.1f);
        arrow.discard();
        ci.cancel();
    }
}
