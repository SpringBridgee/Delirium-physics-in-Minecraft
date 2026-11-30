package dev.ragdoll.forge.client;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut;
import net.minecraftforge.client.event.EntityRenderersEvent.AddLayers;
import net.minecraftforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions;
import net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

public final class ClientSetup {
   private ClientSetup() {
   }

   static <T extends LivingEntity> void unused(T t) {
   }

   @EventBusSubscriber(
      modid = "activeragdoll",
      value = {Dist.CLIENT},
      bus = Bus.FORGE
   )
   public static final class GameEvents {
      private GameEvents() {
      }

      @SubscribeEvent
      public static void tick(ClientTickEvent event) {
         if (event.phase == Phase.END) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && !mc.isPaused()) {
               ClientBodies.tick(mc.level);
            }
         }
      }

      @SubscribeEvent
      public static void leave(EntityLeaveLevelEvent event) {
         if (event.getLevel().isClientSide()) {
            ClientBodies.remove(event.getEntity().getId());
            if(event.getEntity() instanceof LivingEntity living) RunPose.remove(living);
         }
      }

      @SubscribeEvent
      public static void loggedOut(LoggingOut event) {
         ClientBodies.clear();
         ClientWounds.clear();
         CombatPose.clear();
      }
   }

   @EventBusSubscriber(
      modid = "activeragdoll",
      value = {Dist.CLIENT},
      bus = Bus.MOD
   )
   public static final class ModEvents {
      private ModEvents() {
      }

      @SubscribeEvent
      public static void renderers(RegisterRenderers event) {
         event.registerEntityRenderer((EntityType)RagdollForge.RAGDOLL.get(), RagdollRenderer::new);
      }

      @SubscribeEvent
      public static void layers(RegisterLayerDefinitions event) {
         event.registerLayerDefinition(RagdollModel.LAYER, RagdollModel::create);
      }

      @SubscribeEvent
      public static void addLayers(AddLayers event) {
          for (EntityType<? extends net.minecraft.world.entity.Mob> type : dev.ragdoll.forge.body.HostTypes.types()) {
            EntityRenderer<?> renderer = event.getRenderer((EntityType)type);
            if (renderer instanceof LivingEntityRenderer<?, ?> living && living.getModel() instanceof HumanoidModel) {
               living.addLayer(new StuckArrowsLayer(living));
            }
         }
      }
   }
}
