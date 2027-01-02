package dev.ragdoll.forge.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.forge.body.CowPose;
import dev.ragdoll.forge.client.LimbMesh;
import net.minecraft.client.model.CowModel;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Bend the swinging pair during vanilla locomotion without simulating the herd on the server. */
@Mixin(CowModel.class)
abstract class CowModelMixin<T extends Entity> extends QuadrupedModel<T> {
    @Unique private final float[] activeragdoll$gait = new float[CowPose.COUNT];
    @Unique private boolean activeragdoll$walking;

    protected CowModelMixin(ModelPart root) { super(root, false, 10, 4, 2, 2, 24); }

    @Override public void setupAnim(T cow, float phase, float speed, float age, float yaw, float pitch) {
        super.setupAnim(cow, phase, speed, age, yaw, pitch);
        activeragdoll$walking = dev.ragdoll.forge.body.BodyManager.animatedLocomotion()
                && cow.getType() == EntityType.COW && !young && speed > .01f
                && !cow.isPassenger() && !cow.isInWaterOrBubble();
        if (activeragdoll$walking) CowPose.gait(activeragdoll$gait, phase * .6662f, Math.min(1, speed));
    }

    @Override public void renderToBuffer(PoseStack stack, VertexConsumer vc, int light, int overlay,
                                         int color) {
        if (!activeragdoll$walking) {
            super.renderToBuffer(stack, vc, light, overlay, color);
            return;
        }
        head.render(stack, vc, light, overlay, color);
        body.render(stack, vc, light, overlay, color);
        LimbMesh.drawCow(activeragdoll$gait, stack, vc, light, overlay,
                net.minecraft.util.FastColor.ARGB32.red(color) / 255f, net.minecraft.util.FastColor.ARGB32.green(color) / 255f,
                net.minecraft.util.FastColor.ARGB32.blue(color) / 255f, net.minecraft.util.FastColor.ARGB32.alpha(color) / 255f);
    }
}
