package dev.ragdoll.forge;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.net.Net;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(RagdollForge.MOD_ID)
public class RagdollForge {
    public static final String MOD_ID = "activeragdoll";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD_ID);

    public static final RegistryObject<EntityType<RagdollEntity>> RAGDOLL = ENTITY_TYPES.register("ragdoll", () ->
            EntityType.Builder.<RagdollEntity>of(RagdollEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .noSummon()
                    .build("ragdoll"));

    public RagdollForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITY_TYPES.register(modBus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, RagdollOptions.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, BloodOptions.CLIENT);
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, BloodOptions.SERVER);
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, AnimationOptions.SERVER, "activeragdoll-animation-server.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, DismembermentOptions.SERVER, "activeragdoll-dismemberment-server.toml");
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

    /** Starts Delirium once so a missing game / file / library shows up in the log at once. */
    private static void selfTest() {
        long t0 = System.nanoTime();
        dev.ragdoll.nm.NmSystem nm = BodyManager.nm();
        if (nm != null) LOG.info("Delirium Physics {} ready (GTA IV unlocked, body fitted, scale {}, {} ms). Rig check: {}",
                nm.lib.nm_version(), nm.scale, (System.nanoTime() - t0) / 1_000_000, nm.rigReport());
        if (nm != null) LOG.info("Get-up: {}", nm.clips != null
                ? "GTA IV clips (get_up / get_up_back) from nm/getup.txt"
                : "own keyframes (nm/getup.txt missing: run tools/getup-export on your GTA IV folder)");
    }

    /** From LivingEntity.die, after vanilla dropped the loot (as Fabric's AFTER_DEATH). */
    public static void onDeath(LivingEntity entity, DamageSource source) {
        if (!BodyManager.HOST_TYPES.contains(entity.getType())) return;
        if (!(entity.level() instanceof ServerLevel level)) return;

        // the body keeps falling from exactly where it was, as a corpse
        if (!BodyManager.onDeath(entity, source, level)) return;

        // Hide the vanilla corpse (it still runs its 20 tick death timer for XP/particles).
        entity.setInvisible(true);
        for (EquipmentSlot slot : EquipmentSlot.values()) entity.setItemSlot(slot, ItemStack.EMPTY);
    }

    /** Shoves physics bodies within 6 blocks of the point 2 blocks in front of the player. */
    private static int shove(ServerPlayer player, double strength) {
        Vec3 look = player.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        look = look.normalize();
        int n = BodyManager.shoveNear(player.serverLevel(), player.position().add(look.scale(2)), look, strength, player.getEyePosition());
        player.displayClientMessage(Component.literal("Shoved " + n + " bodies (" + (int) strength + ")"), true);
        return n;
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ragdoll")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    Vec3 look = player.getLookAngle().multiply(1, 0, 1);
                    if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
                    Vec3 pos = player.position().add(look.normalize().scale(3));
                    RagdollEntity r = new RagdollEntity(RAGDOLL.get(), player.serverLevel());
                    if (!r.initDummy(pos.x, player.getY(), pos.z, player.getYRot() + 180f)) {
                        ctx.getSource().sendFailure(Component.literal("Delirium Physics is not available: see the log and config/activeragdoll"));
                        return 0;
                    }
                    player.serverLevel().addFreshEntity(r);
                    return 1;
                })
                .then(Commands.literal("shove")
                        .then(Commands.argument("strength", DoubleArgumentType.doubleArg(0, 1000))
                                .executes(ctx -> shove(ctx.getSource().getPlayerOrException(), DoubleArgumentType.getDouble(ctx, "strength"))))
                        .executes(ctx -> shove(ctx.getSource().getPlayerOrException(), 60)))
                .then(Commands.literal("clear").executes(ctx -> {
                    int n = 0;
                    for (ServerLevel w : ctx.getSource().getServer().getAllLevels()) {
                        for (RagdollEntity r : w.getEntities(RAGDOLL.get(), e -> true)) {
                            r.discard();
                            n++;
                        }
                    }
                    int count = n;
                    ctx.getSource().sendSuccess(() -> Component.literal("Removed " + count + " ragdolls"), false);
                    return n;
                })));
    }
}
