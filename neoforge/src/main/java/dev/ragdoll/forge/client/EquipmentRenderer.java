package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.ZombieGun;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.core.component.DataComponents;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import org.joml.Quaternionf;

/** Draws worn equipment from the same interpolated pose as the body. */
public final class EquipmentRenderer {
    private EquipmentRenderer() {}

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
    private static ModelPart inner, outer;

    private static ModelPart armorModel(boolean innerLayer) {
        if (innerLayer) {
            if (inner == null) inner = LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(0.5f)), 64, 32).bakeRoot();
            return inner;
        }
        if (outer == null) outer = LayerDefinition.create(HumanoidArmorModel.createBodyLayer(new CubeDeformation(1f)), 64, 32).bakeRoot();
        return outer;
    }

    public static void draw(PoseSource pose, Entity entity, float tickDelta, PoseStack poseStack,
                            MultiBufferSource buffers, int light) {
        LivingEntity living = entity instanceof LivingEntity host ? host : null;
        RagdollEntity corpse = entity instanceof RagdollEntity body ? body : null;
        if (living == null && corpse == null) return;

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
        if (living != null && main.isEmpty()) main = ResidentProps.display(living);
        ItemStack off = living != null ? living.getOffhandItem() : corpse.equipment(EquipmentSlot.OFFHAND);
        HumanoidArm hand = living != null ? living.getMainArm() : corpse.mainArm();
        drawHeld(pose, entity, living, main, hand == HumanoidArm.LEFT, tickDelta, x, y, z, poseStack, buffers, light);
        drawHeld(pose, entity, living, off, hand == HumanoidArm.RIGHT, tickDelta, x, y, z, poseStack, buffers, light);
    }

    private static void drawHeld(PoseSource pose, Entity entity, LivingEntity living, ItemStack stack, boolean left,
                                 float tickDelta, double x, double y, double z, PoseStack poseStack,
                                 MultiBufferSource buffers, int light) {
        if (stack.isEmpty()) return;
        poseStack.pushPose();
        try {
            if (living instanceof net.minecraft.world.entity.Mob mob && (mob.getMainArm() == HumanoidArm.LEFT) == left
                    && mob.isAlive() && mob.hurtTime == 0 && ClientBodies.severed(mob.getId()) == 0
                    && (dev.ragdoll.forge.compat.HundredYearsWar.aimingGun(mob)
                        || ZombieGun.holding(mob) && gunPoseAllowed(mob))) {
                boolean zombie = ZombieGun.holding(mob);
                placeRaisedGun(pose, left, tickDelta, x, y, z, poseStack, zombie, zombie && !ZombieGun.pistol(mob));
            } else placeHeldItem(pose, left, tickDelta, x, y, z, poseStack);
            ItemDisplayContext mode = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                    : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            Minecraft.getInstance().getItemRenderer().renderStatic(living, stack, mode, left, poseStack,
                    buffers, entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId() + (left ? 1 : 0));
        } finally {
            poseStack.popPose();
        }
    }

    private static boolean gunPoseAllowed(net.minecraft.world.entity.Mob mob) {
        ClientBodies.Pose tracked = ClientBodies.get(mob.getId());
        return tracked == null || tracked.combatAllowed;
    }

    private static void placeRaisedGun(PoseSource pose, boolean left, float delta, double x, double y, double z,
                                       PoseStack matrices, boolean zombie, boolean longGun) {
        // Anchor the item at the rear grip. Sideways wrist separation must not steer the barrel.
        org.joml.Vector3f rear = gripRelativeTo(pose, left, delta, x, y, z, zombie);
        org.joml.Vector3f front = gripRelativeTo(pose, !left, delta, x, y, z, zombie);
        var direction = front.sub(rear);
        matrices.translate(rear.x, rear.y, rear.z);
        Quaternionf head = new Quaternionf();
        pose.lerpPart(Skeleton.HEAD, delta, new double[3], head);
        var forward = new org.joml.Vector3f(0, 0, -1).rotate(head);
        matrices.mulPose(Axis.YP.rotation((float)Math.atan2(-forward.x, -forward.z)));
        double length = Math.hypot(direction.x, direction.z);
        if (zombie) {
            // Ignore the lateral separation of the palms, especially for a pistol.
            double horizontal = Math.max(.001, Math.hypot(forward.x, forward.z));
            length = Math.max(.02 * pose.size().body, (forward.x * direction.x + forward.z * direction.z) / horizontal);
        }
        matrices.mulPose(Axis.XP.rotation((float)Math.atan2(direction.y, length)));
        float size = (float)pose.size().body;
        matrices.scale(size, size, size);
        // TaCZ provides a third-person grip pivot. Rest the fore-end above the
        // supporting palm instead of pushing the trigger out past the rear hand.
        if (longGun) matrices.translate(left ? .07 : -.07, .055, 0);
        else matrices.translate(0, 0, -.10);
    }

    private static org.joml.Vector3f gripRelativeTo(PoseSource pose, boolean left, float delta, double x, double y, double z, boolean zombie) {
        int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
        double[] pos = new double[3];
        Quaternionf rotation = new Quaternionf();
        pose.lerpPart(part, delta, pos, rotation);
        float scale = (float)pose.size().part(part) / 16;
        return new org.joml.Vector3f(left ? -6 : 6, zombie ? ZombieGun.WRIST_Y : -12, zombie ? 0 : -2).mul(scale).rotate(rotation)
                .add((float)(pos[0]-x), (float)(pos[1]-y), (float)(pos[2]-z));
    }

    static void placeHeldItem(PoseSource pose, boolean left, float tickDelta,
                              double x, double y, double z, PoseStack poseStack) {
        placePart(pose, left ? Skeleton.L_LARM : Skeleton.R_LARM, tickDelta, x, y, z, poseStack);
        // Vanilla third-person grip in absolute biped model coordinates, following the forearm.
        poseStack.translate(left ? 6 / 16.0 : -6 / 16.0, 12 / 16.0, -2 / 16.0);
        poseStack.mulPose(Axis.XP.rotationDegrees(-90));
        poseStack.mulPose(Axis.YP.rotationDegrees(180));
    }

    private static void drawArmor(PoseSource pose, Entity entity, float tickDelta, double x, double y, double z,
                                  PoseStack poseStack, MultiBufferSource buffers, int light,
                                  EquipmentSlot slot, ItemStack stack, ArmorItem armor) {
        Minecraft client = Minecraft.getInstance();
        boolean innerLayer = slot == EquipmentSlot.LEGS;
        var material = armor.getMaterial();
        var layers = material.value().layers();
        var extensions = IClientItemExtensions.of(stack);
        int dye = extensions.getDefaultDyeColor(stack);
        for (int i = 0; i < layers.size(); ++i) {
            var layer = layers.get(i);
            // A corpse is not a LivingEntity. Avoid passing a null wearer to third-party extensions.
            int color = entity instanceof LivingEntity wearer
                    ? extensions.getArmorLayerTintColor(stack, wearer, layer, i, dye)
                    : layer.dyeable() ? dye : 0xffffffff;
            if (color == 0) continue;
            ResourceLocation texture = ClientHooks.getArmorTexture(entity, stack, layer, innerLayer, slot);
            if (!texture.getNamespace().equals("minecraft") && client.getResourceManager().getResource(texture).isEmpty()) continue;
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack,
                    buffers.getBuffer(RenderType.armorCutoutNoCull(texture)), light, slot, color);
        }
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        if (trim != null) {
            ResourceLocation trimId = innerLayer ? trim.innerTexture(material) : trim.outerTexture(material);
            var atlas = client.getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET);
            VertexConsumer pattern = atlas.getSprite(trimId).wrap(buffers.getBuffer(Sheets.armorTrimsSheet(trim.pattern().value().decal())));
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack, pattern, light, slot, 0xffffffff);
        }
        if (stack.hasFoil()) {
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack,
                    buffers.getBuffer(RenderType.armorEntityGlint()), light, slot, 0xffffffff);
        }
    }

    private static void drawArmorMesh(PoseSource pose, float tickDelta, double x, double y, double z,
                                      PoseStack poseStack, VertexConsumer consumer, int light, EquipmentSlot slot, int color) {
        boolean innerLayer = slot == EquipmentSlot.LEGS;
        int overlay = OverlayTexture.NO_OVERLAY;
        if (slot != EquipmentSlot.FEET) {
            poseStack.pushPose();
            try {
                boolean head = slot == EquipmentSlot.HEAD;
                placePart(pose, head ? Skeleton.HEAD : Skeleton.BODY, tickDelta, x, y, z, poseStack);
                ModelPart model = armorModel(innerLayer);
                model.getChild(head ? "head" : "body").render(poseStack, consumer, light, overlay, color);
                if (head) model.getChild("hat").render(poseStack, consumer, light, overlay, color);
            } finally {
                poseStack.popPose();
            }
        }
        if (slot != EquipmentSlot.HEAD) {
            LimbMesh.drawArmor(pose, tickDelta, x, y, z, poseStack, consumer, light, overlay,
                    slot == EquipmentSlot.CHEST, innerLayer, color);
        }
    }

    private static void placePart(PoseSource pose, int part, float tickDelta,
                                  double x, double y, double z, PoseStack poseStack) {
        double[] t = new double[3];
        Quaternionf q = new Quaternionf();
        pose.lerpPart(part, tickDelta, t, q);
        poseStack.translate(t[0] - x, t[1] - y, t[2] - z);
        poseStack.mulPose(q);
        float scale = (float) pose.size().part(part);
        poseStack.scale(-scale, -scale, scale);
    }
}
