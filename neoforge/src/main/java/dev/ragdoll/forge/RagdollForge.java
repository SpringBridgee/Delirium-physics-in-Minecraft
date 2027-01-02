package dev.ragdoll.forge;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.entity.CowBodyEntity;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmSystem;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


@Mod(RagdollForge.MOD_ID)
public class RagdollForge {
    public static final String MOD_ID = "activeragdoll";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(BuiltInRegistries.ITEM, MOD_ID);
    public static final DeferredHolder<Item, GravityGunItem> GRAVITY_GUN = ITEMS.register("gravity_gun", GravityGunItem::new);

    public static final DeferredHolder<EntityType<?>, EntityType<dev.ragdoll.forge.entity.DroppedWeaponEntity>> DROPPED_WEAPON = ENTITY_TYPES.register("dropped_weapon", () ->
            EntityType.Builder.<dev.ragdoll.forge.entity.DroppedWeaponEntity>of(dev.ragdoll.forge.entity.DroppedWeaponEntity::new, MobCategory.MISC)
                    .sized(.25f,.25f).clientTrackingRange(8).updateInterval(1).build("dropped_weapon"));

    public static final DeferredHolder<EntityType<?>, EntityType<CowBodyEntity>> COW_BODY = ENTITY_TYPES.register("cow_body", () ->
            EntityType.Builder.<CowBodyEntity>of(CowBodyEntity::new, MobCategory.MISC)
                    .sized(1.6f, 1.2f).clientTrackingRange(10).updateInterval(1)
                    .noSave().noSummon().build("cow_body"));

    public static final DeferredHolder<EntityType<?>, EntityType<RagdollEntity>> RAGDOLL = ENTITY_TYPES.register("ragdoll", () ->
            EntityType.Builder.<RagdollEntity>of(RagdollEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .noSummon()
                    .build("ragdoll"));

    public RagdollForge(IEventBus modBus, ModContainer container) {
        ENTITY_TYPES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (CreativeModeTabs.TOOLS_AND_UTILITIES.equals(event.getTabKey())) event.accept(GRAVITY_GUN.get());
        });
        container.registerConfig(ModConfig.Type.COMMON, RagdollOptions.SPEC);
        container.registerConfig(ModConfig.Type.SERVER, CorpseEquipmentOptions.SERVER, "activeragdoll-equipment-server.toml");
        container.registerConfig(ModConfig.Type.CLIENT, BloodOptions.CLIENT);
        container.registerConfig(ModConfig.Type.CLIENT, CompatOptions.CLIENT, "activeragdoll-compat-client.toml");
        container.registerConfig(ModConfig.Type.SERVER, CompatOptions.SERVER, "activeragdoll-compat-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, BloodOptions.SERVER);
        container.registerConfig(ModConfig.Type.SERVER, AnimationOptions.SERVER, "activeragdoll-animation-server.toml");
        container.registerConfig(ModConfig.Type.SERVER, DismembermentOptions.SERVER, "activeragdoll-dismemberment-server.toml");
        modBus.addListener(Net::register);
        modBus.addListener(this::setup);
        BodyManager.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(CowBodyEntity::damaged);
        NeoForge.EVENT_BUS.addListener(CowBodyEntity::livingTick);
        NeoForge.EVENT_BUS.addListener(CowBodyEntity::knockback);
        NeoForge.EVENT_BUS.addListener(RagdollForge::registerCommands);
        Tacz.register(NeoForge.EVENT_BUS);
    }

    private void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(RagdollForge::selfTest);
        LOG.info("Active Ragdoll (NeoForge) loaded{}", Tacz.loaded() ? " with TACZ gun reactions" : "");
    }

    /** Check the selected physics profile and native library during setup. */
    private static void selfTest() {

        long t0 = System.nanoTime();
        NmSystem nm = BodyManager.nm();
        if (nm != null) logPhysicsReady(nm, t0);
    }

    private static void logPhysicsReady(NmSystem nm, long t0) {
        LOG.info("Delirium Physics {} ready ({}, body fitted, scale {}, {} ms). Rig check: {}",
                nm.lib.nm_version(), nm.standalone ? "standalone" : "local GTA IV", nm.scale,
                (System.nanoTime() - t0) / 1_000_000, nm.rigReport());
        LOG.info("Get-up: {}", nm.clips != null ? nm.clips.description() : "built-in keyframes");
    }

    public static boolean enablePhysicsAfterExport() {
        // A running SDK owns process-wide settings, character and live agents.
        if (NmSystem.usingStandalone()) return false;
        long t0 = System.nanoTime();
        try {
            logPhysicsReady(NmSystem.retryAfterSetup(BodyManager.configDir()), t0);
            return true;
        } catch (RuntimeException | LinkageError error) {
            LOG.error("Delirium Physics could not start after GTA IV export", error);
            return false;
        }
    }

    /** Confirmed death, before equipment drops, with an idempotent die-tail fallback. */
    public static void onDeath(LivingEntity entity, DamageSource source) {
        if (entity.getPersistentData().getBoolean("RagdollCorpseCreated")) return;
        if (!(entity.level() instanceof ServerLevel level)) return;
        if (entity instanceof net.minecraft.world.entity.animal.Cow cow && CowBodyEntity.died(cow, level, source)) {
            // Keep vanilla loot and XP. Only the visible body changes ownership.
            entity.getPersistentData().putBoolean("RagdollCorpseCreated", true);
            Net.toTracking(entity, new Net.CorpseCreated(entity.getId()));
            entity.setInvisible(true);
            return;
        }
        if (dev.ragdoll.forge.body.HostTypes.profile(entity) == null) return;

        // the body keeps falling from exactly where it was, as a corpse
        if (!BodyManager.onDeath(entity, source, level)) return;
        entity.getPersistentData().putBoolean("RagdollCorpseCreated", true);

        // Hide the vanilla corpse (it still runs its 20 tick death timer for XP/particles).
        dev.ragdoll.forge.net.Net.toTracking(entity, new dev.ragdoll.forge.net.Net.CorpseCreated(entity.getId()));
        entity.setInvisible(true);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (slot != EquipmentSlot.BODY) entity.setItemSlot(slot, ItemStack.EMPTY);
            }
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
                        for (CowBodyEntity cow : w.getEntities(COW_BODY.get(), CowBodyEntity::isCorpse)) {
                            cow.discard();
                            n++;
                        }
                        for (RagdollEntity r : w.getEntities(RAGDOLL.get(), e -> true)) {
                            if (!r.dropRemainingEquipment()) continue;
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
