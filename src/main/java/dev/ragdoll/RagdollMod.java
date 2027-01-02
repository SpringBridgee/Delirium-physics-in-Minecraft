package dev.ragdoll;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.ragdoll.body.BodyManager;
import dev.ragdoll.entity.RagdollEntity;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RagdollMod implements ModInitializer {
    public static final String MOD_ID = "activeragdoll";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    /** S2C: ragdoll part transforms. */
    public static final Identifier STATE_PACKET = new Identifier(MOD_ID, "state");
    /** S2C: draw this entity with its own animations again. */
    public static final Identifier DROP_PACKET = new Identifier(MOD_ID, "drop");
    /** S2C: the arrows stuck in an entity. */
    public static final Identifier WOUNDS_PACKET = new Identifier(MOD_ID, "wounds");

    public static final EntityType<RagdollEntity> RAGDOLL = Registry.register(
            Registries.ENTITY_TYPE,
            new Identifier(MOD_ID, "ragdoll"),
            EntityType.Builder.<RagdollEntity>create(RagdollEntity::new, SpawnGroup.MISC)
                    .setDimensions(0.6f, 0.6f)
                    .maxTrackingRange(8)
                    .trackingTickInterval(1)
                    .disableSummon()
                    .build("ragdoll"));

    @Override
    public void onInitialize() {
        ServerLivingEntityEvents.AFTER_DEATH.register(RagdollMod::onDeath);
        BodyManager.register();
        registerCommands();
        selfTest();
        LOG.info("Active Ragdoll loaded");
    }

    /** Starts Delirium once so a missing game / file / library shows up in the log at once. */
    private static void selfTest() {
        long t0 = System.nanoTime();
        dev.ragdoll.nm.NmSystem nm = BodyManager.nm();
        if (nm != null) LOG.info("Delirium Physics {} ready (GTA IV unlocked, body fitted, scale {}, {} ms). Rig check: {}",
                nm.lib.nm_version(), nm.scale, (System.nanoTime() - t0) / 1_000_000, nm.rigReport());
        if (nm != null) LOG.info("Get-up: {}", nm.clips != null ? nm.clips.description() : "built-in keyframes");
    }

    private static void onDeath(LivingEntity entity, DamageSource source) {
        if (!BodyManager.HOST_TYPES.contains(entity.getType())) return;
        if (!(entity.getWorld() instanceof ServerWorld world)) return;

        // the body keeps falling from exactly where it was, as a corpse
        if (!BodyManager.onDeath(entity, source, world)) return;

        // Hide the vanilla corpse (it still runs its 20 tick death timer for XP/particles).
        entity.setInvisible(true);
        for (EquipmentSlot slot : EquipmentSlot.values()) entity.equipStack(slot, ItemStack.EMPTY);
    }

    /** Shoves physics bodies within 6 blocks of the point 2 blocks in front of the player. */
    private static int shove(ServerPlayerEntity player, double strength) {
        Vec3d look = player.getRotationVector().multiply(1, 0, 1);
        if (look.lengthSquared() < 1e-4) look = new Vec3d(0, 0, 1);
        look = look.normalize();
        int n = BodyManager.shoveNear(player.getServerWorld(), player.getPos().add(look.multiply(2)), look, strength, player.getEyePos());
        player.sendMessage(Text.literal("Shoved " + n + " bodies ("+ (int) strength + ")"), true);
        return n;
    }

    private static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("ragdoll")
                        .requires(src -> src.hasPermissionLevel(2))
                        .executes(ctx -> {
                            ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
                            Vec3d look = player.getRotationVector().multiply(1, 0, 1);
                            if (look.lengthSquared() < 1e-4) look = new Vec3d(0, 0, 1);
                            Vec3d pos = player.getPos().add(look.normalize().multiply(3));
                            RagdollEntity r = new RagdollEntity(RAGDOLL, player.getServerWorld());
                            if (!r.initDummy(pos.x, player.getY(), pos.z, player.getYaw() + 180f)) {
                                ctx.getSource().sendError(Text.literal("Delirium Physics is not available: see the log and config/activeragdoll"));
                                return 0;
                            }
                            player.getServerWorld().spawnEntity(r);
                            return 1;
                        })
                        .then(CommandManager.literal("shove")
                                .then(CommandManager.argument("strength", DoubleArgumentType.doubleArg(0, 1000))
                                        .executes(ctx -> shove(ctx.getSource().getPlayerOrThrow(), DoubleArgumentType.getDouble(ctx, "strength"))))
                                .executes(ctx -> shove(ctx.getSource().getPlayerOrThrow(), 60)))
                        .then(CommandManager.literal("clear").executes(ctx -> {
                            int n = 0;
                            for (ServerWorld w : ctx.getSource().getServer().getWorlds()) {
                                for (RagdollEntity r : w.getEntitiesByType(RAGDOLL, e -> true)) {
                                    r.discard();
                                    n++;
                                }
                            }
                            int count = n;
                            ctx.getSource().sendFeedback(() -> Text.literal("Removed " + count + " ragdolls"), false);
                            return n;
                        }))));
    }
}
