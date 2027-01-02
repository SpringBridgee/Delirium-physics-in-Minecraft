package dev.ragdoll.forge.mixin.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.client.AnimatedPose;
import dev.ragdoll.forge.body.HostTypes;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.client.BladePose;
import dev.ragdoll.forge.client.ClientBodies;
import dev.ragdoll.forge.client.CombatPose;
import dev.ragdoll.forge.client.CombatTransition;
import dev.ragdoll.forge.client.BetterCombatAnimation;
import dev.ragdoll.forge.client.EquipmentRenderer;
import dev.ragdoll.forge.client.PoseRenderer;
import dev.ragdoll.forge.client.RagdollModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Living entities that have a server-side physics body are drawn from that body. */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void activeragdoll$renderBody(LivingEntity entity, float yaw, float partialTick, PoseStack poseStack,
                                          MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (entity.getPersistentData().getBoolean("RagdollCorpseCreated")) {
            ci.cancel();
            return;
        }
        if (entity.getType() == net.minecraft.world.entity.EntityType.COW) {
            var body = dev.ragdoll.forge.entity.CowBodyEntity.forCow(entity);
            if (body == null || entity.isInvisible()) return;
            @SuppressWarnings("unchecked")
            var renderer = (LivingEntityRenderer<LivingEntity, ?>) (Object) this;
            dev.ragdoll.forge.client.CowBodyRenderer.draw(entity, body.pose(partialTick), partialTick, poseStack,
                    buffers, renderer.getTextureLocation(entity), light, BloodOptions.hurtRedTint()
                            ? LivingEntityRenderer.getOverlayCoords(entity, 0) : OverlayTexture.NO_OVERLAY);
            ci.cancel();
            return;
        }
        ClientBodies.Pose tracked = ClientBodies.get(entity.getId());
        boolean experimental = BodyManager.animatedLocomotion();
        boolean animated = tracked == null && BodyManager.isAnimatedHost(entity);
        if (tracked == null && !animated) return;
        ci.cancel();
        if (entity.isInvisible()) return;
        PoseSource physical = animated ? AnimatedPose.base(entity, partialTick)
                : PoseSource.sized(tracked, HostTypes.size(entity));
        boolean blendBase = experimental && dev.ragdoll.forge.CompatOptions.smoothTransitions();
        if (blendBase) physical = AnimatedPose.transition(entity, physical, !animated, partialTick);
        PoseSource attack = BetterCombatAnimation.sample(physical, tracked, entity, partialTick);
        PoseSource pose = attack != null ? attack : animated ? physical
                : CombatPose.apply(physical, tracked, entity, partialTick);
        if (experimental && !blendBase) pose = AnimatedPose.transition(entity, pose, !animated, partialTick);
        PoseSource finalPose = BladePose.apply(entity, pose, partialTick);
        pose = CombatTransition.apply(entity, tracked, physical, pose, finalPose, partialTick);
        @SuppressWarnings("unchecked")
        LivingEntityRenderer<LivingEntity, ?> self = (LivingEntityRenderer<LivingEntity, ?>) (Object) this;
        ResourceLocation texture = self.getTextureLocation(entity);
        int overlay = BloodOptions.hurtRedTint()
                ? LivingEntityRenderer.getOverlayCoords(entity, 0.0f)
                : OverlayTexture.NO_OVERLAY;
        PoseRenderer.draw(pose, entity, partialTick, RagdollModel.slim(entity), poseStack, buffers, texture, light, overlay);
        EquipmentRenderer.draw(pose, entity, partialTick, poseStack, buffers, light);
        dev.ragdoll.forge.client.BodyBlood.draw(pose,entity,partialTick,poseStack,buffers,light);
        PoseRenderer.drawArrows(pose, entity, partialTick, poseStack, buffers, light);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("TAIL"))
    private void activeragdoll$cowStains(LivingEntity entity, float yaw, float partial, PoseStack stack,
                                         MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (entity.getType() == net.minecraft.world.entity.EntityType.COW && entity instanceof net.minecraft.world.entity.animal.Cow cow
                && BodyManager.animatedLocomotion() && dev.ragdoll.forge.entity.CowBodyEntity.forCow(entity) == null)
            dev.ragdoll.forge.client.BodyBlood.drawAnimatedCow(cow, partial, stack, buffers, light);
    }

    @Inject(method = "getOverlayCoords(Lnet/minecraft/world/entity/LivingEntity;F)I", at = @At("HEAD"), cancellable = true)
    private static void activeragdoll$suppressHostHurtTint(LivingEntity entity, float whiteOverlay,
                                                           CallbackInfoReturnable<Integer> cir) {
        if (!BloodOptions.hurtRedTint() && BodyManager.isHost(entity)) {
            cir.setReturnValue(OverlayTexture.pack(OverlayTexture.u(whiteOverlay), OverlayTexture.v(false)));
        }
    }
}
