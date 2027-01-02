package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * The 10 segment humanoid drawn from a standard 64x64 biped texture (zombie / old player
 * layout, left limbs mirrored). Each vanilla 4x12x4 limb is cut into two 4x6x4 halves; the lower
 * half samples the texture 6px further down so the skin lines up across the elbow / knee.
 */
public final class RagdollModel {
    private RagdollModel() {}

    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(RagdollForge.MOD_ID, "humanoid"), "main");

    private static final String[] NAMES = {"head", "body", "r_uarm", "r_larm", "l_uarm", "l_larm", "r_thigh", "r_shin", "l_thigh", "l_shin"};

    public static LayerDefinition create() {
        MeshDefinition data = new MeshDefinition();
        PartDefinition root = data.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8), PartPose.offset(0, 0, 0));
        root.addOrReplaceChild("hat", CubeListBuilder.create().texOffs(32, 0).addBox(-4, -8, -4, 8, 8, 8, new CubeDeformation(0.5f)), PartPose.offset(0, 0, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 16).addBox(-4, 0, -2, 8, 12, 4), PartPose.offset(0, 0, 0));
        // Each half reaches OVER past the elbow / knee (the upper half 2 px down, the lower half 2 px up)
        // so a bent joint has no hollow wedge on its outside; the extra rows are the texture's own
        // neighbouring rows, so the skin stays continuous. The lower half is inset a hair (no z-fighting
        // with the upper half's faces when the limb is straight).
        final int X = 2;
        CubeDeformation in = new CubeDeformation(-0.03f);
        root.addOrReplaceChild("r_uarm", CubeListBuilder.create().texOffs(40, 16).addBox(-3, -2, -2, 4, 6 + X, 4), PartPose.offset(-5, 2, 0));
        root.addOrReplaceChild("r_larm", CubeListBuilder.create().texOffs(40, 22 - X).addBox(-3, 4 - X, -2, 4, 6 + X, 4, in), PartPose.offset(-5, 2, 0));
        root.addOrReplaceChild("l_uarm", CubeListBuilder.create().texOffs(40, 16).mirror().addBox(-1, -2, -2, 4, 6 + X, 4), PartPose.offset(5, 2, 0));
        root.addOrReplaceChild("l_larm", CubeListBuilder.create().texOffs(40, 22 - X).mirror().addBox(-1, 4 - X, -2, 4, 6 + X, 4, in), PartPose.offset(5, 2, 0));
        root.addOrReplaceChild("r_thigh", CubeListBuilder.create().texOffs(0, 16).addBox(-2, 0, -2, 4, 6 + X, 4), PartPose.offset(-1.9f, 12, 0));
        root.addOrReplaceChild("r_shin", CubeListBuilder.create().texOffs(0, 22 - X).addBox(-2, 6 - X, -2, 4, 6 + X, 4, in), PartPose.offset(-1.9f, 12, 0));
        root.addOrReplaceChild("l_thigh", CubeListBuilder.create().texOffs(0, 16).mirror().addBox(-2, 0, -2, 4, 6 + X, 4), PartPose.offset(1.9f, 12, 0));
        root.addOrReplaceChild("l_shin", CubeListBuilder.create().texOffs(0, 22 - X).mirror().addBox(-2, 6 - X, -2, 4, 6 + X, 4, in), PartPose.offset(1.9f, 12, 0));
        return LayerDefinition.create(data, 64, 64);
    }

    /** The skeleton's head and torso on its 64x32 texture (its 2 px limbs are {@link LimbMesh}'s slim meshes). */
    public static final ModelLayerLocation SKELETON_LAYER = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(RagdollForge.MOD_ID, "skeleton"), "main");

    public static LayerDefinition createSkeleton() {
        MeshDefinition data = new MeshDefinition();
        PartDefinition root = data.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8), PartPose.offset(0, 0, 0));
        root.addOrReplaceChild("hat", CubeListBuilder.create().texOffs(32, 0).addBox(-4, -8, -4, 8, 8, 8, new CubeDeformation(0.5f)), PartPose.offset(0, 0, 0));
        root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(16, 16).addBox(-4, 0, -2, 8, 12, 4), PartPose.offset(0, 0, 0));
        return LayerDefinition.create(data, 64, 32);
    }

    private static ModelPart[] parts, slimParts;
    private static ModelPart hat, slimHat;

    /** Parts in {@link Skeleton} order (baked lazily from the registered layer). */
    public static ModelPart[] parts() {
        if (parts == null) {
            ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(LAYER);
            parts = new ModelPart[Skeleton.PARTS];
            for (int p = 0; p < Skeleton.PARTS; p++) parts[p] = root.getChild(NAMES[p]);
            hat = root.getChild("hat");
        }
        return parts;
    }

    /** The head and torso for a body type: `slim` the skeleton's (only HEAD and BODY are set). */
    public static ModelPart[] parts(boolean slim) {
        if (!slim) return parts();
        if (slimParts == null) {
            ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(SKELETON_LAYER);
            slimParts = new ModelPart[Skeleton.PARTS];
            slimParts[Skeleton.HEAD] = root.getChild("head");
            slimParts[Skeleton.BODY] = root.getChild("body");
            slimHat = root.getChild("hat");
        }
        return slimParts;
    }

    public static ModelPart hat() {
        parts();
        return hat;
    }

    public static ModelPart hat(boolean slim) {
        parts(slim);
        return slim ? slimHat : hat;
    }

    /** Whether an entity is drawn as a skeleton (thin limbs, 64x32 skin). */
    public static boolean slim(net.minecraft.world.entity.Entity entity) {
        return dev.ragdoll.forge.body.ImpactMaterial.skeletonModel(entity);
    }
    private static ModelPart[] piglinParts;
   public static ModelPart[] piglinParts() {
      if (piglinParts == null) {
         ModelPart root = LayerDefinition.create(net.minecraft.client.model.PiglinModel.createMesh(CubeDeformation.NONE), 64, 64).bakeRoot();
         piglinParts = new ModelPart[]{root.getChild("head"), root.getChild("body")};
      }
      return piglinParts;
   }
    private static ModelPart[] illagerParts, drownedClothing, strayClothing;

    static ModelPart[] illagerParts() {
        if (illagerParts == null) {
            ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PILLAGER);
            ModelPart head = root.getChild("head");
            head.getChild("hat").visible = false;
            illagerParts = new ModelPart[]{head, root.getChild("body")};
        }
        return illagerParts;
    }

    static ModelPart[] clothing(boolean drowned) {
        ModelPart[] parts = drowned ? drownedClothing : strayClothing;
        if (parts == null) {
            ModelPart root = Minecraft.getInstance().getEntityModels()
                    .bakeLayer(drowned ? ModelLayers.DROWNED_OUTER_LAYER : ModelLayers.STRAY_OUTER_LAYER);
            parts = new ModelPart[]{root.getChild("head"), root.getChild("body"), root.getChild("hat")};
            if (drowned) drownedClothing = parts;
            else strayClothing = parts;
        }
        return parts;
    }

    private static ModelPart jacket;
    public static ModelPart jacket() {
        if(jacket==null) {
            var mesh=net.minecraft.client.model.HumanoidModel.createMesh(new CubeDeformation(.25f),0);
            var body=mesh.getRoot().addOrReplaceChild("body",net.minecraft.client.model.geom.builders.CubeListBuilder.create().texOffs(16,32).addBox(-4,0,-2,8,12,4,new CubeDeformation(.25f)),net.minecraft.client.model.geom.PartPose.ZERO);
            jacket=LayerDefinition.create(mesh,64,64).bakeRoot().getChild("body");
        }
        return jacket;
    }

}
