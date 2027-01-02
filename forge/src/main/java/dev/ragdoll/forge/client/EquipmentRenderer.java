package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.HumanoidGun;
import dev.ragdoll.forge.body.ItemPhysics;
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
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.armortrim.ArmorTrim;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
            if (living != null && (living.getMainArm() == HumanoidArm.LEFT) == left
                    && BladePose.controlsWeapon(pose)
                    && placeBlade(pose, living, stack, left, tickDelta, x, y, z, poseStack)) {
                Minecraft.getInstance().getItemRenderer().renderStatic(living, stack, ItemDisplayContext.NONE, false,
                        poseStack, buffers, entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId());
                return;
            }
            boolean gun = ItemPhysics.isTaczGun(stack);
            boolean gunPoses = CompatOptions.gunPoses();
            if (gunPoses && gun && living instanceof net.minecraft.world.entity.Mob mob && (mob.getMainArm() == HumanoidArm.LEFT) == left
                    && mob.isAlive() && (ClientBodies.severed(mob.getId()) & 0x3c) == 0
                    && HumanoidGun.holding(mob)) {
                placeTaczGun(pose, mob, left, tickDelta, x, y, z, poseStack);
            } else if (gunPoses && living instanceof net.minecraft.world.entity.Mob mob && (mob.getMainArm() == HumanoidArm.LEFT) == left
                    && mob.isAlive() && mob.hurtTime == 0 && ClientBodies.severed(mob.getId()) == 0
                    && dev.ragdoll.forge.compat.HundredYearsWar.aimingGun(mob)) {
                placeRaisedGun(pose, left, tickDelta, x, y, z, poseStack);
            } else placeHeldItem(pose, left, tickDelta, x, y, z, poseStack);
            boolean renderLeft = renderLeft(left, gun);
            ItemDisplayContext mode = renderLeft ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                    : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            Minecraft.getInstance().getItemRenderer().renderStatic(living, stack, mode, renderLeft, poseStack,
                    buffers, entity.level(), light, OverlayTexture.NO_OVERLAY, entity.getId() + (left ? 1 : 0));
        } finally {
            poseStack.popPose();
        }
    }

    private static boolean placeBlade(PoseSource pose, LivingEntity living, ItemStack stack, boolean left,
                                      float delta, double x, double y, double z, PoseStack matrices) {
        Vector3f grip = gripRelativeTo(pose, left, delta, x, y, z);
        float weight = BladePose.weaponMix(pose);
        if (weight >= 1)
            return BladePose.place(pose, matrices, grip, stack.getItem());
        // Only during a handoff: convert the authored third-person transform to the same
        // display space as the server blade. Interpolate once and draw a single item.
        PoseStack blade = new PoseStack();
        if (!BladePose.place(pose, blade, grip, stack.getItem())) return false;
        PoseStack held = new PoseStack();
        placeHeldItem(pose, left, delta, x, y, z, held);
        var model = Minecraft.getInstance().getItemRenderer().getModel(stack, living.level(), living,
                living.getId() + (left ? 1 : 0));
        model.applyTransform(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                held, left);
        return blendWeapon(matrices, grip, held.last().pose(), blade.last().pose(), weight);
    }

    static boolean blendWeapon(PoseStack out, Vector3f grip, Matrix4f held, Matrix4f blade, float weight) {
        if (!(held.determinant3x3() > 1e-8f && blade.determinant3x3() > 1e-8f)) return false;
        Vector3f scale = held.getScale(new Vector3f()).lerp(blade.getScale(new Vector3f()), weight);
        Quaternionf turn = held.getUnnormalizedRotation(new Quaternionf())
                .slerp(blade.getUnnormalizedRotation(new Quaternionf()), weight).normalize();
        // Interpolating the translation columns directly would orbit the handle around the hand.
        Vector3f pivot = new Matrix4f(held).invert().transformPosition(new Vector3f(grip))
                .lerp(new Matrix4f(blade).invert().transformPosition(new Vector3f(grip)), weight);
        if (!pivot.isFinite() || !turn.isFinite() || !scale.isFinite()) return false;
        out.translate(grip.x, grip.y, grip.z);
        out.mulPose(turn);
        out.scale(scale.x, scale.y, scale.z);
        out.translate(-pivot.x, -pivot.y, -pivot.z);
        return true;
    }

    // Keep the physical hand and its transforms. TaCZ skips the left model pass.
    static boolean renderLeft(boolean left, boolean gun) {
        return left && !gun;
    }

    private static void placeTaczGun(PoseSource pose, net.minecraft.world.entity.Mob mob, boolean left,
                                     float delta, double x, double y, double z, PoseStack matrices) {
        ClientBodies.Pose tracked = ClientBodies.get(mob.getId());
        boolean swimming = tracked == null && HostTypes.swimming(mob);
        boolean raised = tracked == null || tracked.combatAllowed;
        boolean pistol = HumanoidGun.pistol(mob);
        var gun = HumanoidGun.held(pose, delta, left, pistol, swimming, raised);
        if (gun == null) {
            placeHeldItem(pose, left, delta, x, y, z, matrices);
            return;
        }
        var at = gun.grip();
        matrices.translate(at.x - x, at.y - y, at.z - z);
        matrices.mulPose(gun.rotation());
        float size = (float) pose.size().body;
        matrices.scale(size, size, size);
        if (pistol) matrices.translate(0, 0, -.10);
        else if (swimming || !raised || HostTypes.illagerModel(HostTypes.appearanceType(mob))) {
            // Keep the stock on the firing side, clear of the protruding illager nose.
            matrices.translate(0, .025, 0);
        } else matrices.translate(left ? .07 : -.07, .055, 0);
    }

    private static void placeRaisedGun(PoseSource pose, boolean left, float delta, double x, double y, double z,
                                       PoseStack matrices) {
        // Anchor the item at the rear grip. Sideways wrist separation must not steer the barrel.
        org.joml.Vector3f rear = gripRelativeTo(pose, left, delta, x, y, z);
        org.joml.Vector3f front = gripRelativeTo(pose, !left, delta, x, y, z);
        var direction = front.sub(rear);
        matrices.translate(rear.x, rear.y, rear.z);
        Quaternionf head = new Quaternionf();
        pose.lerpPart(Skeleton.HEAD, delta, new double[3], head);
        var forward = new org.joml.Vector3f(0, 0, -1).rotate(head);
        matrices.mulPose(Axis.YP.rotation((float)Math.atan2(-forward.x, -forward.z)));
        matrices.mulPose(Axis.XP.rotation((float)Math.atan2(direction.y, Math.hypot(direction.x, direction.z))));
        float size = (float)pose.size().body;
        matrices.scale(size, size, size);
        matrices.translate(0, 0, -.10);
    }

    private static org.joml.Vector3f gripRelativeTo(PoseSource pose, boolean left, float delta, double x, double y, double z) {
        int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
        double[] pos = new double[3];
        Quaternionf rotation = new Quaternionf();
        pose.lerpPart(part, delta, pos, rotation);
        float scale = (float)pose.size().part(part) / 16;
        return new org.joml.Vector3f(left ? -6 : 6, -12, -2).mul(scale).rotate(rotation)
                .add((float)(pos[0]-x), (float)(pos[1]-y), (float)(pos[2]-z));
    }

    static void placeHeldItem(PoseSource pose, boolean left, float tickDelta,
                              double x, double y, double z, PoseStack poseStack) {
        placePart(pose, left ? Skeleton.L_LARM : Skeleton.R_LARM, tickDelta, x, y, z, poseStack);
        // Vanilla third-person grip in absolute biped model coordinates, following the forearm.
        poseStack.translate(left ? 6 / 16.0 : -6 / 16.0, 12 / 16.0, -2 / 16.0);
        CombatTransition.Grip grip = pose instanceof CombatTransition blend ? blend.grip(left) : null;
        if (grip != null) poseStack.mulPose(grip.wrist);
        else if (pose instanceof AttackPose attack) attack.orientWrist(poseStack, left);
        poseStack.mulPose(Axis.XP.rotationDegrees(-90));
        poseStack.mulPose(Axis.YP.rotationDegrees(180));
        if (grip != null) {
            poseStack.translate(grip.offset.x / 16, grip.offset.y / 16, grip.offset.z / 16);
            poseStack.mulPose(grip.item);
        } else if (pose instanceof AttackPose attack) attack.itemTrack(poseStack, left);
    }

    private static void drawArmor(PoseSource pose, Entity entity, float tickDelta, double x, double y, double z,
                                  PoseStack poseStack, MultiBufferSource buffers, int light,
                                  EquipmentSlot slot, ItemStack stack, ArmorItem armor) {
        Minecraft client = Minecraft.getInstance();
        boolean innerLayer = slot == EquipmentSlot.LEGS;
        ArmorMaterial material = armor.getMaterial();
        ResourceLocation base = armorTexture(material, innerLayer, false);
        if (base == null || (!(material instanceof ArmorMaterials) && client.getResourceManager().getResource(base).isEmpty())) return;

        int color = armor instanceof DyeableLeatherItem dyeable ? dyeable.getColor(stack) : 0xffffff;
        drawArmorMesh(pose, tickDelta, x, y, z, poseStack, buffers.getBuffer(RenderType.armorCutoutNoCull(base)), light, slot, color);
        if (armor instanceof DyeableLeatherItem) {
            ResourceLocation overlay = armorTexture(material, innerLayer, true);
            if (client.getResourceManager().getResource(overlay).isPresent()) {
                drawArmorMesh(pose, tickDelta, x, y, z, poseStack,
                        buffers.getBuffer(RenderType.armorCutoutNoCull(overlay)), light, slot, 0xffffff);
            }
        }
        ArmorTrim trim = ArmorTrim.getTrim(entity.level().registryAccess(), stack).orElse(null);
        if (trim != null) {
            ResourceLocation trimId = innerLayer ? trim.innerTexture(material) : trim.outerTexture(material);
            var atlas = client.getModelManager().getAtlas(Sheets.ARMOR_TRIMS_SHEET);
            VertexConsumer pattern = atlas.getSprite(trimId).wrap(buffers.getBuffer(Sheets.armorTrimsSheet()));
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack, pattern, light, slot, 0xffffff);
        }
        if (stack.hasFoil()) {
            drawArmorMesh(pose, tickDelta, x, y, z, poseStack,
                    buffers.getBuffer(RenderType.armorEntityGlint()), light, slot, 0xffffff);
        }
    }

    private static ResourceLocation armorTexture(ArmorMaterial material, boolean innerLayer, boolean overlay) {
        ResourceLocation name = ResourceLocation.tryParse(material.getName());
        if (name == null) return null;
        return new ResourceLocation(name.getNamespace(), "textures/models/armor/" + name.getPath()
                + (innerLayer ? "_layer_2" : "_layer_1") + (overlay ? "_overlay.png" : ".png"));
    }

    private static void drawArmorMesh(PoseSource pose, float tickDelta, double x, double y, double z,
                                      PoseStack poseStack, VertexConsumer consumer, int light, EquipmentSlot slot, int color) {
        float red = ((color >> 16) & 255) / 255f;
        float green = ((color >> 8) & 255) / 255f;
        float blue = (color & 255) / 255f;
        boolean innerLayer = slot == EquipmentSlot.LEGS;
        int overlay = OverlayTexture.NO_OVERLAY;
        if (slot != EquipmentSlot.FEET) {
            poseStack.pushPose();
            try {
                boolean head = slot == EquipmentSlot.HEAD;
                placePart(pose, head ? Skeleton.HEAD : Skeleton.BODY, tickDelta, x, y, z, poseStack);
                ModelPart model = armorModel(innerLayer);
                model.getChild(head ? "head" : "body").render(poseStack, consumer, light, overlay, red, green, blue, 1);
                if (head) model.getChild("hat").render(poseStack, consumer, light, overlay, red, green, blue, 1);
            } finally {
                poseStack.popPose();
            }
        }
        if (slot != EquipmentSlot.HEAD) {
            LimbMesh.drawArmor(pose, tickDelta, x, y, z, poseStack, consumer, light, overlay,
                    slot == EquipmentSlot.CHEST, innerLayer, red, green, blue);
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
