package dev.ragdoll.forge.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.forge.client.ClientBodies;
import dev.ragdoll.forge.client.EquipmentRenderer;
import dev.ragdoll.forge.client.PoseRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LivingEntityRenderer.class})
public abstract class LivingEntityRendererMixin {
   @Inject(
      method = {"render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void activeragdoll$renderBody(
      LivingEntity entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci
   ) {
      ClientBodies.Pose pose = ClientBodies.get(entity.getId());
      if (pose != null) {
         dev.ragdoll.entity.PoseSource runningPose = dev.ragdoll.forge.client.RunPose.apply(pose, entity, partialTick);
         dev.ragdoll.entity.PoseSource renderedPose = dev.ragdoll.forge.client.CombatPose.apply(runningPose, entity, partialTick);
         ci.cancel();
         if (!entity.isInvisible()) {
            LivingEntityRenderer<LivingEntity, ?> self = (LivingEntityRenderer<LivingEntity, ?>)(Object)this;
            ResourceLocation texture = self.getTextureLocation(entity);
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
            int overlay = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);
            PoseRenderer.draw(renderedPose, entity, partialTick, entity instanceof AbstractSkeleton, poseStack, vc, light, overlay);
            EquipmentRenderer.draw(renderedPose, entity, partialTick, poseStack, buffers, light);
            PoseRenderer.drawArrows(renderedPose, entity, partialTick, poseStack, buffers, light);
         }
      }
   }
}
