package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.mixin.TotemCheck;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The injury belongs to the living entity. Its native pose exists only while physics is in range. */
@Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID)
public final class TerminalInjury {
    static final String KEY = "ActiveRagdollTerminalInjury";
    static final int DURATION = 15 * 20;
    private static final int INTERVAL = 10;
    private static final float CHANCE = .35f;

    private TerminalInjury() {}

    static boolean active(Mob mob) {
        return mob.getPersistentData().contains(KEY, Tag.TAG_COMPOUND);
    }

    static boolean crossesThreshold(float health, float maxHealth, float loss) {
        float threshold = maxHealth * .25f;
        return health > 0 && health < threshold && health + loss >= threshold && Float.isFinite(loss);
    }

    /** Called after the actual health write, including Forge modifiers and absorption. */
    public static void hit(Mob mob, DamageSource source, float loss) {
        if (!(mob.level() instanceof ServerLevel level) || !crossesThreshold(mob.getHealth(), mob.getMaxHealth(), loss)
                || active(mob) || ImpactMaterial.skeletonModel(mob) || !traumatic(source)
                || BodyManager.nm() == null || mob.getRandom().nextFloat() >= CHANCE) return;
        CompoundTag state = new CompoundTag();
        state.putLong("HitTime", level.getGameTime());
        source.typeHolder().unwrapKey().ifPresent(key -> state.putString("Type", key.location().toString()));
        if (source.getEntity() != null) state.putUUID("Attacker", source.getEntity().getUUID());
        if (source.getDirectEntity() != null) state.putUUID("Direct", source.getDirectEntity().getUUID());
        mob.getPersistentData().put(KEY, state);
    }

    private static boolean traumatic(DamageSource source) {
        if (BodyManager.isPhysicalHit(source) || source.is(DamageTypes.FALL) || source.is(DamageTypes.FLY_INTO_WALL)) return true;
        var key = source.typeHolder().unwrapKey();
        if (key.isEmpty()) return false;
        ResourceLocation id = key.get().location();
        return RagdollForge.MOD_ID.equals(id.getNamespace())
                && ("wall_impact".equals(id.getPath()) || "ground_impact".equals(id.getPath()));
    }

    /** Caller is on the server thread, before any native steps have been submitted. */
    static void tick(BodyManager.Host host) {
        Mob mob = host.mob;
        if (!active(mob)) {
            if (host.terminalPose) host.react();
            return;
        }
        if (host.locomotion || host.body.phase == NmBody.Phase.GETUP || host.reachingForWound()) host.react();
        if (!host.impactOnFoot() || host.bracing || host.ledge != null
                || mob.isInWater() || mob.isOnFire() || GravityGun.isHeld(mob)) {
            if (host.terminalPose) host.react();
            return;
        }
        if (host.terminalPose) return;
        if (host.body.phase != NmBody.Phase.ACTIVE || !mob.onGround() && !host.body.fallen()) return;
        host.react();
        host.body.aimAt(null);
        // An older SDK may not implement this extra. Keep the native fall as the fallback.
        if (!startPose(mob, host.body)) host.body.catchFall();
        host.terminalPose = true;
    }

    static boolean startPose(Mob mob, NmBody body) {
        // Marks are stored in model pixels. Resolve them again after a reload or a fresh takeover.
        var data = mob.getPersistentData();
        long hitTime = data.getCompound(KEY).getLong("HitTime");
        var marks = data.getList(BloodMarks.KEY, Tag.TAG_COMPOUND);
        for (int i = marks.size() - 1; i >= 0; --i) {
            CompoundTag mark = marks.getCompound(i);
            int part = mark.getInt("Part");
            if (mark.getLong("Born") < hitTime || mark.getBoolean("Runoff") || part < 0 || part >= Skeleton.PARTS
                    || (body.severedMask() & (1 << part)) != 0) continue;
            double unit = body.size().part(part) / 16;
            double[] local = {-mark.getDouble("X") * unit, -mark.getDouble("Y") * unit, mark.getDouble("Z") * unit};
            return body.startGroundInjury(part, Bleeding.world(body.renderState(), part, local));
        }
        return body.startGroundInjury(-1, null);
    }

    @SubscribeEvent
    public static void livingTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity() instanceof Mob mob && mob.level() instanceof ServerLevel level && active(mob) && mob.isAlive())
            advance(mob, level);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void cancelledFinishingBlow(LivingDeathEvent event) {
        if (event.isCanceled() && event.getEntity() instanceof Mob mob && !mob.level().isClientSide
                && active(mob) && !mob.getPersistentData().getCompound(KEY).getBoolean("Completing")) {
            clear(mob);
        }
    }

    static void advance(Mob mob, ServerLevel level) {
        CompoundTag state = mob.getPersistentData().getCompound(KEY);
        int elapsed = state.getInt("Elapsed") + 1;
        if (elapsed < 1 || elapsed > DURATION) {
            clear(mob);
            return;
        }
        state.putInt("Elapsed", elapsed);
        if (elapsed % INTERVAL != 0) return;
        int left = DURATION - elapsed;
        float health = mob.getHealth();
        if (left > 0) {
            // Redistribute any intervening healing or damage across the remaining intervals.
            mob.setHealth(health * ((float) left / (left + INTERVAL)));
            return;
        }

        DamageSource source = source(level, state);
        mob.setHealth(0);
        try {
            if (((TotemCheck) mob).activeragdoll$tryTotem(source)) return;
            // The original hit is older than vanilla's 100-tick player kill-credit window.
            if (source.getEntity() instanceof LivingEntity attacker) mob.setLastHurtByMob(attacker);
            if (source.getEntity() instanceof Player player) mob.setLastHurtByPlayer(player);
            state.putBoolean("Completing", true);
            mob.die(source);
        } finally {
            // Accepted deaths clear this marker in the corpse handoff. A cancelled death can
            // leave health at zero, or supply its own revived health which must be preserved.
            if (active(mob)) {
                clear(mob);
                if (!mob.isRemoved() && mob.getHealth() <= 0) mob.setHealth(health);
            }
        }
    }

    private static DamageSource source(ServerLevel level, CompoundTag state) {
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        ResourceLocation id = ResourceLocation.tryParse(state.getString("Type"));
        var type = id != null && registry.containsKey(id) ? ResourceKey.create(Registries.DAMAGE_TYPE, id) : DamageTypes.GENERIC;
        Entity attacker = resolve(level, state, "Attacker");
        Entity direct = resolve(level, state, "Direct");
        return new DamageSource(registry.getHolderOrThrow(type), direct, attacker);
    }

    private static Entity resolve(ServerLevel level, CompoundTag state, String key) {
        if (!state.hasUUID(key)) return null;
        var id = state.getUUID(key);
        Entity entity = level.getEntity(id);
        return entity != null ? entity : level.getServer().getPlayerList().getPlayer(id);
    }

    /** Only our own bleed-out must suppress replaying the original hit. A real finishing blow wins. */
    public static boolean clear(Mob mob) {
        var data = mob.getPersistentData();
        boolean completing = data.getCompound(KEY).getBoolean("Completing");
        data.remove(KEY);
        return completing;
    }
}
