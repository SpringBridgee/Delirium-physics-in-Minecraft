package dev.ragdoll.forge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

public final class RagdollModel {
   public static final ModelLayerLocation LAYER = new ModelLayerLocation(new ResourceLocation("activeragdoll", "humanoid"), "main");
   private static final String[] NAMES = new String[]{"head", "body", "r_uarm", "r_larm", "l_uarm", "l_larm", "r_thigh", "r_shin", "l_thigh", "l_shin"};
   private static ModelPart[] parts;
   private static ModelPart hat;
   private static ModelPart jacket;

   private RagdollModel() {
   }

   public static LayerDefinition create() {
      MeshDefinition data = new MeshDefinition();
      PartDefinition root = data.getRoot();
      root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
      root.addOrReplaceChild(
         "hat",
         CubeListBuilder.create().texOffs(32, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(0.5F)),
         PartPose.offset(0.0F, 0.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "body", CubeListBuilder.create().texOffs(16, 16).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F), PartPose.offset(0.0F, 0.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "jacket",
         CubeListBuilder.create().texOffs(16, 32).addBox(-4.0F, 0.0F, -2.0F, 8.0F, 12.0F, 4.0F, new CubeDeformation(0.25F)),
         PartPose.offset(0.0F, 0.0F, 0.0F)
      );
      int X = 2;
      CubeDeformation in = new CubeDeformation(-0.03F);
      root.addOrReplaceChild(
         "r_uarm", CubeListBuilder.create().texOffs(40, 16).addBox(-3.0F, -2.0F, -2.0F, 4.0F, 8.0F, 4.0F), PartPose.offset(-5.0F, 2.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "r_larm", CubeListBuilder.create().texOffs(40, 20).addBox(-3.0F, 2.0F, -2.0F, 4.0F, 8.0F, 4.0F, in), PartPose.offset(-5.0F, 2.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "l_uarm",
         CubeListBuilder.create().texOffs(40, 16).mirror().addBox(-1.0F, -2.0F, -2.0F, 4.0F, 8.0F, 4.0F),
         PartPose.offset(5.0F, 2.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "l_larm",
         CubeListBuilder.create().texOffs(40, 20).mirror().addBox(-1.0F, 2.0F, -2.0F, 4.0F, 8.0F, 4.0F, in),
         PartPose.offset(5.0F, 2.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "r_thigh", CubeListBuilder.create().texOffs(0, 16).addBox(-2.0F, 0.0F, -2.0F, 4.0F, 8.0F, 4.0F), PartPose.offset(-1.9F, 12.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "r_shin", CubeListBuilder.create().texOffs(0, 20).addBox(-2.0F, 4.0F, -2.0F, 4.0F, 8.0F, 4.0F, in), PartPose.offset(-1.9F, 12.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "l_thigh",
         CubeListBuilder.create().texOffs(0, 16).mirror().addBox(-2.0F, 0.0F, -2.0F, 4.0F, 8.0F, 4.0F),
         PartPose.offset(1.9F, 12.0F, 0.0F)
      );
      root.addOrReplaceChild(
         "l_shin",
         CubeListBuilder.create().texOffs(0, 20).mirror().addBox(-2.0F, 4.0F, -2.0F, 4.0F, 8.0F, 4.0F, in),
         PartPose.offset(1.9F, 12.0F, 0.0F)
      );
      return LayerDefinition.create(data, 64, 64);
   }

   private static ModelPart[] skeletonParts;

   public static ModelPart[] parts(boolean skeleton) {
      if (!skeleton) return parts();
      if (skeletonParts == null) {
         MeshDefinition mesh = new MeshDefinition();
         PartDefinition root = mesh.getRoot();
         root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8), PartPose.ZERO);
         root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 16).addBox(-4, 0, -2, 8, 12, 4), PartPose.ZERO);
         ModelPart baked = LayerDefinition.create(mesh, 64, 32).bakeRoot();
         skeletonParts = new ModelPart[]{baked.getChild("head"), baked.getChild("body")};
      }
      return skeletonParts;
   }

   private static ModelPart[] piglinParts;
   public static ModelPart[] piglinParts() {
      if (piglinParts == null) {
         ModelPart root = LayerDefinition.create(net.minecraft.client.model.PiglinModel.createMesh(CubeDeformation.NONE), 64, 64).bakeRoot();
         piglinParts = new ModelPart[]{root.getChild("head"), root.getChild("body")};
      }
      return piglinParts;
   }

   public static ModelPart[] parts() {
      if (parts == null) {
         ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(LAYER);
         parts = new ModelPart[10];

         for (int p = 0; p < 10; p++) {
            parts[p] = root.getChild(NAMES[p]);
         }

         hat = root.getChild("hat");
         jacket = root.getChild("jacket");
      }

      return parts;
   }

   public static ModelPart hat() {
      parts();
      return hat;
   }

   public static ModelPart jacket() {
      parts();
      return jacket;
   }
}
