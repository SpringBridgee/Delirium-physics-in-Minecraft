package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ragdoll.forge.body.CorpseEquipment;
import dev.ragdoll.forge.body.ItemMerging;
import dev.ragdoll.forge.body.ItemPhysics;
import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Quaternionf;

public final class DroppedWeaponRenderer extends EntityRenderer<DroppedWeaponEntity> {
    private final ItemRenderer items;

    public DroppedWeaponRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemRenderer();
        shadowRadius = .21f;
    }

    @Override
    public void render(DroppedWeaponEntity entity, float yaw, float delta, PoseStack matrices,
                       MultiBufferSource buffers, int light) {
        if (!renderPhysical(items, entity, delta, matrices, buffers, light)) {
            matrices.pushPose();
            try {
                matrices.translate(0, .05, 0);
                if (!ItemPhysics.isTaczGun(entity.getItem())) matrices.mulPose(Axis.XP.rotationDegrees(90));
                renderHeldModel(items, entity, null, matrices, buffers, light);
            } finally {
                matrices.popPose();
            }
        }
        super.render(entity, yaw, delta, matrices, buffers, light);
    }

    public static boolean renderPhysical(ItemRenderer items, ItemEntity entity, float delta, PoseStack matrices,
                                         MultiBufferSource buffers, int light) {
        if (!ItemPhysics.enabled(entity)) return false;
        var state = ItemPhysics.state(entity);
        if (state == null) return false;
        state.ensureProvisionalClientPose(entity);
        if (!state.active() || state.shape() == null) return false;
        matrices.pushPose();
        try {
            var center = state.center(delta);
            matrices.translate(center.x - Mth.lerp((double) delta, entity.xOld, entity.getX()),
                    center.y - Mth.lerp((double) delta, entity.yOld, entity.getY()),
                    center.z - Mth.lerp((double) delta, entity.zOld, entity.getZ()));
            matrices.mulPose(state.orientation(delta));
            renderHeldModel(items, entity, state.shape(), matrices, buffers, light);
        } finally {
            matrices.popPose();
        }
        return true;
    }

    private static void renderHeldModel(ItemRenderer items, ItemEntity entity, ItemPhysics.Shape shape,
                                        PoseStack pose, MultiBufferSource buffers, int light) {
        var stack = entity.getItem();
        boolean gun = ItemPhysics.isTaczGun(stack);
        // TACZ intentionally suppresses its left-hand render pass.
        boolean left = EquipmentRenderer.renderLeft(entity instanceof DroppedWeaponEntity drop && drop.leftHand(), gun);
        float scale = entity instanceof DroppedWeaponEntity drop ? drop.handScale() : 1f;
        var context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        var model = items.getModel(stack, entity.level(), null, entity.getId());
        pose.scale(scale, scale, scale);
        if (shape != null) {
            Runnable draw = () -> {
                ItemModelBounds.align(entity, model, scale, left, gun, pose, (matrices, vertices) ->
                        renderModel(items, entity, model, context, left, gun, matrices, vertices, light));
                renderStackedModels(items, entity, model, context, left, gun, shape, pose, buffers, light);
            };
            if (gun) ItemModelBounds.withTaczMesh(draw);
            else draw.run();
        } else {
            renderModel(items, entity, model, context, left, gun, pose, buffers, light);
        }
    }

    private static void renderStackedModels(ItemRenderer items, ItemEntity entity, BakedModel model,
                                            ItemDisplayContext context, boolean left, boolean gun,
                                            ItemPhysics.Shape shape, PoseStack pose, MultiBufferSource buffers,
                                            int light) {
        var stack = entity.getItem();
        int copies = ItemMerging.renderStackCount(stack.getCount());
        if (copies <= 1) {
            renderModel(items, entity, model, context, left, gun, pose, buffers, light);
            return;
        }
        long seed = Item.getId(stack.getItem()) + stack.getDamageValue();
        RandomSource rand = RandomSource.create(seed);
        boolean blockLike = model.isGui3d() || shape.z() >= 0.20f;
        float stepZ = Mth.clamp(shape.z() * 0.25f, 0.010f, 0.018f);
        float spreadX = Math.min(0.07f, shape.x() * 0.20f);
        float spreadY = Math.min(0.05f, shape.y() * 0.14f);
        float spreadZ = Math.min(0.07f, shape.z() * 0.20f);
        for (int i = 0; i < copies; i++) {
            pose.pushPose();
            try {
                if (blockLike) {
                    if (i > 0) {
                        float ox = (rand.nextFloat() * 2f - 1f) * spreadX;
                        float oy = rand.nextFloat() * spreadY;
                        float oz = (rand.nextFloat() * 2f - 1f) * spreadZ;
                        pose.translate(ox, oy, oz);
                    }
                } else {
                    float oz = (i - (copies - 1) * 0.5f) * stepZ;
                    float ox = i == 0 ? 0f : (rand.nextFloat() * 2f - 1f) * Math.min(0.055f, shape.x() * 0.14f);
                    float oy = i == 0 ? 0f : (rand.nextFloat() * 2f - 1f) * Math.min(0.055f, shape.y() * 0.14f);
                    pose.translate(ox, oy, oz);
                }
                renderModel(items, entity, model, context, left, gun, pose, buffers, light);
            } finally {
                pose.popPose();
            }
        }
    }

    private static void renderModel(ItemRenderer items, ItemEntity entity, BakedModel model, ItemDisplayContext context,
                                    boolean left, boolean gun, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!gun) {
            var hand = model.getTransforms().getTransform(context);
            pose.mulPose(CorpseEquipment.canonicalOrientation(entity.getItem()));
            // Replace the hand's placement with the canonical rigid pose, keeping the authored scale.
            int sign = left ? -1 : 1;
            pose.mulPose(new Quaternionf().rotationXYZ(hand.rotation.x * Mth.DEG_TO_RAD,
                    sign * hand.rotation.y * Mth.DEG_TO_RAD, sign * hand.rotation.z * Mth.DEG_TO_RAD).conjugate());
            pose.translate(-sign * hand.translation.x, -hand.translation.y, -hand.translation.z);
        } else {
            pose.mulPose(Axis.XP.rotationDegrees(90));
        }
        items.render(entity.getItem(), context, left, pose, buffers, light, OverlayTexture.NO_OVERLAY, model);
    }

    @Override public ResourceLocation getTextureLocation(DroppedWeaponEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
