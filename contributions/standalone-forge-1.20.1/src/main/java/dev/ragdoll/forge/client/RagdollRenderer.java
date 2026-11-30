package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

public class RagdollRenderer extends EntityRenderer<RagdollEntity> {
   private static final ResourceLocation TEXTURE = new ResourceLocation("textures/entity/zombie/zombie.png");
   private static final ResourceLocation SKELETON_TEXTURE = new ResourceLocation("textures/entity/skeleton/skeleton.png");

   public RagdollRenderer(Context ctx) {
      super(ctx);
      this.shadowRadius = 0.4F;
   }

   public void render(RagdollEntity entity, float yaw, float tickDelta, PoseStack poseStack, MultiBufferSource buffers, int light) {
      if (entity.hasState()) {
         ResourceLocation texture = getTextureLocation(entity);
         PoseRenderer.draw(entity, entity, tickDelta, entity.skeletonSkin(), poseStack,
            buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), light, OverlayTexture.NO_OVERLAY);
         EquipmentRenderer.draw(entity, entity, tickDelta, poseStack, buffers, light);
         PoseRenderer.drawArrows(entity, entity, tickDelta, poseStack, buffers, light);
         super.render(entity, yaw, tickDelta, poseStack, buffers, light);
      }
   }

   public boolean shouldRender(RagdollEntity entity, Frustum frustum, double x, double y, double z) {
      return entity.hasState() && entity.shouldRender(x, y, z) && frustum.isVisible(entity.getBoundingBox().inflate(0.5));
   }

   public ResourceLocation getTextureLocation(RagdollEntity entity) {
      ResourceLocation texture = entity.skinTexture();
      if (texture != null) return texture;
      return entity.skeletonSkin() ? SKELETON_TEXTURE : TEXTURE;
   }
}
