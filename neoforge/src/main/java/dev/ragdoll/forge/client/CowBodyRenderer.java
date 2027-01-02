package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.forge.body.CowPose;
import dev.ragdoll.forge.body.CowParts;
import dev.ragdoll.forge.entity.CowBodyEntity;
import net.minecraft.client.model.CowModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/** Living poses are drawn by the cow's renderer. Only released bodies draw themselves. */
public final class CowBodyRenderer extends EntityRenderer<CowBodyEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.parse("textures/entity/cow/cow.png");
    private static final ModelPart MODEL = CowModel.createBodyLayer().bakeRoot();

    public CowBodyRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override public ResourceLocation getTextureLocation(CowBodyEntity entity) { return TEXTURE; }

    @Override public void render(CowBodyEntity body, float yaw, float partial, PoseStack stack,
                                 MultiBufferSource buffers, int light) {
        if (body.isCorpse()) draw(body, body.pose(partial), partial, stack, buffers, TEXTURE, light, OverlayTexture.NO_OVERLAY);
    }

    public static void draw(Entity entity, CowPose pose, float partial, PoseStack stack, MultiBufferSource buffers,
                            ResourceLocation texture, int light, int overlay) {
        if (pose == null) return;
        var vc = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        stack.pushPose();
        stack.translate(pose.center().x - Mth.lerp(partial, entity.xOld, entity.getX()),
                pose.center().y - Mth.lerp(partial, entity.yOld, entity.getY()),
                pose.center().z - Mth.lerp(partial, entity.zOld, entity.getZ()));
        stack.mulPose(pose.rotation());
        stack.scale(1, -1, -1);
        stack.translate(0, -7.0 / 16, -CowPose.BACK);
        ModelPart head = MODEL.getChild("head");
        head.xRot = pose.angles()[0];
        head.yRot = pose.angles()[1];
        head.render(stack, vc, light, overlay);
        MODEL.getChild("body").render(stack, vc, light, overlay);
        LimbMesh.drawCow(pose.angles(), stack, vc, light, overlay, 1, 1, 1, 1);
        stack.popPose();
        BodyBlood.drawCow(entity, pose, partial, stack, buffers, light);
        CowBodyEntity body = entity instanceof CowBodyEntity corpse ? corpse : CowBodyEntity.forCow(entity);
        if (body == null) return;
        for (var tag : body.arrows()) {
            int i = tag.getInt("part");
            if (i < 0 || i >= CowParts.COUNT) continue;
            var part = CowParts.part(pose, i);
            stack.pushPose();
            stack.translate(part.origin().x - Mth.lerp(partial, entity.xOld, entity.getX()),
                    part.origin().y - Mth.lerp(partial, entity.yOld, entity.getY()),
                    part.origin().z - Mth.lerp(partial, entity.zOld, entity.getZ()));
            stack.mulPose(part.rotation());
            ClientWounds.drawArrow(stack, buffers, light, entity, new float[]{i,
                    tag.getFloat("x") * 16, tag.getFloat("y") * 16, tag.getFloat("z") * 16,
                    tag.getFloat("dx"), tag.getFloat("dy"), tag.getFloat("dz")}, partial);
            stack.popPose();
        }
    }
}
