package dev.ragdoll.forge.entity;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Bleeding;
import dev.ragdoll.forge.body.BloodMarks;
import dev.ragdoll.forge.body.CombatHit;
import dev.ragdoll.forge.body.CowPhysics;
import dev.ragdoll.forge.body.CowPose;
import java.util.HashMap;
import java.util.WeakHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.ArrayList;
import dev.ragdoll.forge.body.CowParts;
import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Server-driven physical cow, retained as an interactive corpse after death. The real cow owns AI, health and loot. */
public final class CowBodyEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> POSE =
            SynchedEntityData.defineId(CowBodyEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> ARROWS =
            SynchedEntityData.defineId(CowBodyEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final Map<Cow, CowBodyEntity> SERVER = new IdentityHashMap<>();
    private final List<CompoundTag> arrows = new ArrayList<>();
    private static final String STUCK = "ActiveRagdollCowArrows";
    private int bumpCooldown;
    private static final int RETRY_TICKS = 60;
    private static final Map<Cow, Long> RETRY_AFTER = new WeakHashMap<>();
    private static final Map<ServerLevel, Long> CONTROLLER_RETRY = new WeakHashMap<>();
    private static final Map<Integer, CowBodyEntity> CLIENT = new HashMap<>();
    private CowPhysics physics;
    private Cow host;
    private int clientHost = -1;
    private CowPose previous, current, next, incoming;
    private long lastHit = Long.MIN_VALUE;
    private int corpseAge;

    public CowBodyEntity(EntityType<? extends CowBodyEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    private static boolean eligible(Cow cow, ServerLevel level) {
        return cow.getType() == EntityType.COW && !cow.isBaby() && !cow.isInvisible() && !cow.isPassenger()
                && !cow.isInWaterOrBubble() && !cow.isRemoved() && BodyManager.inSimulationRange(level, cow);
    }

    public static void livingTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Cow cow) || cow.getType() != EntityType.COW
                || !(cow.level() instanceof ServerLevel level) || !cow.isAlive() || SERVER.containsKey(cow)
                || !eligible(cow, level)) return;
        if (!BodyManager.animatedLocomotion() || cow.getPersistentData().contains(STUCK)) acquire(cow, level);
        else if (cow.getPersistentData().contains(BloodMarks.KEY) && (level.getGameTime() + cow.getId()) % 5 == 0)
            Bleeding.tickCow(cow, CowPose.animated(cow, 1), 0);
    }

    public static CowBodyEntity attached(Entity cow) {
        if (!(cow instanceof Cow animal)) return null;
        return cow.level().isClientSide ? forCow(cow) : SERVER.get(animal);
    }

    public static void unload(ServerLevel level) {
        CONTROLLER_RETRY.remove(level);
        RETRY_AFTER.keySet().removeIf(cow -> cow.level() == level);
        SERVER.entrySet().removeIf(entry -> {
            if (entry.getValue().level() != level) return false;
            entry.getValue().physics.close();
            return true;
        });
    }

    public static CowPose targetPose(Entity target, float partial) {
        CowBodyEntity body = target instanceof CowBodyEntity corpse && corpse.isCorpse() ? corpse : attached(target);
        return body == null ? null : body.pose(partial);
    }

    public static void knockback(LivingKnockBackEvent event) {
        if (event.getEntity() instanceof Cow cow && !cow.level().isClientSide) {
            CowBodyEntity body = SERVER.get(cow);
            // The impulse was already applied at the contact. Vanilla otherwise adds a second vertical launch.
            if (body != null && body.lastHit == cow.level().getGameTime()) event.setCanceled(true);
        }
    }

    public void drive(Vec3 input) {
        physics.drive(host, input);
    }

    public static void damaged(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getEntity() instanceof Cow cow && cow.level() instanceof ServerLevel level
                && eligible(cow, level)) {
            var body = acquire(cow, level);
            if (body != null) body.impact(event.getSource(), event.getNewDamage());
        }
    }

    public static boolean died(Cow cow, ServerLevel level, DamageSource source) {
        if (!eligible(cow, level)) return false;
        CowBodyEntity body = acquire(cow, level);
        if (body == null) return false;
        if (body.lastHit != level.getGameTime()) body.impact(source, cow.getMaxHealth());
        SERVER.remove(cow);
        cow.getPersistentData().remove(STUCK);
        body.physics.release();
        BloodMarks.transfer(cow, body);
        body.host = null;
        body.bumpCooldown = 0;
        body.publish();
        return true;
    }

    private static CowBodyEntity acquire(Cow cow, ServerLevel level) {
        var existing = SERVER.get(cow);
        if (existing != null && !existing.isRemoved()) return existing;
        long now = level.getGameTime();
        if (now < RETRY_AFTER.getOrDefault(cow, Long.MIN_VALUE)
                || now < CONTROLLER_RETRY.getOrDefault(level, Long.MIN_VALUE)) return null;
        var system = BodyManager.nm();
        if (system == null) return null;
        var body = new CowBodyEntity(RagdollForge.COW_BODY.get(), level);
        body.host = cow;
        try {
            body.physics = new CowPhysics(cow, system);
        } catch (LinkageError ex) {
            // An absent SDK entry point affects the whole level. Do not poison later worlds.
            CONTROLLER_RETRY.put(level, now + 1200);
            RagdollForge.LOG.error("Delirium quadruped API unavailable. Retrying in one minute", ex);
            return null;
        } catch (RuntimeException ex) {
            RETRY_AFTER.put(cow, now + RETRY_TICKS);
            RagdollForge.LOG.warn("Cannot create physics for cow {}, will retry", cow.getUUID(), ex);
            return null;
        }
        boolean registered = false;
        try {
            if (cow.getPersistentData().contains(STUCK)) {
                var saved = cow.getPersistentData().getList(STUCK, Tag.TAG_COMPOUND);
                for (int i = 0; i < Math.min(16, saved.size()); i++) {
                    var arrow = saved.getCompound(i);
                    if (arrow.getLong("until") > level.getGameTime() && arrow.getInt("part") >= 0
                            && arrow.getInt("part") < CowParts.COUNT) body.arrows.add(arrow.copy());
                }
                body.syncArrows();
            }
            body.publish();
            if (!level.addFreshEntity(body) || body.isRemoved()) {
                RETRY_AFTER.put(cow, now + RETRY_TICKS);
                return null;
            }
            SERVER.put(cow, body);
            registered = true;
            RETRY_AFTER.remove(cow);
            return body;
        } finally {
            if (!registered) body.physics.close();
        }
    }

    private void impact(DamageSource source, float damage) {
        lastHit = level().getGameTime();
        CowParts.Contact contact = null;
        if (source.getDirectEntity() instanceof Projectile projectile) {
            var bullet = Tacz.isBullet(projectile) ? Tacz.contact(projectile, host == null ? this : host) : null;
            Vec3 travel = projectile.getDeltaMovement();
            Vec3 start = bullet == null ? projectile.position() : bullet.position();
            var hit = CowParts.trace(physics.pose(), start.subtract(travel.normalize().scale(.04)),
                    start.add(travel.normalize().scale(Math.max(3, travel.length() + .2))));
            if (hit != null) {
                contact = hit;
                if (projectile instanceof AbstractArrow arrow && !(arrow instanceof ThrownTrident)
                        && arrow.getPierceLevel() == 0) {
                    if (arrows.size() >= 16) arrows.remove(0);
                    var entry = hit.encode();
                    entry.putLong("until", level().getGameTime() + 1200);
                    arrows.add(entry);
                    syncArrows();
                }
            }
        }
        var impact = physics.hit(source, damage, contact);
        if (impact != null)
            Bleeding.cowImpact(host == null ? this : host, physics.pose(), impact, damage, CombatHit.from(source));
    }

    private void syncArrows() {
        CompoundTag data = new CompoundTag();
        ListTag list = new ListTag();
        list.addAll(arrows);
        if (host != null) {
            // The transient body can leave simulation range or be rebuilt after a teleport.
            if (arrows.isEmpty()) host.getPersistentData().remove(STUCK);
            else host.getPersistentData().put(STUCK, list.copy());
        }
        data.put("hits", list);
        entityData.set(ARROWS, data);
    }

    public List<CompoundTag> arrows() { return arrows; }

    @Override public boolean isPickable() { return !isRemoved() && isCorpse(); }
    @Override public boolean canBeHitByProjectile() { return isPickable(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || physics == null || !isCorpse() || isRemoved() || amount <= 0) return false;
        impact(source, amount);
        markHurt();
        return true;
    }

    private void shove(Vec3 direction, Vec3 point, double strength) {
        if (strength <= 0) return;
        physics.shove(point, direction, strength);
    }

    public static int shoveNear(ServerLevel level, Vec3 at, Vec3 direction, double strength, Vec3 from) {
        int count = 0;
        AABB area = new AABB(at, at).inflate(6);
        for (Cow cow : level.getEntitiesOfClass(Cow.class, area, e -> e.isAlive() && eligible(e, level))) {
            CowBodyEntity body = acquire(cow, level);
            if (body != null) {
                body.shove(direction, from, strength);
                count++;
            }
        }
        for (var body : level.getEntitiesOfClass(CowBodyEntity.class, area, CowBodyEntity::isCorpse)) {
            body.shove(direction, from, strength);
            count++;
        }
        return count;
    }

    public static void bump(ServerLevel level, Entity player, Vec3 movement) {
        double speed = movement.horizontalDistance() * 20;
        if (speed < .35 || player.isSpectator()) return;
        Vec3 direction = movement.multiply(1, 0, 1).normalize();
        AABB area = player.getBoundingBox().expandTowards(direction.scale(.18)).inflate(.15);
        for (Cow cow : level.getEntitiesOfClass(Cow.class, area, e -> e.isAlive() && eligible(e, level))) {
            var body = acquire(cow, level);
            if (body != null) body.bumpFrom(player, direction, speed);
        }
        for (var body : level.getEntitiesOfClass(CowBodyEntity.class, area.inflate(.45), CowBodyEntity::isCorpse))
            body.bumpFrom(player, direction, speed);
    }

    private void bumpFrom(Entity player, Vec3 direction, double speed) {
        if (bumpCooldown > 0) return;
        Vec3 center = physics.pose().center();
        Vec3 to = center.subtract(player.position()).multiply(1, 0, 1);
        if (to.normalize().dot(direction) < .18 || to.length() > 1.28) return;
        Vec3 point = player.position().add(0, Math.max(.2, center.y - player.getY()), 0);
        if (player.getBoundingBox().maxY < center.y - .48 || player.getY() > center.y + .48) return;
        if (level().clip(new net.minecraft.world.level.ClipContext(point, center,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                player)).getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) return;
        double strength = Math.min(90, 14 + speed * 10);
        shove(direction, point, strength);
        bumpCooldown = host == null ? 4 : 8;
    }

    private void publish() {
        CowPose pose = physics.pose();
        setPos(pose.center().add(0, -.4, 0));
        CompoundTag data = pose.encode();
        data.putInt("host", host == null ? -1 : host.getId());
        entityData.set(POSE, data);
    }

    @Override public void tick() {
        super.tick();
        // A packet can arrive between two renders of the same tick. Advance the
        // interpolation window only once per client tick, even across packet gaps.
        if (level().isClientSide && incoming != null) {
            previous = current;
            current = next;
            next = incoming;
        }
        if (!(level() instanceof ServerLevel level)) return;
        if (bumpCooldown > 0) bumpCooldown--;
        if (!arrows.isEmpty() && arrows.removeIf(a -> a.getLong("until") <= level.getGameTime())) syncArrows();
        if (physics == null || (host != null && (!host.isAlive() || host.level() != level || !eligible(host, level)
                || host.distanceToSqr(this) > 9 || (BodyManager.animatedLocomotion() && physics.recovered() && arrows.isEmpty())))) {
            discard();
            return;
        }
        if (host == null) {
            if (++corpseAge > RagdollEntity.CORPSE_LIFETIME) {
                discard();
                return;
            }
            if (!BodyManager.inSimulationRange(level, this)) return;
        }
        try {
            physics.step(level, host);
            Bleeding.tickCow(host == null ? this : host, physics.pose(), corpseAge);
            publish();
        } catch (IllegalStateException ex) {
            if (host != null) RETRY_AFTER.put(host, level.getGameTime() + RETRY_TICKS);
            RagdollForge.LOG.error("Discarding invalid Delirium cow body {}", getId(), ex);
            discard();
        }
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (!level().isClientSide) return;
        if (ARROWS.equals(key)) {
            arrows.clear();
            var list = entityData.get(ARROWS).getList("hits", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) arrows.add(list.getCompound(i));
        }
        if (!POSE.equals(key)) return;
        CompoundTag data = entityData.get(POSE);
        CowPose pose = CowPose.decode(data);
        if (pose == null) return;
        if (incoming == null || pose.center().distanceToSqr(incoming.center()) > 9)
            previous = current = next = pose;
        incoming = pose;
        CLIENT.remove(clientHost, this);
        clientHost = data.getInt("host");
        if (clientHost >= 0) CLIENT.put(clientHost, this);
    }

    @Override public void onRemovedFromLevel() {
        if (level().isClientSide) CLIENT.remove(clientHost, this);
        else {
            if (host != null) SERVER.remove(host, this);
            if (physics != null) physics.close();
        }
        super.onRemovedFromLevel();
    }

    public static CowBodyEntity forCow(Entity cow) {
        CowBodyEntity body = CLIENT.get(cow.getId());
        return body != null && body.level() == cow.level() && !body.isRemoved() ? body : null;
    }

    public boolean isCorpse() { return level().isClientSide ? clientHost < 0 : host == null; }
    public CowPose pose(float t) {
        if (physics != null) return physics.pose();
        return current == null ? null : current.sample(previous, next, t);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(POSE, new CompoundTag());
        builder.define(ARROWS, new CompoundTag());
    }
    // Registered with noSave. Cow physics is transient and cannot resurrect an animal on chunk load.
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
}
