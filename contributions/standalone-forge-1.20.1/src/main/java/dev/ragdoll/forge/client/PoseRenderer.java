package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

public final class PoseRenderer {
   private static final float[][] PIVOTS = new float[10][3];

   private PoseRenderer() {
   }

   public static void draw(PoseSource pose, Entity entity, float tickDelta, PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
      draw(pose, entity, tickDelta, false, poseStack, vc, light, overlay);
   }

   /** Draws a corpse using the matching vanilla skin layout. Skeletons have no 64x64 jacket layer. */
   public static void draw(PoseSource pose, Entity entity, float tickDelta, boolean skeleton,
                           PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
      boolean piglin = entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin
         || entity instanceof dev.ragdoll.forge.entity.RagdollEntity corpse && corpse.piglinSkin();
      ModelPart[] parts = piglin ? RagdollModel.piglinParts() : RagdollModel.parts(skeleton);
      double ex = Mth.lerp(tickDelta, entity.xOld, entity.getX());
      double ey = Mth.lerp(tickDelta, entity.yOld, entity.getY());
      double ez = Mth.lerp(tickDelta, entity.zOld, entity.getZ());
      double[] t = new double[3];
      Quaternionf q = new Quaternionf();

      for (int p : new int[]{0, 1}) {
         pose.lerpPart(p, tickDelta, t, q);
         poseStack.pushPose();
         poseStack.translate(t[0] - ex, t[1] - ey, t[2] - ez);
         poseStack.mulPose(q);
         poseStack.scale(-1.0F, -1.0F, 1.0F);
         drawPart(parts[p], PIVOTS[p], poseStack, vc, light, overlay);
         if (p == 0 && !skeleton && !piglin) {
            drawPart(RagdollModel.hat(), PIVOTS[p], poseStack, vc, light, overlay);
         } else if (p == 1 && !skeleton) {
            drawPart(RagdollModel.jacket(), PIVOTS[p], poseStack, vc, light, overlay);
         }

         poseStack.popPose();
      }

      if (skeleton) LimbMesh.drawSkeleton(pose, tickDelta, ex, ey, ez, poseStack, vc, light, overlay);
      else if (piglin) LimbMesh.drawPiglin(pose, tickDelta, ex, ey, ez, poseStack, vc, light, overlay);
      else LimbMesh.draw(pose, tickDelta, ex, ey, ez, poseStack, vc, light, overlay);
      if (!skeleton && !piglin) LimbMesh.drawSkinOuter(pose, tickDelta, ex, ey, ez, poseStack, vc, light, overlay);
   }

   public static void drawArrows(PoseSource pose, Entity entity, float tickDelta, PoseStack poseStack, MultiBufferSource buffers, int light) {
      List<float[]> arrows = ClientWounds.get(entity.getId());
      if (arrows != null) {
         double ex = Mth.lerp(tickDelta, entity.xOld, entity.getX());
         double ey = Mth.lerp(tickDelta, entity.yOld, entity.getY());
         double ez = Mth.lerp(tickDelta, entity.zOld, entity.getZ());
         double[] t = new double[3];
         Quaternionf q = new Quaternionf();

         for (float[] a : arrows) {
            pose.lerpPart((int)a[0], tickDelta, t, q);
            poseStack.pushPose();
            poseStack.translate(t[0] - ex, t[1] - ey, t[2] - ez);
            poseStack.mulPose(q);
            poseStack.scale(-1.0F, -1.0F, 1.0F);
            ClientWounds.drawArrow(poseStack, buffers, light, entity, a, tickDelta);
            poseStack.popPose();
         }
      }
   }

   private static void drawPart(ModelPart part, float[] pivot, PoseStack poseStack, VertexConsumer vc, int light, int overlay) {
      part.setPos(pivot[0], pivot[1], pivot[2]);
      part.setRotation(0.0F, 0.0F, 0.0F);
      part.render(poseStack, vc, light, overlay);
   }

   static {
      for (int p = 0; p < 10; p++) {
         for (int a = 0; a < 3; a++) {
            PIVOTS[p][a] = (float)Skeleton.PIVOT[p][a];
         }
      }
   }
}
