package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager.Host;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.nm.NmBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Correlates vanilla fall damage with the native contact for the same landing. */
final class TerrainImpacts {
    private static final int IMPACT_COOLDOWN = 6;
    private static final ResourceKey<DamageType> WALL_IMPACT = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(RagdollForge.MOD_ID, "wall_impact"));
    private static final ResourceKey<DamageType> GROUND_IMPACT = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(RagdollForge.MOD_ID, "ground_impact"));

    private int lastTerrainImpact = -IMPACT_COOLDOWN;
    private int lastGroundImpact = -IMPACT_COOLDOWN;
    private int lastVanillaFall = -IMPACT_COOLDOWN;
    private NmBody.StaticImpact pending;
    private float pendingScale;

    boolean alreadyLanded(int tick) { return tick - lastGroundImpact < IMPACT_COOLDOWN; }

    static boolean matches(DamageSource source) {
        return source.is(WALL_IMPACT) || source.is(GROUND_IMPACT);
    }

    // mob.hurt calls back synchronously. Use the same contact and material scale
    // that produced the accepted damage, even if an event handler changed the block.
    void damageApplied(Host host, float amount) {
        if (pending == null) return;
        ImpactWounds.terrain(host.mob, host.body, pending, amount);
        severOnTerrainImpact(host.mob, host.body, pending, pendingScale);
    }

    void vanillaFall(Host host, float amount) {
        Mob mob = host.mob;
        lastVanillaFall = mob.tickCount;
        var contact = ImpactWounds.fall(mob, host.body, mob.position(), amount);
        if (contact != null && amount >= 14) {
            // Vanilla can settle a lethal fall before the next native step.
            Dismemberment.impact(mob, host.body, contact.part(), mob.position(), Dismemberment.EXTREME_IMPACT_SPEED);
        }
    }

    void apply(ServerLevel level, Host host) {
        Mob mob = host.mob;
        if (host.body.phase != NmBody.Phase.ACTIVE || mob.tickCount - lastTerrainImpact < IMPACT_COOLDOWN) return;
        var impact = host.body.takeStaticImpact();
        if (impact == null) return;
        if (!mob.isInWater() && !host.body.floating()) {
            PhysicsSounds.ragdollStaticImpact(level, mob, impact);
        }
        boolean ground = impact.normal()[1] > .55;
        float scale = groundImpactScale(mob, host.body, impact);
        if (scale == 0) return;
        if (ground && mob.tickCount - lastVanillaFall < IMPACT_COOLDOWN) {
            // Vanilla already applied this landing's damage and bruising. The native event still knows which limb hit.
            severOnTerrainImpact(mob, host.body, impact, scale);
            lastTerrainImpact = mob.tickCount;
            return;
        }
        float damage = impact.damage() * mob.getMaxHealth() / 200;
        if (impact.approachSpeed() >= Dismemberment.EXTREME_IMPACT_SPEED && scale == 1) damage = Math.max(1, damage);
        if (damage < .1f) {
            if (!ground) host.impacts.wall(level, host, impact);
            return;
        }
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ground ? GROUND_IMPACT : WALL_IMPACT);
        pending = impact;
        pendingScale = scale;
        try {
            if (!mob.hurt(new DamageSource(type), damage * scale)) return;
        } finally {
            pending = null;
        }
        lastTerrainImpact = mob.tickCount;
        if (ground) {
            lastGroundImpact = mob.tickCount;
            mob.fallDistance = 0;
        }
        if (mob.isAlive() && host.current()) {
            boolean wall = !ground && host.impacts.canHitWall(host, impact);
            if (wall) host.reactFromWalk();
            else host.react();
            if (wall) host.impacts.wall(level, host, impact);
        }
    }

    private static float groundImpactScale(Entity owner, NmBody body, NmBody.StaticImpact impact) {
        Vec3 normal = HostEnvironment.vector(impact.normal());
        if (normal.y <= .55) return 1;
        if (impact.approachSpeed() < 7 || owner.isInWater() || body.floating()) return 0;
        Vec3 surface = HostEnvironment.vector(impact.point()).subtract(normal.scale(.06));
        var block = owner.level().getBlockState(BlockPos.containing(surface));
        if (block.is(Blocks.SLIME_BLOCK) || block.is(Blocks.POWDER_SNOW)) return 0;
        if (block.is(Blocks.HAY_BLOCK)) return .2f;
        return block.is(BlockTags.BEDS) ? .5f : 1;
    }

    private static void severOnTerrainImpact(Entity owner, NmBody body, NmBody.StaticImpact impact, float scale) {
        if (impact.approachSpeed() * scale < Dismemberment.EXTREME_IMPACT_SPEED) return;
        Dismemberment.impact(owner, body, body.impactRenderPart(impact.nativePart()),
                HostEnvironment.vector(impact.point()), impact.approachSpeed() * scale);
    }

    static boolean corpse(RagdollEntity corpse, NmBody body) {
        var impact = body.takeStaticImpact();
        if (impact == null) return false;
        if (corpse.level() instanceof ServerLevel sl && !corpse.isInWater() && !body.floating()
                && corpse.markImpactSound(7)) {
            PhysicsSounds.ragdollStaticImpact(sl, corpse, impact);
        }
        float scale = groundImpactScale(corpse, body, impact);
        if (scale == 0 || impact.damage() < 1 && impact.approachSpeed() < Dismemberment.EXTREME_IMPACT_SPEED) return false;
        ImpactWounds.terrain(corpse, body, impact, Math.max(.5f, impact.damage() / 10) * scale);
        severOnTerrainImpact(corpse, body, impact, scale);
        return true;
    }
}
