package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.physics.Skeleton;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;

public class StuckArrowsLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {
   public StuckArrowsLayer(RenderLayerParent<T, M> parent) {
      super(parent);
   }

   public void render(
      PoseStack poseStack,
      MultiBufferSource buffers,
      int light,
      T entity,
      float limbSwing,
      float limbSwingAmount,
      float partialTick,
      float ageInTicks,
      float netHeadYaw,
      float headPitch
   ) {
      List<float[]> arrows = ClientWounds.get(entity.getId());
      if (arrows != null) {
         M model = (M)this.getParentModel();

         for (float[] a : arrows) {
            int box = (int)a[0];
            ModelPart part = ClientWounds.vanillaPart(model, box);
            double[] pv = Skeleton.PIVOT[box];
            poseStack.pushPose();
            part.translateAndRotate(poseStack);
            poseStack.translate(-pv[0] / 16.0, -pv[1] / 16.0, -pv[2] / 16.0);
            ClientWounds.drawArrow(poseStack, buffers, light, entity, a, partialTick);
            poseStack.popPose();
         }
      }
   }
}
