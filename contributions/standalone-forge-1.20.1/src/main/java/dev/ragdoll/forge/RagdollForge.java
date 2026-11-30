package dev.ragdoll.forge;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmSystem;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType.Builder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod("activeragdoll")
public class RagdollForge {
   public static final String MOD_ID = "activeragdoll";
   public static final Logger LOG = LoggerFactory.getLogger("activeragdoll");
   private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "activeragdoll");
   public static final RegistryObject<EntityType<RagdollEntity>> RAGDOLL = ENTITY_TYPES.register(
      "ragdoll", () -> Builder.of(RagdollEntity::new, MobCategory.MISC).sized(0.6F, 0.6F).clientTrackingRange(8).updateInterval(1).noSummon().build("ragdoll")
   );

   public RagdollForge() {
      IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
      ENTITY_TYPES.register(modBus);
      modBus.addListener(this::setup);
      BodyManager.register(MinecraftForge.EVENT_BUS);
      MinecraftForge.EVENT_BUS.addListener(RagdollForge::registerCommands);
      Tacz.register(MinecraftForge.EVENT_BUS);
   }

   private void setup(FMLCommonSetupEvent event) {
      Net.register();
      event.enqueueWork(RagdollForge::selfTest);
      LOG.info("Active Ragdoll (Forge) loaded{}", Tacz.loaded() ? " with TACZ gun reactions" : "");
   }

   private static void selfTest() {
      long t0 = System.nanoTime();
      NmSystem nm = BodyManager.nm();
      if (nm != null) {
         LOG.info(
            "Delirium Physics {} ready (GTA IV unlocked, body fitted, scale {}, {} ms). Rig check: {}",
            new Object[]{nm.lib.nm_version(), nm.scale, (System.nanoTime() - t0) / 1000000L, nm.rigReport()}
         );
      }

      if (nm != null) {
         LOG.info(
            "Get-up: {}",
            nm.clips != null
               ? "GTA IV clips (get_up / get_up_back) from nm/getup.txt"
               : "own keyframes (nm/getup.txt missing: run tools/getup-export on your GTA IV folder)"
         );
      }
   }

   public static void onDeath(LivingEntity entity, DamageSource source) {
      if (entity instanceof net.minecraft.world.entity.Mob mob && dev.ragdoll.forge.body.HostTypes.profile(mob) != null && !mob.isBaby()) {
         if (entity.level() instanceof ServerLevel level) {
            if (BodyManager.onDeath(entity, source, level)) {
               entity.setInvisible(true);

               for (EquipmentSlot slot : EquipmentSlot.values()) {
                  entity.setItemSlot(slot, ItemStack.EMPTY);
               }
            }
         }
      }
   }

   private static int shove(ServerPlayer player, double strength) {
      Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
      if (look.lengthSqr() < 1.0E-4) {
         look = new Vec3(0.0, 0.0, 1.0);
      }

      look = look.normalize();
      int n = BodyManager.shoveNear(player.serverLevel(), player.position().add(look.scale(2.0)), look, strength, player.getEyePosition());
      player.displayClientMessage(Component.literal("Shoved " + n + " bodies (" + (int)strength + ")"), true);
      return n;
   }

   private static void registerCommands(RegisterCommandsEvent event) {
      event.getDispatcher()
         .register(
            (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("ragdoll")
                        .requires(src -> src.hasPermission(2)))
                     .executes(ctx -> {
                        ServerPlayer player = ((CommandSourceStack)ctx.getSource()).getPlayerOrException();
                        Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
                        if (look.lengthSqr() < 1.0E-4) {
                           look = new Vec3(0.0, 0.0, 1.0);
                        }

                        Vec3 pos = player.position().add(look.normalize().scale(3.0));
                        RagdollEntity r = new RagdollEntity((EntityType<? extends RagdollEntity>)RAGDOLL.get(), player.serverLevel());
                        if (!r.initDummy(pos.x, player.getY(), pos.z, player.getYRot() + 180.0F)) {
                           ((CommandSourceStack)ctx.getSource())
                              .sendFailure(Component.literal("Delirium Physics is not available: see the log and config/activeragdoll"));
                           return 0;
                        } else {
                           player.serverLevel().addFreshEntity(r);
                           return 1;
                        }
                     }))
                  .then(
                     ((LiteralArgumentBuilder)Commands.literal("shove")
                           .then(
                              Commands.argument("strength", DoubleArgumentType.doubleArg(0.0, 1000.0))
                                 .executes(ctx -> shove(((CommandSourceStack)ctx.getSource()).getPlayerOrException(), DoubleArgumentType.getDouble(ctx, "strength")))
                           ))
                        .executes(ctx -> shove(((CommandSourceStack)ctx.getSource()).getPlayerOrException(), 60.0))
                  ))
               .then(Commands.literal("clear").executes(ctx -> {
                  int n = 0;

                  for (ServerLevel w : ((CommandSourceStack)ctx.getSource()).getServer().getAllLevels()) {
                     for (RagdollEntity r : w.getEntities(EntityTypeTest.forClass(RagdollEntity.class), e -> true)) {
                        r.discard();
                        n++;
                     }
                  }

                  int count = n;
                  ((CommandSourceStack)ctx.getSource()).sendSuccess(() -> Component.literal("Removed " + count + " ragdolls"), false);
                  return n;
               }))
         );
   }
}
