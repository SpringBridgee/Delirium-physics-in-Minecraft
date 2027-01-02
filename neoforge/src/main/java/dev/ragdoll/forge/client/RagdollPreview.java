package dev.ragdoll.forge.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.math.Axis;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Baked parts only. The menu can run at the title screen without a level or a live entity. */
final class RagdollPreview {
    enum Hit {
        SLASH("slash"), ARROW("arrow"), GUN("gun");
        final String key;
        Hit(String key) { this.key = key; }
    }

    private static final ResourceLocation SKIN = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/entity/zombie/zombie.png");
    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/models/armor/iron_layer_1.png");
    private static final PoseSource REST = (part, delta, position, rotation) -> rotation.identity();
    private final ModelPart zombie, helmet;
    private final CompoundTag wound = new CompoundTag();
    private long hitTime;
    private float yaw = -22;
    private Hit hit;

    RagdollPreview() {
        var layers = Minecraft.getInstance().getEntityModels();
        zombie = layers.bakeLayer(ModelLayers.ZOMBIE);
        helmet = layers.bakeLayer(ModelLayers.ZOMBIE_OUTER_ARMOR).getChild("head");
        zombie.getChild("right_arm").xRot = -1.13f;
        zombie.getChild("left_arm").xRot = -.85f;
        zombie.getChild("right_arm").yRot = .15f;
        zombie.getChild("left_arm").yRot = -.16f;
        zombie.getChild("right_leg").xRot = .17f;
        zombie.getChild("left_leg").xRot = -.21f;
        wound.putDouble("Y", 4.5);
        wound.putDouble("Z", -2);
        // Seed zero has no runoff. The menu never writes to the in-world flow cache.
        wound.putLong("Seed", 0);
    }

    void strike(Hit kind) {
        hit = kind;
        hitTime = Util.getMillis();
        wound.putString("Kind", kind.key);
        wound.putFloat("Radius", kind == Hit.SLASH ? 2.2f : kind == Hit.GUN ? 1.7f : 1.3f);
        if (Math.abs(yaw) > 70) yaw = -22;
    }

    void rotate(double degrees) {
        yaw = net.minecraft.util.Mth.wrapDegrees(yaw + (float) degrees);
    }

    void render(GuiGraphics graphics, int x, int y, int width, int height, boolean redTint,
                boolean pixel, boolean wounds, float opacity) {
        long elapsed = Util.getMillis() - hitTime;
        float recoil = hit == null || elapsed >= 500 ? 0 : (float) Math.sin(Math.PI * elapsed / 500);
        float scale = Math.min(height / 2.34f, width / 1.48f);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(redTint && hit != null && elapsed < 240));
        int light = LightTexture.FULL_BRIGHT;
        var pose = graphics.pose();
        graphics.flush();
        pose.pushPose();
        Lighting.setupForEntityInInventory();
        try {
            pose.translate(x + width * .5, y + height * .5, 110);
            pose.scale(scale, scale, -scale);
            pose.mulPose(Axis.XP.rotationDegrees(6));
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.mulPose(Axis.ZP.rotationDegrees(hit == Hit.SLASH ? recoil * 12 : 0));
            pose.mulPose(Axis.XP.rotationDegrees(-recoil * (hit == Hit.GUN ? 16 : 9)));
            pose.translate(0, -.47, 0);
            var buffers = graphics.bufferSource();
            zombie.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SKIN)), light, overlay);
            helmet.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(IRON)), light, overlay);
            graphics.flush();

            if (hit != null && opacity > 0) {
                // BodyBlood converts model pixels to world axes. Undo that conversion for the GUI model.
                pose.scale(-1, -1, 1);
                var chest = BodyBlood.Surface.at(REST, Vec3.ZERO, pose.last(), light, wound, Skeleton.BODY,
                        false, false, false, opacity);
                BodyBlood.drawStain(chest, null, texture -> buffers.getBuffer(BloodRenderLayer.layer(texture)),
                        wound, Math.min(80, elapsed / 50), pixel, wounds, true);
                graphics.flush();
            }
        } finally {
            pose.popPose();
            Lighting.setupFor3DItems();
        }
    }
}
