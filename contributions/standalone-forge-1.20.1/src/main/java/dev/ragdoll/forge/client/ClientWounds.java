package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;

public final class ClientWounds {
   private static final Map<Integer, List<float[]>> ARROWS = new HashMap<>();

   private ClientWounds() {
   }

   public static void set(int id, List<float[]> arrows) {
      if (arrows.isEmpty()) {
         ARROWS.remove(id);
      } else {
         ARROWS.put(id, arrows);
      }
   }

   public static List<float[]> get(int id) {
      return ARROWS.get(id);
   }

   public static void clear() {
      ARROWS.clear();
   }

   static void drawArrow(PoseStack poseStack, MultiBufferSource buffers, int light, Entity owner, float[] a, float tickDelta) {
      poseStack.pushPose();
      poseStack.translate(a[1] / 16.0F, a[2] / 16.0F, a[3] / 16.0F);
      float dx = a[4];
      float dy = a[5];
      float dz = a[6];
      float h = Mth.sqrt(dx * dx + dz * dz);
      Arrow arrow = new Arrow(owner.level(), owner.getX(), owner.getY(), owner.getZ());
      arrow.setYRot((float)(Math.atan2(dx, dz) * 180.0F / (float)Math.PI));
      arrow.setXRot((float)(Math.atan2(dy, h) * 180.0F / (float)Math.PI));
      arrow.yRotO = arrow.getYRot();
      arrow.xRotO = arrow.getXRot();
      Minecraft.getInstance().getEntityRenderDispatcher().render(arrow, 0.0, 0.0, 0.0, 0.0F, tickDelta, poseStack, buffers, light);
      poseStack.popPose();
   }

   static ModelPart vanillaPart(HumanoidModel<?> m, int box) {
      return switch (box) {
         case 0 -> m.head;
         case 1 -> m.body;
         case 2, 3 -> m.rightArm;
         case 4, 5 -> m.leftArm;
         case 6, 7 -> m.rightLeg;
         default -> m.leftLeg;
      };
   }
}
