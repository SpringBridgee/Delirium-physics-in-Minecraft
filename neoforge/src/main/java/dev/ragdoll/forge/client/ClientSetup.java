package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client registration: the corpse renderer, the 10 part model, stuck arrows on vanilla-drawn hosts. */
public final class ClientSetup {
    private ClientSetup() {}

    @EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void setup(FMLClientSetupEvent event) {
            ModLoadingContext.get().getActiveContainer().registerExtensionPoint(IConfigScreenFactory.class,
                    (container, parent) -> new RagdollOptionsScreen(parent));
        }

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(RagdollForge.COW_BODY.get(), CowBodyRenderer::new);
            event.registerEntityRenderer(RagdollForge.RAGDOLL.get(), RagdollRenderer::new);
            event.registerEntityRenderer(RagdollForge.DROPPED_WEAPON.get(), DroppedWeaponRenderer::new);
        }

        @SubscribeEvent
        public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
            event.registerLayerDefinition(RagdollModel.LAYER, RagdollModel::create);
            event.registerLayerDefinition(RagdollModel.SKELETON_LAYER, RagdollModel::createSkeleton);
        }

        @SubscribeEvent
        @SuppressWarnings({"unchecked", "rawtypes"})
        public static void addLayers(EntityRenderersEvent.AddLayers event) {
            for (EntityType<?> type : BodyManager.HOST_TYPES) {
                EntityRenderer<?> renderer = event.getRenderer((EntityType) type);
                if (renderer instanceof LivingEntityRenderer<?, ?> living && (living.getModel() instanceof HumanoidModel<?> || living.getModel() instanceof IllagerModel<?>)) {
                    ((LivingEntityRenderer) living).addLayer(new StuckArrowsLayer((LivingEntityRenderer) living));
                }
            }
        }
    }

    @EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT)
    public static final class GameEvents {
        private GameEvents() {}

        @SubscribeEvent
        public static void renderBlood(net.neoforged.neoforge.client.event.RenderLevelStageEvent event) {
            if (!ShaderPass.shadows()) ClientBlood.render(event);
        }

        @SubscribeEvent
        public static void gravityInput(InputEvent.InteractionKeyMappingTriggered event) {
            Minecraft mc = Minecraft.getInstance();
            ClientGravityGun.input(event, mc);
            if (event.isCanceled() || !event.isUseItem() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                    || !dev.ragdoll.forge.CorpseEquipmentOptions.rightClickPickup()) return;
            var player = mc.player;
            if (player == null || player.isSpectator()
                    || !player.connection.hasChannel(dev.ragdoll.forge.net.Net.PickUpItem.TYPE)
                    || dev.ragdoll.forge.body.ItemPickup.aimedAt(player) == null) return;
            event.setCanceled(true);
            event.setSwingHand(false);
            player.connection.send(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot(
                    player.getYRot(), player.getXRot(), player.onGround()));
            dev.ragdoll.forge.net.Net.toServer(new dev.ragdoll.forge.net.Net.PickUpItem());
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            ClientGravityGun.tick(mc);
            if (mc.level != null && !mc.isPaused()) {
                ClientBodies.tick(mc.level);
                ClientNet.tickItems();
                ClientBlood.tick(mc.level);
            }
        }

        @SubscribeEvent
        public static void leave(EntityLeaveLevelEvent event) {
            if (event.getLevel().isClientSide()) { ClientBodies.remove(event.getEntity().getId());
                BodyBlood.remove(event.getEntity().getId());
                ClientWounds.remove(event.getEntity().getId());
                ClientNet.removeItem(event.getEntity().getId());
                if (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item) ItemModelBounds.remove(item);
                if (event.getEntity() instanceof LivingEntity living) {
                    AnimatedPose.remove(living);
                    RunPose.remove(living);
                    dev.ragdoll.forge.body.AnimationCombat.remove(living);
                }
            }
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientGravityGun.clear();
            ClientBodies.clear();
            ClientNet.clearItems();
            ItemModelBounds.clear();
            AnimatedPose.clear();
            RunPose.clear();
            ClientWounds.clear();
            ClientBlood.clear();
            BodyBlood.clear();
        }
    }

    /** Keeps the generic signature honest for the layer above. */
    static <T extends LivingEntity> void unused(T t) {}

}
