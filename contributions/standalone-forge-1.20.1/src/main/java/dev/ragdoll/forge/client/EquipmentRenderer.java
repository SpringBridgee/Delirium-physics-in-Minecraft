package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import org.joml.Quaternionf;

public final class EquipmentRenderer {
   private static final EquipmentSlot[] ARMOR = new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
   private static ModelPart inner;
   private static ModelPart outer;

   private EquipmentRenderer() {
   }

   private static ModelPart armorModel(boolean innerLayer) {
      if (innerLayer) {
         if (inner == null) {
            inner = LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(0.5F)), 64, 32).bakeRoot();
         }

         return inner;
      } else {
         if (outer == null) {
            outer = LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(1.0F)), 64, 32).bakeRoot();
         }

         return outer;
      }
   }

   public static void draw(PoseSource pose, Entity entity, float tickDelta, PoseStack poseStack, MultiBufferSource buffers, int light) {
      LivingEntity living = entity instanceof LivingEntity host ? host : null;
      RagdollEntity corpse = entity instanceof RagdollEntity body ? body : null;
      if (living != null || corpse != null) {
         double x = Mth.lerp(tickDelta, entity.xOld, entity.getX());
         double y = Mth.lerp(tickDelta, entity.yOld, entity.getY());
         double z = Mth.lerp(tickDelta, entity.zOld, entity.getZ());

         for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = living != null ? living.getItemBySlot(slot) : corpse.equipment(slot);
            if (stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot) {
               drawArmor(pose, entity, tickDelta, x, y, z, poseStack, buffers, light, slot, stack, armor);
            }
         }

         ItemStack main = living != null ? living.getMainHandItem() : corpse.equipment(EquipmentSlot.MAINHAND);
         ItemStack off = living != null ? living.getOffhandItem() : corpse.equipment(EquipmentSlot.OFFHAND);
         HumanoidArm hand = living != null ? living.getMainArm() : corpse.mainArm();
         drawHeld(pose, entity, living, main, hand == HumanoidArm.LEFT, tickDelta, x, y, z, poseStack, buffers, light);
         drawHeld(pose, entity, living, off, hand == HumanoidArm.RIGHT, tickDelta, x, y, z, poseStack, buffers, light);
      }
   }

   private static void drawHeld(
      PoseSource pose,
      Entity entity,
      LivingEntity living,
      ItemStack stack,
      boolean left,
      float tickDelta,
      double x,
      double y,
      double z,
      PoseStack poseStack,
      MultiBufferSource buffers,
      int light
   ) {
      if (!stack.isEmpty()) {
         poseStack.pushPose();

         try {
            placeHeldItem(pose, left, tickDelta, x, y, z, poseStack);
            ItemDisplayContext mode = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            Minecraft.getInstance()
               .getItemRenderer()
               .renderStatic(living, stack, mode, left, poseStack, buffers, entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId() + (left ? 1 : 0));
         } finally {
            poseStack.popPose();
         }
      }
   }

   static void placeHeldItem(PoseSource pose, boolean left, float tickDelta, double x, double y, double z, PoseStack poseStack) {
      placePart(pose, left ? 5 : 3, tickDelta, x, y, z, poseStack);
      poseStack.translate(left ? 0.375 : -0.375, 0.75, -0.125);
      poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
      poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
   }

   private static void drawArmor(
      PoseSource pose,
      Entity entity,
      float tickDelta,
      double x,
      double y,
      double z,
      PoseStack poseStack,
      MultiBufferSource buffers,
      int light,
      EquipmentSlot slot,
      ItemStack stack,
      ArmorItem armor
   ) {
      Minecraft client = Minecraft.getInstance();
      boolean innerLayer = slot == EquipmentSlot.LEGS;
      ArmorMaterial material = armor.getMaterial();
      ResourceLocation base = armorTexture(material, innerLayer, false);
      if (base != null && (material instanceof ArmorMaterials || !client.getResourceManager().getResource(base).isEmpty())) {
         int color = armor instanceof DyeableLeatherItem dyeable ? dyeable.getColor(stack) : 16777215;
         drawArmorMesh(pose, tickDelta, x, y, z, poseStack, buffers.getBuffer(RenderType.armorCutoutNoCull(base)), light, slot, color);
         if (armor instanceof DyeableLeatherItem) {
            ResourceLocation overlay = armorTexture(material, innerLayer, true);
            if (client.getResourceManager().getResource(overlay).isPresent()) {
               drawArmorMesh(pose, tickDelta, x, y, z, poseStack, buffers.getBuffer(RenderType.armorCutoutNoCull(overlay)), light, slot, 16777215);
            }
         }

         ArmorTrim trim = (ArmorTrim)ArmorTrim.getTrim(entity.level().registryAccess(), stack).orElse(null);
         if (trim != null) {
            ResourceLocation trimId = innerLayer ? trim.innerTexture(material) : trim.outerTexture(material);
            TextureAtlas atlas = client.getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET);
            VertexConsumer pattern = atlas.getSprite(trimId).wrap(buffers.getBuffer(Sheets.armorTrimsSheet()));
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack, pattern, light, slot, 16777215);
         }

         if (stack.hasFoil()) {
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack, buffers.getBuffer(RenderType.armorEntityGlint()), light, slot, 16777215);
         }
      }
   }

   private static ResourceLocation armorTexture(ArmorMaterial material, boolean innerLayer, boolean overlay) {
      ResourceLocation name = ResourceLocation.tryParse(material.getName());
      return name == null
         ? null
         : new ResourceLocation(
            name.getNamespace(), "textures/models/armor/" + name.getPath() + (innerLayer ? "_layer_2" : "_layer_1") + (overlay ? "_overlay.png" : ".png")
         );
   }

   private static void drawArmorMesh(
      PoseSource pose, float tickDelta, double x, double y, double z, PoseStack poseStack, VertexConsumer consumer, int light, EquipmentSlot slot, int color
   ) {
      float red = (color >> 16 & 0xFF) / 255.0F;
      float green = (color >> 8 & 0xFF) / 255.0F;
      float blue = (color & 0xFF) / 255.0F;
      boolean innerLayer = slot == EquipmentSlot.LEGS;
      int overlay = OverlayTexture.NO_OVERLAY;
      if (slot != EquipmentSlot.FEET) {
         poseStack.pushPose();

         try {
            boolean head = slot == EquipmentSlot.HEAD;
            placePart(pose, head ? 0 : 1, tickDelta, x, y, z, poseStack);
            ModelPart model = armorModel(innerLayer);
            model.getChild(head ? "head" : "body").render(poseStack, consumer, light, overlay, red, green, blue, 1.0F);
            if (head) {
               model.getChild("hat").render(poseStack, consumer, light, overlay, red, green, blue, 1.0F);
            }
         } finally {
            poseStack.popPose();
         }
      }

      if (slot != EquipmentSlot.HEAD) {
         LimbMesh.drawArmor(pose, tickDelta, x, y, z, poseStack, consumer, light, overlay, slot == EquipmentSlot.CHEST, innerLayer, red, green, blue);
      }
   }

   private static void placePart(PoseSource pose, int part, float tickDelta, double x, double y, double z, PoseStack poseStack) {
      double[] t = new double[3];
      Quaternionf q = new Quaternionf();
      pose.lerpPart(part, tickDelta, t, q);
      poseStack.translate(t[0] - x, t[1] - y, t[2] - z);
      poseStack.mulPose(q);
      poseStack.scale(-1.0F, -1.0F, 1.0F);
   }
}
