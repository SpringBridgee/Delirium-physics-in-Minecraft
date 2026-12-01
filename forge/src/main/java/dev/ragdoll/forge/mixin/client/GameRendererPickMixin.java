package dev.ragdoll.forge.mixin.client;

import dev.ragdoll.forge.client.MeleePicking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Predicate;

@Mixin(GameRenderer.class)
abstract class GameRendererPickMixin {
    @Redirect(method = "pick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"))
    private EntityHitResult activeragdoll$pickBody(Entity viewer, Vec3 from, Vec3 to, AABB area, Predicate<Entity> pickable,
                                                   double distanceSq, float partialTick) {
        if (viewer != Minecraft.getInstance().player) {
            return ProjectileUtil.getEntityHitResult(viewer, from, to, area, pickable, distanceSq);
        }
        return MeleePicking.pick(viewer, from, to, area, pickable, distanceSq, partialTick);
    }
}
