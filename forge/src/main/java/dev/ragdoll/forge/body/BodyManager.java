package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.mixin.ArrowAccessor;
import dev.ragdoll.nm.BodyContacts;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Drives living humanoids with Delirium, retaining the mob's vanilla goals, health and lifecycle. */
public final class BodyManager {
    private BodyManager() {}

    public static final Set<EntityType<?>> HOST_TYPES = Set.of(EntityType.ZOMBIE, EntityType.SKELETON);
    // impulses in N s (kg m/s). The guide: 60 is a solid shove, 200 knocks most people down.
    public static final double PUNCH_BASE = 35, PUNCH_PER_DAMAGE = 6, SPRINT_BONUS = 40;
    public static final double ARROW_PUSH_PER_SPEED = 0.8;     // * projectile speed (blocks/s)
    public static final double BUMP_IMPULSE = 30, BUMP_MIN_SPEED = 2.5;
    public static final int BUMP_COOLDOWN = 50, TERRAIN_INTERVAL = 5;
    private static final int RECOVERY_STILL_TICKS = 35;
    private static final int LEDGE_REACH_TICKS = 10, LEDGE_HANG_TICKS = 22;
    private static final int ATTACK_SWING_TICKS = 6, ATTACK_BALANCE_TICKS = 15;
    private static final double CORPSE_LAUNCH_VERTICAL = 0.48, CORPSE_LAUNCH_HORIZONTAL = 0.28;
    private static final int HEALTHY_GETUP_WAIT_TICKS = 32, WOUNDED_GETUP_WAIT_TICKS = 56;
    /** How far ahead (blocks) to look for TACZ bullets about to cross a body: their speed per tick. */
    private static final double BULLET_LOOKOUT = 48;
    /** The killing bullets' whole push (N s) per block/s the corpse is carried off with, and the most. */
    private static final double KILL_KICK_NS_PER_SPEED = 50, KILL_KICK_MAX = 5;

    private enum Air { NONE, LAUNCHED, HIGH_FALL, REACHING, HANGING, CATCH_FALL }
    private enum StepWalk { NONE, BALANCE, GUIDED }

    static final class Host {
        final Mob mob;
        final NmBody body;
        int terrainTimer, reactionTick, stableTicks, slowWalkTicks, airTick, braceTick, vehicleHitTick = -20;
        int walkResumeAt, playerContactUntil, lowStepUntil;
        int handSupportUntil, handSupportReadyAt;
        int attackSwingUntil, attackBalanceUntil;
        boolean locomotion, walking, guided, airborneGuidance, burning, bracing, triedGrab;
        double guidedHipHeight;
        double launchHipHeight = Double.NaN;
        Vec3 lastFeet;
        Vec3 riseFeet;
        Air air = Air.NONE;
        HostEnvironment.Ledge ledge;
        HostEnvironment.HandSupport handSupport;
        Entity vehicle;

        Host(Mob mob, NmBody body) {
            this.mob = mob;
            this.body = body;
            lastFeet = mob.position();
        }

        void releaseHandSupport() {
            if (handSupport == null) return;
            body.releaseGrab();
            handSupport = null;
        }

        void releaseLedge() {
            if (ledge == null) return;
            body.releaseGrab();
            ledge = null;
        }

        void stopAttackSwing() {
            if (attackSwingUntil == 0) return;
            body.stopAttackSwing();
            attackSwingUntil = 0;
        }

        void react() {
            stopAttackSwing();
            attackBalanceUntil = 0;
            releaseHandSupport();
            if (ledge != null) {
                releaseLedge();
                air(Air.HIGH_FALL);
            }
            body.finishStepSupport();
            lowStepUntil = 0;
            body.cancelNavigationLanding();
            body.cancelGetUp();
            riseFeet = null;
            stableTicks = 0;
            body.resetGetUpWait();
            mob.getNavigation().stop();
            stopMovementInput(mob);
            if (walking) {
                body.stopWalking();
                walking = false;
            }
            locomotion = false;
            guided = false;
            airborneGuidance = false;
            reactionTick = body.ticks;
        }

        boolean followingLaunch() { return Double.isFinite(launchHipHeight); }

        void air(Air next) {
            air = next;
            airTick = body.ticks;
        }
    }

    private static final Map<Mob, Host> ACTIVE = new IdentityHashMap<>();
    // The golem adds its vertical velocity after the damage call has already spawned the corpse.
    private static final Map<Mob, RagdollEntity> GOLEM_CORPSES = new WeakHashMap<>();
    private static final Map<Entity, Integer> LAST_BUMP = new WeakHashMap<>();
    private static final Map<Mob, Integer> WALK_RETRY = new WeakHashMap<>();

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get().resolve("activeragdoll");
    }

    /** Delirium, or null (and logged once) when it can't run here. */
    public static NmSystem nm() {
        if (NmSystem.failure() != null) return null;
        try {
            return NmSystem.get(configDir());
        } catch (RuntimeException | LinkageError e) {
            RagdollForge.LOG.error("Delirium Physics could not start - ragdolls are off. Check config/activeragdoll", e);
            return null;
        }
    }

    /**
     * Whether a TACZ bullet's path this tick crosses the drawn body of a ragdolled host or corpse (always true for
     * anything else): the upright vanilla hitbox stays at the hips while the body staggers or lies on the ground.
     */
    private static NmBody drawnBody(Entity hurt) {
        Host h = hurt instanceof Mob m ? ACTIVE.get(m) : null;
        if (h != null && !h.locomotion) return h.body;
        return hurt instanceof RagdollEntity r ? r.physicsBody() : null;
    }

    static boolean hitsDrawnBody(Entity hurt, Entity bullet) {
        NmBody body = drawnBody(hurt);
        if (body == null) return true;
        double[] state = body.renderState();
        Vec3 from = bullet.position(), v = bullet.getDeltaMovement();
        double len = v.length();
        if (len < 1e-3) return true;
        boolean hit = Wounds.entry(state, new double[]{from.x, from.y, from.z}, new double[]{v.x, v.y, v.z}, len + 0.5, body.size()) != null;
        if (DEBUG_GUNS && !hit) RagdollForge.LOG.info("[guns] bullet {} at {} v {} passes the hitbox of {} {} (host {}) but misses its drawn body {}",
                bullet.getId(), from, v, hurt.getType().getDescriptionId(), hurt.getId(), hurt instanceof Mob, BodyIO.bounds(state, body.size()));
        return hit;
    }

    public static EntityHitResult explosiveHit(Projectile bullet, Vec3 from, Vec3 to, EntityHitResult vanilla) {
        if (!(bullet.level() instanceof ServerLevel level)) return vanilla;
        Vec3 step = to.subtract(from);
        if (step.lengthSqr() < 1e-8) return vanilla;
        // TACZ has already clipped this segment to any intervening block. Keep the nearest standing target
        // from its own sweep and replace the invisible boxes of downed mobs with their drawn bodies.
        EntityHitResult closest = vanilla != null && drawnBody(vanilla.getEntity()) == null ? vanilla : null;
        double limit = closest == null ? step.length() : from.distanceTo(closest.getLocation());
        Entity owner = bullet.getOwner();
        double[] start = HostEnvironment.xyz(from), direction = HostEnvironment.xyz(step);
        for (Entity target : level.getEntities(bullet, new AABB(from, to).inflate(2),
                e -> e != owner && e.isAlive() && drawnBody(e) != null)) {
            EntityHitResult hit = drawnHit(target, drawnBody(target), start, direction, limit);
            if (hit == null) continue;
            double distance = from.distanceTo(hit.getLocation());
            if (closest != null && distance >= limit) continue;
            closest = hit;
            limit = distance;
        }
        return closest;
    }

    /** During TACZ's own search, reject a phantom upright box before it can hide another target behind it. */
    public static EntityHitResult explosiveCandidate(Entity target, Vec3 from, Vec3 to, EntityHitResult vanilla) {
        NmBody body = drawnBody(target);
        Vec3 step = to.subtract(from);
        return body == null || step.lengthSqr() < 1e-8 ? vanilla
                : drawnHit(target, body, HostEnvironment.xyz(from), HostEnvironment.xyz(step), step.length());
    }

    private static EntityHitResult drawnHit(Entity target, NmBody body, double[] from, double[] direction, double length) {
        Wounds.Entry entry = Wounds.entry(body.renderState(), from, direction, length, body.size());
        return entry == null ? null : new EntityHitResult(target, HostEnvironment.vector(entry.world()));
    }

    public static void register(IEventBus bus) {
        Tacz.setHitFilter(BodyManager::hitsDrawnBody);
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel().isClientSide()) return;
            if (event.getEntity() instanceof Mob m) {
                GOLEM_CORPSES.remove(m);
                Host h = ACTIVE.remove(m);
                if (h != null) h.body.destroy();
            }
        });
        bus.addListener((ExplosionEvent.Detonate event) -> {
            if (event.getLevel() instanceof ServerLevel level) onDetonate(level, event.getExplosion().getPosition(), event.getAffectedEntities());
        });
        bus.addListener((TickEvent.LevelTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) tickWorld(level);
        });
        bus.addListener((PlayerEvent.StartTracking event) -> {
            Entity entity = event.getTarget();
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            if (Wounds.has(entity)) Wounds.send(entity, player);
            if (entity instanceof Mob mob && isHost(mob) && mob.isAlive()) {
                try {
                    Host h = ensure(mob, player.serverLevel(), true);
                    if (h != null) BodyIO.sendState(mob.getId(), h.body.renderState(), player);
                } catch (RuntimeException e) {
                    RagdollForge.LOG.error("Could not start physical rendering for {}", mob, e);
                }
            }
        });
    }

    public static boolean isHost(Entity e) {
        return HOST_TYPES.contains(e.getType()) && e instanceof Mob m && !m.isPassenger();
    }

    /** Moving carts and boats normally seat a mob the instant they touch it. */
    public static boolean blocksVehicleMount(Entity rider, Entity vehicle) {
        if (!(rider instanceof Mob mob) || !isHost(mob) || rider.level().isClientSide
                || !HostEnvironment.isVehicle(vehicle) || nm() == null) return false;
        Host h = ACTIVE.get(mob);
        HostEnvironment.Vehicle box = HostEnvironment.vehicle(vehicle);
        return box.approaching(mob.getBoundingBox()) || (h != null && h.vehicle == vehicle);
    }

    public static boolean pauseAi(Mob mob) {
        if (mob.level().isClientSide) return false;
        Host h = ACTIVE.get(mob);
        if (h == null || h.locomotion) return false;
        stopMovementInput(mob);
        return true;
    }

    public static boolean walkingOnStairs(Mob mob) {
        Host h = ACTIVE.get(mob);
        return h != null && h.body.usingStepSupport();
    }

    public static boolean walkInsteadOfJump(Mob mob, double x, double y, double z) {
        Host h = ACTIVE.get(mob);
        if (h == null || !h.locomotion || !(mob.level() instanceof ServerLevel level)
                || mob.isInWater() || mob.isInLava() || mob.onClimbable()) return false;
        HostEnvironment.Step step = HostEnvironment.stepAhead(level, mob, x, z);
        // MoveControl also tests the highest part of the current block, even on an open lower tread.
        return step.rises()
                || (step != HostEnvironment.Step.BLOCKED && y - mob.getY() <= HostEnvironment.lowStepHeight(mob)
                    && HostEnvironment.onStairTread(level, mob));
    }

    private static void stopMovementInput(Mob mob) {
        mob.setJumping(false);
        mob.setZza(0);
        mob.setXxa(0);
        mob.setYya(0);
    }

    /** The host's actual health, scaled to Delirium's range. */
    private static double nmHealth(LivingEntity e) {
        return 200.0 * Math.max(0, e.getHealth()) / Math.max(1, e.getMaxHealth());
    }

    /** The mob's physical body, creating it if needed for the reaction. */
    static Host ensure(Mob mob, ServerLevel level) {
        return ensure(mob, level, false);
    }

    private static Host ensure(Mob mob, ServerLevel level, boolean locomotion) {
        Host h = ACTIVE.get(mob);
        if (h != null) return h;
        NmSystem nm = nm();
        if (nm == null) return null;
        double[] feet = {mob.getX(), mob.getY(), mob.getZ()};
        Vec3 v = mob.getDeltaMovement();
        double armPitch = !locomotion && mob instanceof Zombie ? -1.4 : 0;
        double vy = mob.onGround() ? 0 : v.y;
        NmBody body = NmBody.takeOver(nm, feet, mob.yBodyRot, mob.walkAnimation.position(),
                locomotion ? 0 : mob.walkAnimation.speed(), armPitch, new double[]{v.x * 20, vy * 20, v.z * 20},
                BodyIO.collectTerrain(level, feet), mob.isBaby() ? BipedSize.BABY : BipedSize.ADULT);
        body.health = nmHealth(mob);
        body.setStrength(1 + 0.6 * mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        h = new Host(mob, body);
        h.locomotion = locomotion;
        if (locomotion) body.startWalking();
        h.terrainTimer = TERRAIN_INTERVAL;
        ACTIVE.put(mob, h);
        return h;
    }

    // ------------------------------------------------------------------ tick

    // A server player's getDeltaMovement() is about zero (the client moves it): measure it from its moves.
    private static final Map<Player, Vec3> LAST_POS = new WeakHashMap<>();
    private static final Map<Player, Vec3> PLAYER_VEL = new WeakHashMap<>();

    /** A player's velocity in blocks per tick, from where it was last tick. */
    public static Vec3 velocity(Player p) {
        return PLAYER_VEL.getOrDefault(p, Vec3.ZERO);
    }

    private static void trackPlayers(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            Vec3 now = p.position(), last = LAST_POS.put(p, now);
            Vec3 d = last == null ? Vec3.ZERO : now.subtract(last);
            PLAYER_VEL.put(p, d.lengthSqr() > 4 ? Vec3.ZERO : d);   // a teleport isn't a move
        }
    }

    /**
     * Players near `area` as moving boxes for a body's world: {centre, half size, velocity in blocks/s}
     * (MC world), so walking into a ragdoll pushes it with your body.
     */
    public static List<double[]> playerBoxes(ServerLevel level, AABB area) {
        List<double[]> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.getBoundingBox().intersects(area)) continue;
            AABB b = p.getBoundingBox();
            Vec3 v = velocity(p).scale(20);
            Vec3 c = b.getCenter();
            out.add(new double[]{c.x, c.y, c.z, b.getXsize() / 2, b.getYsize() / 2, b.getZsize() / 2, v.x, v.y, v.z});
        }
        return out;
    }

    private static void tickWorld(ServerLevel level) {
        if (nm() == null) return;
        trackPlayers(level);
        applyGunHits(level);
        discoverHosts(level);
        bumps(level);
        List<Host> hosts = new ArrayList<>();
        List<NmBody> bodies = new ArrayList<>();
        for (Host h : List.copyOf(ACTIVE.values())) {
            Mob mob = h.mob;
            if (mob.level() != level || ACTIVE.get(mob) != h) continue;
            if (!mob.isAlive() || !isHost(mob) || !level.isPositionEntityTicking(mob.blockPosition())
                    || mob.position().distanceToSqr(h.lastFeet) > 36) {
                release(h);
                continue;
            }
            hosts.add(h);
            bodies.add(h.body);
        }
        List<? extends RagdollEntity> ragdolls = level.getEntities(RagdollForge.RAGDOLL.get(),
                r -> r.isAlive() && r.physicsBody() != null && level.isPositionEntityTicking(r.blockPosition()));
        for (RagdollEntity ragdoll : ragdolls) bodies.add(ragdoll.physicsBody());
        try {
            BodyContacts.resolve(bodies);
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not resolve ragdoll contacts", e);
        }

        // Damage during a tick can transfer the body to a corpse through onDeath.
        for (Host h : hosts) {
            Mob mob = h.mob;
            if (ACTIVE.get(mob) != h) continue;
            try {
                if (!tickHost(level, h)) release(h);
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Ragdoll of {} failed", mob, e);
                release(h);
            }
        }
        for (RagdollEntity ragdoll : ragdolls) ragdoll.tickPhysics(level);
    }

    /** Physics pairs receive their impulses from the same snapshot at the end of the tick. */
    public static boolean handlesBodyPush(Entity first, Entity second) {
        if (first.level().isClientSide) return false;
        Host left = first instanceof Mob a ? ACTIVE.get(a) : null, right = second instanceof Mob b ? ACTIVE.get(b) : null;
        if (left != null && right != null) {
            return first.isAlive() && second.isAlive()
                    && left.body.acceptsBodyContacts() && right.body.acceptsBodyContacts();
        }
        Host host = left != null ? left : right;
        Entity other = left != null ? second : first;
        return host != null && host.mob.isAlive() && host.body.acceptsBodyContacts()
                && other instanceof ServerPlayer player && !player.isSpectator();
    }

    private static void discoverHosts(ServerLevel level) {
        for (Mob mob : level.getEntities(EntityTypeTest.forClass(Mob.class),
                e -> e.isAlive() && isHost(e) && level.isPositionEntityTicking(e.blockPosition()) && !ACTIVE.containsKey(e))) {
            try {
                HostEnvironment.Vehicle threat = HostEnvironment.threat(level, mob);
                if (mob.isOnFire() || longFall(level, mob, mob.getDeltaMovement().y) || threat != null) {
                    Host h = ensure(mob, level);
                    if (h != null && threat != null) h.vehicle = threat.entity();
                } else if (mob.tickCount >= WALK_RETRY.getOrDefault(mob, 0)
                        && (HostEnvironment.walking(mob) || (mob.onGround() && bowTarget(mob) != null))) {
                    ensure(mob, level, true);
                }
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Could not take over {}", mob, e);
                WALK_RETRY.put(mob, mob.tickCount + 60);
            }
        }
    }

    /** Take over before vanilla clamps the movement on impact and resets the fall distance. */
    public static void beforeFallMove(Mob mob, double downwardSpeed) {
        if (!(mob.level() instanceof ServerLevel level) || !mob.isAlive() || !isHost(mob)) return;
        Host h = ACTIVE.get(mob);
        if (h != null && (h.body.phase != NmBody.Phase.ACTIVE || (h.air != Air.NONE && h.air != Air.HIGH_FALL))) return;
        if ((h == null || h.air == Air.NONE) && !longFall(level, mob, downwardSpeed)) return;
        try {
            if (h == null) h = ensure(mob, level);
            if (h == null) return;
            if (h.air == Air.NONE) beginFall(h);
            tryLedge(level, h, downwardSpeed);
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not start a fall reaction for {}", mob, e);
            if (h != null) release(h);
        }
    }

    private static boolean longFall(ServerLevel level, Mob mob, double verticalSpeed) {
        if (verticalSpeed > -0.16 || mob.onGround() || mob.isInWater() || mob.isInLava() || mob.onClimbable()) {
            return false;
        }
        // The drop must exceed a regular jump or a single-block step, including the distance already fallen.
        double remaining = 1.5 - mob.fallDistance;
        return remaining <= 0 || HostEnvironment.floorDistance(level, mob, mob.getBoundingBox(), remaining) >= remaining;
    }

    private static void beginFall(Host h) {
        h.react();
        h.air(Air.HIGH_FALL);
        h.body.startHighFall();
    }

    private static boolean tryLedge(ServerLevel level, Host h, double downwardSpeed) {
        Mob mob = h.mob;
        if (h.triedGrab || h.burning || downwardSpeed > -0.15 || mob.onGround()
                || mob.isInWater() || mob.isInLava() || mob.onClimbable()) return false;
        NmBody b = h.body;
        Vec3 shoulders = HostEnvironment.vector(b.shoulderMc(true)).lerp(HostEnvironment.vector(b.shoulderMc(false)), 0.5);
        // Look ahead through the next fraction of the drop. At speed the shoulders can skip the reach window in one tick.
        Vec3 projected = shoulders.add(0, Math.max(-0.33, downwardSpeed * 1.4), 0);
        HostEnvironment.Ledge ledge = HostEnvironment.ledge(level, mob, projected);
        if (ledge == null) return false;
        h.react();
        h.launchHipHeight = Double.NaN;
        h.ledge = ledge;
        h.triedGrab = true;
        h.air(Air.REACHING);
        b.turnForLedge(HostEnvironment.xyz(ledge.outward()));
        b.approachLedge(HostEnvironment.xyz(ledge.centre()), HostEnvironment.xyz(ledge.outward()));
        b.grab(HostEnvironment.xyz(ledge.left()), HostEnvironment.xyz(ledge.right()),
                HostEnvironment.xyz(ledge.outward()), 1.2f);
        return true;
    }

    /** One server tick using vanilla health and vertical collision on the live mob. */
    private static boolean tickHost(ServerLevel level, Host h) {
        Mob mob = h.mob;
        NmBody b = h.body;
        Vec3 vanillaFeet = mob.position();
        Vec3 movement = vanillaFeet.subtract(h.lastFeet);
        boolean refreshMesh = --h.terrainTimer <= 0 || h.air != Air.NONE || (h.guided && !mob.onGround());
        BodyIO.refreshTerrain(level, b, refreshMesh);
        if (refreshMesh) h.terrainTimer = TERRAIN_INTERVAL;
        if (!h.locomotion || h.walking || movement.lengthSqr() > 0.0004) catchArrows(level, h);
        if (ACTIVE.get(mob) != h) return false;
        if (Tacz.loaded() && !h.locomotion) catchBullets(level, h);
        if (ACTIVE.get(mob) != h) return false;

        b.updateLivingHealth(nmHealth(mob));
        if (h.riseFeet != null && !HostEnvironment.canStandAt(level, mob, h.riseFeet)) h.react();
        if (b.phase == NmBody.Phase.ACTIVE) {
            updateFire(h);
            updateFall(level, h);
        }
        HostEnvironment.Vehicle vehicle = updateVehicle(level, h);

        double[] previousPose = b.renderState();
        AABB bodyBounds = BodyIO.bounds(previousPose, b.size());
        List<double[]> players = playerBoxes(level, bodyBounds.inflate(1.5));
        if (HostEnvironment.movingPlayerContact(players, bodyBounds)) h.playerContactUntil = mob.tickCount + 5;
        boolean playerContact = mob.tickCount < h.playerContactUntil;
        boolean bodyContact = b.hasPendingBodyContact() || playerContact;
        boolean yieldMovement = b.hasPendingBodyImpact() || playerContact;
        if (h.attackSwingUntil != 0 && (b.ticks >= h.attackSwingUntil || h.air != Air.NONE)) h.stopAttackSwing();
        boolean attackBalance = h.attackBalanceUntil > b.ticks && mob.onGround() && h.air == Air.NONE;
        updateHandSupport(level, h, bodyContact);
        StepWalk step = h.locomotion && !yieldMovement ? walkingStep(level, h, movement) : StepWalk.NONE;
        boolean lowStep = step == StepWalk.GUIDED;
        boolean followBalance = yieldMovement || (attackBalance && !lowStep);
        if (!lowStep && b.finishStepSupport()) {
            h.lowStepUntil = 0;
            if (yieldMovement) b.startWalking();
            else b.resumeFromStairs(HostEnvironment.v3(movement));
        }
        Vec3 walkingDirection = Vec3.ZERO;
        if (lowStep) {
            guideLowStep(level, h, vanillaFeet, movement);
        } else if (h.locomotion) {
            if (followBalance && mob.onGround() && !h.airborneGuidance && !b.navigationLanding()) {
                // Keep the balancer active and let the contact choose the next step.
                if (h.walking) b.stopWalking();
                h.walking = false;
            } else {
                walkingDirection = prepareLocomotion(h, movement, step == StepWalk.BALANCE);
            }
        }
        boolean landing = b.navigationLanding();
        if (landing) b.guideNavigationLanding(HostEnvironment.xyz(vanillaFeet), mob.yBodyRot);
        Vec3 aim = h.locomotion && h.air == Air.NONE && h.attackSwingUntil == 0 && h.handSupport == null
                && !h.burning && !h.bracing && !lowStep && !landing ? bowTarget(mob) : null;
        b.aimAt(aim == null ? null : HostEnvironment.xyz(aim));
        boolean free = h.locomotion && h.air == Air.NONE && h.attackSwingUntil == 0 && h.handSupport == null
                && !h.burning && !h.bracing && !lowStep && !landing && !followBalance && mob.onGround();
        Vec3 face = free ? facingTarget(h, aim, movement) : null;
        b.faceToward(face == null ? null : HostEnvironment.xyz(face));
        boolean idle = aim == null && face == null && h.locomotion && !h.walking && !lowStep && !landing && !followBalance && h.attackSwingUntil == 0
                && h.handSupport == null && !h.burning && !h.bracing && h.air == Air.NONE && mob.onGround()
                && movement.lengthSqr() < 1e-6 && vehicle == null;
        if (idle && !bodyContact && players.isEmpty() && b.idleArmsReady() && b.settledStanding()) return true;
        b.setHostMovers(players, vehicle == null ? null : vehicle.mover(), vehicle != null && vehicle.playerDriven());
        b.tick(idle);
        if (!b.finite()) throw new IllegalStateException("non-finite physics pose");

        if (vehicle != null && b.phase == NmBody.Phase.ACTIVE) {
            int agility = mob.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.20 ? 2 : 3;
            double damage = b.vehicleImpact(agility);
            if (damage > 0) {
                h.react();
                h.bracing = false;
                h.vehicleHitTick = b.ticks;
                mob.hurt(level.damageSources().flyIntoWall(), (float) (damage * mob.getMaxHealth() / 200));
                if (ACTIVE.get(mob) != h) return false;
            }
        }

        if (h.followingLaunch()) b.followLaunchHeight(vanillaFeet.y + h.launchHipHeight, mob.getDeltaMovement().y * 20);
        Vec3 hips = HostEnvironment.vector(b.hipsMc());
        if (h.locomotion && !lowStep && !landing && !h.airborneGuidance && mob.onGround()
                && (b.fallen() || b.headMc()[1] - hips.y < 0.40 * b.size().body)) {
            h.react();
        }
        if (h.locomotion) {
            if (!landing && !lowStep) moveWithLocomotion(level, h, vanillaFeet, movement, hips,
                    walkingDirection, followBalance, step == StepWalk.BALANCE);
        } else {
            mob.getNavigation().stop();
            double y = h.riseFeet != null ? h.riseFeet.y : mob.getY();
            double vy = h.riseFeet != null ? -0.08 : mob.getDeltaMovement().y;
            if (h.air == Air.REACHING && b.grabbed()) {
                h.air(Air.HANGING);
                mob.fallDistance = 0;
            }
            Vec3 feet = new Vec3(hips.x, y, hips.z);
            if (h.ledge != null && h.air != Air.NONE) {
                feet = h.ledge.keepOutside(feet, mob.getBbWidth() / 2 + 0.02);
            }
            if (h.air == Air.HANGING) {
                feet = new Vec3(feet.x, hips.y - b.standingHipHeight(), feet.z);
                mob.fallDistance = 0;
                vy = b.verticalSpeed() / 20;
            } else if (h.air != Air.NONE && !mob.onGround() && !h.followingLaunch()) {
                vy = Math.min(-0.08, b.verticalSpeed() / 20);
            }
            mob.setDeltaMovement(0, vy, 0);
            mob.setPos(feet.x, feet.y, feet.z);
            if (h.riseFeet != null) mob.setOnGround(true);
        }
        updateRecovery(level, h, hips);
        h.lastFeet = mob.position();
        BodyIO.sendState(mob, b.renderState());
        return true;
    }

    private static void updateRecovery(ServerLevel level, Host h, Vec3 hips) {
        NmBody b = h.body;
        Mob mob = h.mob;
        if (b.phase == NmBody.Phase.GETUP) {
            if (!b.getUpDone()) return;
            Vec3 feet = h.riseFeet;
            float yaw = b.getUpMcYaw();
            b.finishGetUpAndBalance();
            mob.setPos(feet.x, feet.y, feet.z);
            mob.setYRot(yaw);
            mob.setYBodyRot(yaw);
            mob.setYHeadRot(yaw);
            mob.setDeltaMovement(0, -0.08, 0);
            mob.setOnGround(true);
            h.riseFeet = null;
            h.reactionTick = b.ticks;
            return;
        }
        if (h.locomotion || h.burning || h.air != Air.NONE || h.bracing || h.handSupport != null) {
            b.resetGetUpWait();
            return;
        }
        Vec3 feet = HostEnvironment.standingSpot(level, mob, hips);
        if (feet == null) {
            h.stableTicks = 0;
            b.resetGetUpWait();
            return;
        }
        int recovering = b.ticks - h.reactionTick;
        boolean upright = b.uprightAt(feet.y);
        boolean readyToRise = b.readyToGetUp(feet.y, getUpWaitTicks(b.healthRatio()));
        boolean ready = upright && b.balancing()
                && (b.settledStanding() || !b.taskRunning() && b.movingSlowly(1.0));
        h.stableTicks = ready ? h.stableTicks + 1 : 0;
        if (recovering >= 8 && h.stableTicks >= 4) {
            mob.setPos(feet.x, feet.y, feet.z);
            mob.setOnGround(true);
            h.locomotion = true;
        } else if (readyToRise) {
            h.riseFeet = feet;
            LivingEntity target = mob.getTarget();
            Vec3 toward = target != null && target.isAlive() ? target.position().subtract(feet) : Vec3.ZERO;
            float facing = toward.horizontalDistanceSqr() < 0.25 ? Float.NaN
                    : (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
            b.startGetUp(HostEnvironment.xyz(feet), facing);
        } else if (upright && recovering >= RECOVERY_STILL_TICKS && !b.taskRunning()
                && !b.balancing() && b.movingSlowly(0.75)) {
            b.resumeWalking();
        }
    }

    /**
     * Where an archer holding a bow at a live target aims (the target's upper chest), else null. Vanilla's skeleton
     * raises its arms whenever it's aggressive with a bow in hand; the physical body does the same, between shots too.
     */
    static Vec3 bowTarget(Mob mob) {
        if (!mob.isAggressive() || !mob.isHolding(stack -> stack.getItem() instanceof BowItem)) return null;
        LivingEntity target = mob.getTarget();
        if (target == null || !target.isAlive()) return null;
        return target.position().add(0, target.getBbHeight() * 0.7, 0);
    }

    /** Farthest live target (blocks) a standing host turns to face. */
    static final double FACE_TARGET_RANGE = 24;
    /** Least vanilla movement (blocks/tick) that counts as an archer's strafe. */
    static final double STRAFE_MIN_STEP = 0.01;

    /**
     * What the physical body should turn to face (MC world), else null. Walking under the stick turns to the walk
     * on its own; this covers the rest: an archer's aim, a live target it stands and watches, and guided movement
     * (short or stuck path moves, strafing), which slides the body without the stick.
     */
    static Vec3 facingTarget(Host h, Vec3 aim, Vec3 movement) {
        Mob mob = h.mob;
        if (aim != null) return aim;
        if (h.walking) return null;
        LivingEntity target = mob.getTarget();
        if (target != null && target.isAlive() && target.distanceToSqr(mob) < FACE_TARGET_RANGE * FACE_TARGET_RANGE) {
            return target.getEyePosition();
        }
        Vec3 flat = movement.multiply(1, 0, 1);
        if (h.guided && flat.lengthSqr() > 0.02 * 0.02) {
            return mob.getEyePosition().add(flat.normalize().scale(3));
        }
        return null;
    }

    private static int getUpWaitTicks(double healthRatio) {
        return (int) Math.round(Mth.lerp(healthRatio, WOUNDED_GETUP_WAIT_TICKS, HEALTHY_GETUP_WAIT_TICKS));
    }

    private static StepWalk walkingStep(ServerLevel level, Host h, Vec3 movement) {
        Mob mob = h.mob;
        if (h.airborneGuidance || h.body.navigationLanding() || mob.getDeltaMovement().y > 0.1
                || mob.isInWater() || mob.isInLava() || mob.onClimbable() || mob.getNavigation().isDone()) return StepWalk.NONE;
        boolean canBalance = !h.body.usingStepSupport() && mob.tickCount >= h.lowStepUntil
                && h.body.ticks >= h.walkResumeAt;
        double maxStep = HostEnvironment.lowStepHeight(mob);
        if (movement.y > 0.02) {
            if (movement.y > maxStep || !HostEnvironment.canStandAt(level, mob, mob.position())) return StepWalk.NONE;
            return canBalance && NmBody.canBalanceStep(movement.y, h.body.size().body) ? StepWalk.BALANCE : StepWalk.GUIDED;
        }
        if (movement.y < -0.02) {
            double travelled = Math.max(-movement.y, mob.fallDistance);
            if (travelled > maxStep) return StepWalk.NONE;
            double remaining = maxStep - travelled;
            double below = mob.onGround() ? 0 : HostEnvironment.floorDistance(level, mob, mob.getBoundingBox(), remaining);
            if (!mob.onGround() && below >= remaining) return StepWalk.NONE;
            return canBalance && NmBody.canBalanceStep(-travelled - below, h.body.size().body) ? StepWalk.BALANCE : StepWalk.GUIDED;
        }
        if (mob.onGround() && (mob.tickCount < h.lowStepUntil
                || h.body.usingStepSupport() && movement.horizontalDistanceSqr() > 0.0001
                    && !h.body.stairFeetPlanted(HostEnvironment.v3(mob.position())))) return StepWalk.GUIDED;
        var move = mob.getMoveControl();
        HostEnvironment.Step step = HostEnvironment.stepAhead(level, mob, move.getWantedX(), move.getWantedZ());
        return switch (step) {
            case BALANCE_UP, BALANCE_DOWN -> canBalance ? StepWalk.BALANCE : StepWalk.GUIDED;
            case UP, DOWN -> StepWalk.GUIDED;
            case LEVEL, BLOCKED -> StepWalk.NONE;
        };
    }

    private static void guideLowStep(ServerLevel level, Host h, Vec3 feet, Vec3 movement) {
        Mob mob = h.mob;
        if (Math.abs(movement.y) > 0.02) h.lowStepUntil = mob.tickCount + 5;
        Vec3 forward = movement.multiply(1, 0, 1);
        Vec3 direction = forward.lengthSqr() > 0.0004 ? forward.normalize()
                : mob.getLookAngle().multiply(1, 0, 1).normalize();
        h.body.stepSupport(HostEnvironment.v3(feet), HostEnvironment.v3(direction), forward.horizontalDistance(), mob.yBodyRot,
                (x, z) -> HostEnvironment.treadHeight(level, mob, x, z));
        h.walking = true;
        h.guided = false;
        h.slowWalkTicks = 0;
    }

    private static Vec3 prepareLocomotion(Host h, Vec3 movement, boolean balanceStep) {
        NmBody b = h.body;
        if (!h.mob.onGround() && !balanceStep) {
            b.cancelNavigationLanding();
            h.airborneGuidance = true;
        } else if (h.airborneGuidance) {
            h.airborneGuidance = false;
            b.startNavigationLanding();
            h.guidedHipHeight = b.standingHipHeight();
        }
        if (!h.airborneGuidance && !b.navigationLanding() && b.ticks >= h.walkResumeAt
                && (balanceStep || HostEnvironment.walking(h.mob))) {
            Vec3 direction = h.mob.getNavigation().getPath().getNextEntityPos(h.mob)
                    .subtract(h.lastFeet).multiply(1, 0, 1).normalize();
            if (balanceStep && direction.horizontalDistanceSqr() < 0.5) direction = movement.multiply(1, 0, 1).normalize();
            if (direction.horizontalDistanceSqr() > 0.5) {
                if (!h.walking) b.resumeWalking();
                h.walking = true;
                h.guided = false;
                b.walk(direction.x, direction.z, Mth.clamp(movement.horizontalDistance() * 20, 0.75, 2.4));
                return direction;
            }
        }
        Vec3 flat = movement.multiply(1, 0, 1);
        if (!h.airborneGuidance && !b.navigationLanding() && b.ticks >= h.walkResumeAt
                && flat.lengthSqr() > STRAFE_MIN_STEP * STRAFE_MIN_STEP && bowTarget(h.mob) != null) {
            // An archer strafing round its target (no path): the balancer steps after its centre of mass while the
            // body keeps facing the target. Pulling the whole body to vanilla's position instead slides its feet
            // and tips it over its pelvis when the strafe turns about.
            Vec3 direction = flat.normalize();
            if (!h.walking) b.resumeWalking();
            h.walking = true;
            h.guided = false;
            b.strafe(direction.x, direction.z, Mth.clamp(flat.length() * 20, 0.5, 2.0));
            return direction;
        }
        beginGuidance(h);
        return Vec3.ZERO;
    }

    private static void beginGuidance(Host h) {
        if (h.guided) return;
        if (h.walking) h.body.stopWalking();
        h.slowWalkTicks = 0;
        h.walking = false;
        h.guided = true;
        double scale = h.body.size().body;
        h.guidedHipHeight = Mth.clamp(h.body.hipsMc()[1] - h.lastFeet.y, 0.65 * scale, 0.79 * scale);
    }

    private static void moveWithLocomotion(ServerLevel level, Host h, Vec3 feet, Vec3 movement,
                                            Vec3 hips, Vec3 walkingDirection, boolean followBalance,
                                            boolean balanceStep) {
        Vec3 next = new Vec3(hips.x, feet.y, hips.z);
        if (followBalance && h.mob.onGround()) {
            h.slowWalkTicks = 0;
            Vec3 root = HostEnvironment.safeWalk(level, h.mob, next) ? next : h.lastFeet;
            h.mob.setPos(root.x, feet.y, root.z);
            return;
        }
        if (h.walking) {
            double progress = next.subtract(h.lastFeet).dot(walkingDirection);
            Vec3 root = next;
            if (balanceStep) {
                // Put the host hitbox on the terrain under the physical root as the feet cross the edge.
                double scale = h.body.size().body;
                double height = h.body.groundHeight(hips.x, hips.z, h.lastFeet.y - NmBody.BALANCE_STEP_DOWN * scale - 0.02,
                        h.lastFeet.y + NmBody.BALANCE_STEP_UP * scale + 0.02);
                root = Double.isFinite(height) && NmBody.canBalanceStep(height - h.lastFeet.y, scale)
                        ? new Vec3(hips.x, height, hips.z) : null;
            }
            boolean safe = root != null && HostEnvironment.safeWalk(level, h.mob, root);
            h.slowWalkTicks = progress < 0.02 || balanceStep && !safe ? h.slowWalkTicks + 1 : 0;
            if (!h.body.fallen() && h.slowWalkTicks <= 12 && (safe || balanceStep)) {
                if (safe) {
                    h.mob.setPos(root.x, root.y, root.z);
                    if (balanceStep) {
                        h.mob.setOnGround(true);
                        h.mob.fallDistance = 0;
                    }
                }
                return;
            }
            beginGuidance(h);
            h.walkResumeAt = h.body.ticks + 10;
            if (balanceStep) return;
        }
        // Vanilla is standing still: the balancer's own steps move the body, and the mob goes with the pelvis.
        // Pinning the pelvis to the mob here leaves it stepping on the spot, never regaining its balance.
        if (h.mob.onGround() && movement.horizontalDistanceSqr() < 1e-6
                && next.subtract(feet).horizontalDistanceSqr() < 0.25 && HostEnvironment.safeWalk(level, h.mob, next)) {
            h.mob.setPos(next.x, feet.y, next.z);
            return;
        }
        Vec3 target = feet.add(0, h.guidedHipHeight, 0);
        if (hips.distanceToSqr(target) > 0.0004 || movement.lengthSqr() > 0.0004) {
            Vec3 motion = movement.scale(20);
            if (h.mob.onGround()) motion = motion.multiply(1, 0, 1);
            h.body.followNavigation(HostEnvironment.xyz(target), HostEnvironment.xyz(motion));
        }
    }

    private static void updateFire(Host h) {
        boolean onFire = h.mob.isOnFire();
        if (onFire && !h.burning) h.react();
        if (onFire || h.burning) h.body.setBurning(onFire);
        h.burning = onFire;
    }

    private static void updateFall(ServerLevel level, Host h) {
        Mob mob = h.mob;
        NmBody b = h.body;
        int elapsed = b.ticks - h.airTick;
        if (h.air == Air.LAUNCHED) {
            if (mob.getDeltaMovement().y > 0 && !mob.isInWater() && !mob.onClimbable()) return;
            h.air(Air.HIGH_FALL);
            if (!mob.onGround()) b.startHighFall();
        }
        if (h.air == Air.HANGING && elapsed < LEDGE_HANG_TICKS && h.ledge.remains(level, mob)
                && (elapsed < 8 || b.holdingLedge())) {
            b.supportHangingWeight(h.ledge.centre().y);
            return;
        }
        if (h.air != Air.NONE && (mob.onGround() || mob.isInWater() || mob.onClimbable())) {
            h.releaseLedge();
            if (h.air != Air.CATCH_FALL) b.catchFall();
            h.triedGrab = false;
            h.launchHipHeight = Double.NaN;
            h.air(Air.NONE);
            return;
        }
        if (h.air == Air.NONE && longFall(level, mob, mob.getDeltaMovement().y)) beginFall(h);
        if (h.air == Air.HIGH_FALL && tryLedge(level, h, mob.getDeltaMovement().y)) return;
        if (h.air == Air.REACHING && elapsed < LEDGE_REACH_TICKS && h.ledge.remains(level, mob)) {
            if (elapsed > 0) {
                b.turnForLedge(HostEnvironment.xyz(h.ledge.outward()));
                b.approachLedge(HostEnvironment.xyz(h.ledge.centre()), HostEnvironment.xyz(h.ledge.outward()));
            }
            return;
        }
        if (h.air == Air.HANGING || h.air == Air.REACHING) {
            h.releaseLedge();
            h.air(Air.HIGH_FALL);
            b.startHighFall();
        }
        if (h.air == Air.HIGH_FALL) {
            Vec3 feet = HostEnvironment.vector(b.hipsMc()).add(0, -0.7 * b.size().body, 0);
            double depth = Mth.clamp(-b.verticalSpeed() * 0.10, 0.45, 5.0);
            if (HostEnvironment.nearLanding(level, mob, feet, depth)) {
                b.catchFall();
                h.air(Air.CATCH_FALL);
            }
        }
    }

    private static void updateHandSupport(ServerLevel level, Host h, boolean bodyContact) {
        NmBody b = h.body;
        Mob mob = h.mob;
        if (h.air != Air.NONE || h.burning || h.bracing || h.attackSwingUntil != 0 || b.phase != NmBody.Phase.ACTIVE || !mob.onGround()) {
            h.releaseHandSupport();
            return;
        }
        if (h.handSupport != null) {
            if (b.ticks >= h.handSupportUntil || !h.handSupport.remains(level, mob)) h.releaseHandSupport();
            return;
        }
        boolean staggering = !h.locomotion && b.ticks - h.reactionTick <= 18;
        if ((staggering || bodyContact) && b.ticks >= h.handSupportReadyAt) {
            HostEnvironment.HandSupport support = HostEnvironment.handSupport(level, mob, b);
            if (support == null) return;
            b.braceHand(HostEnvironment.xyz(support.point()), HostEnvironment.xyz(support.normal()), support.left());
            h.handSupport = support;
            h.handSupportUntil = b.ticks + 10;
            h.handSupportReadyAt = b.ticks + 22;
        }
    }

    private static HostEnvironment.Vehicle updateVehicle(ServerLevel level, Host h) {
        AABB box = h.mob.getBoundingBox();
        HostEnvironment.Vehicle vehicle;
        if (h.vehicle != null && h.vehicle.isAlive() && h.vehicle.level() == level
                && h.vehicle.getBoundingBox().intersects(box.inflate(4))) {
            vehicle = HostEnvironment.vehicle(h.vehicle);
        } else {
            vehicle = HostEnvironment.threat(level, h.mob);
            h.vehicle = vehicle == null ? null : vehicle.entity();
        }
        boolean approaching = vehicle != null && vehicle.approaching(box)
                && h.body.phase == NmBody.Phase.ACTIVE && h.air == Air.NONE && !h.burning
                && h.body.ticks - h.vehicleHitTick >= 20;
        if (approaching) {
            if (!h.bracing) {
                h.react();
                h.bracing = true;
                h.body.startBrace();
            }
            h.body.controlBrace(HostEnvironment.xyz(vehicle.center()),
                    HostEnvironment.xyz(vehicle.velocity().multiply(1, 0, 1).normalize()),
                    HostEnvironment.xyz(box.getCenter()));
            h.braceTick = h.body.ticks;
        } else if (h.bracing && h.body.ticks - h.braceTick > 5) {
            h.body.stopBrace();
            h.bracing = false;
        }
        return vehicle;
    }

    private static void release(Host h) {
        if (!ACTIVE.remove(h.mob, h)) return;
        BodyIO.sendDrop(h.mob);
        h.body.destroy();
    }

    /** Walking into a standing mob shoves it (the guide's "Bumps": past 2.5 m/s, within 0.7 m, moving toward it). */
    private static void bumps(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            Vec3 pv = velocity(p);
            double speed = Math.hypot(pv.x, pv.z) * 20;
            if (speed < BUMP_MIN_SPEED) continue;
            for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(0.5, 0, 0.5), BodyManager::isHost)) {
                Vec3 to = mob.position().subtract(p.position()).multiply(1, 0, 1);
                if (to.length() > 1.0 || to.length() < 1e-3) continue;
                if (to.normalize().dot(new Vec3(pv.x, 0, pv.z).normalize()) < 0.5) continue;
                // Tracked zombies and dummies already get the same player-box impulse.
                if (ACTIVE.containsKey(mob)) continue;
                Integer last = LAST_BUMP.get(mob);
                if (last != null && mob.tickCount - last < BUMP_COOLDOWN) continue;
                LAST_BUMP.put(mob, mob.tickCount);
                Host h = ensure(mob, level);
                if (h == null || h.body.phase != NmBody.Phase.ACTIVE) continue;
                h.react();
                double k = BUMP_IMPULSE * Math.min(2.0, speed / 4.3);
                Vec3 dir = new Vec3(pv.x, 0, pv.z).normalize().scale(k);
                h.body.shove(null, new double[]{dir.x, dir.y, dir.z}, new double[]{p.getX(), p.getEyeY(), p.getZ()});
            }
        }
    }

    // ------------------------------------------------------------------ hits

    /** Animate a successful vanilla attack on the attacker's rig. The hit has already been applied. */
    public static void meleeAttack(Mob attacker, Entity target) {
        if (!attacker.isAlive() || !isHost(attacker) || !(attacker.level() instanceof ServerLevel level)) return;
        Host h = ACTIVE.get(attacker);
        try {
            if (h == null) h = ensure(attacker, level, true);
            if (h == null) return;
            NmBody b = h.body;
            if (!h.locomotion || h.air != Air.NONE || b.phase != NmBody.Phase.ACTIVE || b.navigationLanding()
                    || b.fallen() || h.burning || attacker.isInWater() || attacker.onClimbable()) return;

            Vec3 point = target.getBoundingBox().getCenter().add(0, target.getBbHeight() * 0.14, 0);
            Vec3 toward = point.subtract(HostEnvironment.vector(b.hipsMc())).multiply(1, 0, 1).normalize();
            if (toward.horizontalDistanceSqr() < 0.5) return;
            h.releaseHandSupport();
            boolean lunge = attacker.onGround() && !b.usingStepSupport();
            if (lunge) {
                b.resumeWalking();
                b.stopWalking();
                h.walking = false;
                h.guided = false;
                h.attackBalanceUntil = b.ticks + ATTACK_BALANCE_TICKS;
            }
            boolean left = attacker.getMainArm() == HumanoidArm.LEFT && !attacker.getMainHandItem().isEmpty();
            b.attackSwing(HostEnvironment.xyz(point), HostEnvironment.xyz(toward), lunge, left);
            h.attackSwingUntil = b.ticks + ATTACK_SWING_TICKS;
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not animate the physical attack for {}", attacker, e);
            if (h != null) release(h);
        }
    }

    public static void golemLaunch(Entity target) {
        if (!(target instanceof Mob zombie) || !(target.level() instanceof ServerLevel) || !isHost(zombie)) return;
        Vec3 speed = zombie.getDeltaMovement();
        RagdollEntity corpse = GOLEM_CORPSES.remove(zombie);
        if (speed.y <= 0.04) return;
        Host h = ACTIVE.get(zombie);
        try {
            if (corpse != null) {
                if (!corpse.isRemoved() && corpse.physicsBody() != null) {
                    // Tune against the vanilla throw since corpses use Delirium gravity and damping.
                    Vec3 throwSpeed = speed.multiply(CORPSE_LAUNCH_HORIZONTAL, CORPSE_LAUNCH_VERTICAL,
                            CORPSE_LAUNCH_HORIZONTAL).scale(20);
                    corpse.physicsBody().launch(HostEnvironment.xyz(throwSpeed));
                }
                return;
            }
            if (h == null || !zombie.isAlive()) return;
            h.react();
            h.triedGrab = false;
            h.air(Air.LAUNCHED);
            h.launchHipHeight = Mth.clamp(h.body.hipsMc()[1] - zombie.getY(), 0.18, 0.82);
            h.body.launch(HostEnvironment.xyz(speed.scale(20)));
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not launch the physics body for {}", zombie, e);
            if (h != null) release(h);
        }
    }

    public static void damageApplied(Mob mob, DamageSource source, float amount) {
        if (DEBUG_GUNS && Tacz.isBullet(source.getDirectEntity())) {
            RagdollForge.LOG.info("[guns] {} hurt by a bullet: {} (health {}), host {}", mob.getId(), amount, mob.getHealth(),
                    ACTIVE.containsKey(mob));
        }
        if (amount <= 0 || !isHost(mob) || !(mob.level() instanceof ServerLevel level)) return;
        Host h = ACTIVE.get(mob);
        boolean rising = h != null && h.body.phase == NmBody.Phase.GETUP;
        boolean physical = isPhysicalHit(source);
        if (!physical && !rising) return;
        try {
            if (h == null) h = ensure(mob, level);
            if (h == null) return;
            boolean onFeet = rising && h.body.interruptGetUpForHit();
            h.react();
            if (physical) {
                applyHit(mob, h.body, source, amount, nmHealth(mob));
            } else {
                Vec3 direction = source.getSourcePosition() == null ? mob.getLookAngle().multiply(-1, 0, -1)
                        : mob.position().subtract(source.getSourcePosition()).multiply(1, 0, 1).normalize();
                Vec3 impulse = direction.scale(18 + 3 * amount);
                h.body.shove(null, HostEnvironment.xyz(impulse), null);
                if (!onFeet) h.body.catchFall();
            }
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not apply a physical hit to {}", mob, e);
            if (h != null) release(h);
        }
    }

    static boolean isPhysicalHit(DamageSource s) {
        return s.is(DamageTypeTags.IS_EXPLOSION) || s.getDirectEntity() instanceof Projectile
                || (s.getEntity() != null && s.getEntity() == s.getDirectEntity());
    }

    /** A damage source on a body: the right GTA IV reaction on the right part. */
    public static void applyHit(Entity owner, NmBody b, DamageSource source, float amount, double health) {
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        b.health = health;
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            if (BLASTED.get(owner) != null && BLASTED.get(owner) == owner.level().getGameTime()) return;   // onDetonate's
            Vec3 pos = source.getSourcePosition() != null ? source.getSourcePosition() : (direct != null ? direct.position() : null);
            if (pos != null) b.explosion(new double[]{pos.x, pos.y, pos.z}, BLAST_RADIUS, BLAST_SPEED);
        } else if (Tacz.isBullet(direct)) {
            // applied with the rest of this tick's bullets (a shotgun's pellets as one blast)
            GunHits.add(owner, direct, amount, attacker instanceof LivingEntity l ? l.getEyePosition() : null);
        } else if (direct instanceof Projectile proj) {
            projectileHit(owner, b, proj, health);
        } else if (attacker != null && attacker == direct) {
            Vec3 eye = attacker.getEyePosition();
            Vec3 look = attacker.getViewVector(1.0f);
            if (attacker instanceof IronGolem && isHost(owner)) {
                Vec3 chest = HostEnvironment.vector(b.chestMc());
                eye = new Vec3(attacker.getX(), chest.y - 0.32, attacker.getZ());
                look = chest.subtract(eye).normalize();
            }
            double k = PUNCH_BASE + PUNCH_PER_DAMAGE * amount;
            if (attacker instanceof Player p && p.isSprinting()) k += SPRINT_BONUS;
            double[] e = {eye.x, eye.y, eye.z}, l = {look.x, look.y, look.z};
            double[] state = b.renderState();
            b.melee(e, l, k);
            if (owner.level() instanceof ServerLevel sw) Wounds.bleedAt(sw, state, e, l, b.lastHit, 0.4, b.size());
        }
    }

    /** Delirium's room's explosion: parts within 5 m thrown at up to 15 m/s. */
    static final double BLAST_RADIUS = 5, BLAST_SPEED = 15;
    /** Bodies an explosion threw at its detonation, and the game tick: its damage then adds no second blast. */
    private static final Map<Entity, Long> BLASTED = new WeakHashMap<>();

    /**
     * An explosion goes off: every host and corpse in its reach is thrown, before (and whether or not) its damage
     * lands. The damage can't carry it: a TACZ rocket's own hit just before leaves the mob invulnerable to the
     * blast's smaller damage, so vanilla never applies it (and TACZ's blast barely knocks anything back, the push
     * TNT's throw rides on).
     */
    static void onDetonate(ServerLevel level, Vec3 at, List<Entity> affected) {
        double[] center = {at.x, at.y, at.z};
        for (Entity e : affected) {
            if (e.position().distanceToSqr(at) > (BLAST_RADIUS + 1) * (BLAST_RADIUS + 1)) continue;
            try {
                NmBody body = null;
                if (e instanceof Mob mob && isHost(mob) && mob.isAlive()) {
                    Host h = ensure(mob, level);
                    if (h == null) continue;
                    h.react();
                    body = h.body;
                } else if (e instanceof RagdollEntity r && r.physicsBody() != null) {
                    body = r.physicsBody();
                    body.cancelGetUp();
                }
                if (body == null) continue;
                body.explosion(center, BLAST_RADIUS, BLAST_SPEED);
                BLASTED.put(e, level.getGameTime());
            } catch (RuntimeException ex) {
                RagdollForge.LOG.error("Could not throw {} with an explosion", e, ex);
            }
        }
    }

    /** A projectile on a body: the shot reaction on the struck part, the arrow stuck where it went in, blood. */
    public static void projectileHit(Entity owner, NmBody b, Projectile proj, double health) {
        Vec3 v = proj.getDeltaMovement().scale(20);
        if (v.lengthSqr() < 1e-6) return;
        Vec3 back = proj.position().subtract(v.normalize().scale(3));
        double[] from = {back.x, back.y, back.z}, dir = {v.x, v.y, v.z};
        double[] state = b.renderState();
        b.shot(from, dir, health, v.length() * ARROW_PUSH_PER_SPEED, isHost(owner));
        if (proj instanceof AbstractArrow arrow && arrow.getPierceLevel() == 0) {
            Wounds.addArrow(owner, state, from, dir, b.size());
        }
        if (owner.level() instanceof ServerLevel sw) Wounds.bleedAt(sw, state, from, dir, b.lastHit, 1.0, b.size());
    }

    // ------------------------------------------------------------------ guns (TACZ)

    /** This tick's bullets on each body, as GTA IV's weapon reactions; before the bodies step. */
    private static void applyGunHits(ServerLevel level) {
        for (Map.Entry<Entity, GunHits.Batch> entry : GunHits.drain(level).entrySet()) {
            Entity target = entry.getKey();
            GunHits.Batch batch = entry.getValue();
            if (target.level() != level || target.isRemoved() || batch.pellets.isEmpty()) continue;
            NmBody body;
            double health;
            boolean living;
            Host h = target instanceof Mob m ? ACTIVE.get(m) : null;
            if (h != null) {
                if (!h.mob.isAlive()) continue;
                h.react();
                body = h.body;
                health = nmHealth(h.mob);
                living = true;
            } else if (target instanceof RagdollEntity r && r.physicsBody() != null) {
                body = r.physicsBody();
                body.cancelGetUp();
                health = r.isCorpse() ? 0 : 150;
                living = false;
            } else {
                continue;
            }
            try {
                applyGunBatch(level, body, batch, health, living);
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Could not apply gun hits to {}", target, e);
                if (h != null) release(h);
            }
        }
    }

    private static void applyGunBatch(ServerLevel level, NmBody body, GunHits.Batch batch, double health, boolean living) {
        Tacz.Profile gun = batch.profile;
        double[] state = body.renderState();
        double[] hips = body.hipsMc();
        List<double[]> rays = new ArrayList<>();
        for (GunHits.Pellet p : batch.pellets) {
            // The physical body decides the part (TACZ's headshot verdict is made on the upright vanilla box, which a
            // staggering or lying body has left). Start the ray 2 m before the body: a bullet is hit-tested from where
            // it began its tick, which can be tens of blocks away, and the blood is placed along this ray.
            double[] dir = dev.ragdoll.pose.M.norm(p.dir());
            double along = dev.ragdoll.pose.M.dot(dev.ragdoll.pose.M.sub(hips, p.from()), dir);
            // (or after it: a bullet caught on the stretch it has just flown is already past the body)
            double[] from = dev.ragdoll.pose.M.add(p.from(), dev.ragdoll.pose.M.mul(dir, along - 2));
            rays.add(new double[]{from[0], from[1], from[2], dir[0], dir[1], dir[2]});
        }
        boolean dead = body.phase == NmBody.Phase.DEAD;
        if (gun.shotgun() && rays.size() > 1) {
            // GTA IV's shotgun task pushes each pellet itself; its force is tuned to this body's size. A corpse takes
            // no task (the pellets go one by one, as shots on the dead), so each pellet pushes for itself.
            double force = Mth.clamp(20 + 6 * rays.size(), 40, 90);
            double perPellet = dead ? gun.pushFor(batch.damage() / rays.size()) : 0;
            body.gunShotgun(rays, health, perPellet, gun.set(), force, living);
        } else {
            for (int i = 0; i < rays.size(); i++) {
                double[] r = rays.get(i);
                body.gunShot(new double[]{r[0], r[1], r[2]}, new double[]{r[3], r[4], r[5]}, health,
                        gun.pushFor(batch.pellets.get(i).damage()), gun.set(), gun.force(), living);
            }
        }
        if (dead && batch.killing) {
            // Pushes at points fling only the struck limbs of a limp body: the blow that killed it carries it all.
            double total = 0;
            double[] dir = new double[3];
            for (int i = 0; i < rays.size(); i++) {
                total += gun.pushFor(batch.pellets.get(i).damage());
                for (int k = 0; k < 3; k++) dir[k] += rays.get(i)[3 + k];
            }
            double flat = Math.hypot(dir[0], dir[2]);
            if (flat > 1e-6) {
                double speed = Math.min(KILL_KICK_MAX, total / KILL_KICK_NS_PER_SPEED);
                body.kick(new double[]{dir[0] / flat * speed, speed * 0.15, dir[2] / flat * speed});
            }
        }
        double strength = gun.shotgun() ? 0.35 : 0.8;
        for (double[] r : rays) {
            Wounds.bleedAt(level, state, new double[]{r[0], r[1], r[2]}, new double[]{r[3], r[4], r[5]}, body.lastHit, strength, body.size());
        }
        if (DEBUG_GUNS) {
            for (int i = 0; i < rays.size(); i++) {
                double[] r = rays.get(i);
                Wounds.Entry e = Wounds.entry(state, new double[]{r[0], r[1], r[2]}, new double[]{r[3], r[4], r[5]}, 12, body.size());
                double[] hipsNow = body.hipsMc();
                RagdollForge.LOG.info("[guns] {} pellet {}/{}: dmg {} headshot {} from {} blocks, body entry {}, last hit {}, hips {}, health {}, phase {}, fallen {}",
                        gun.type(), i + 1, rays.size(), batch.pellets.get(i).damage(), batch.pellets.get(i).headshot(),
                        String.format("%.1f", Math.sqrt(Math.pow(r[0] - hipsNow[0], 2) + Math.pow(r[1] - hipsNow[1], 2) + Math.pow(r[2] - hipsNow[2], 2))),
                        e == null ? "none" : "box " + e.part() + " at " + fmt(e.world()), fmt(body.lastHit), fmt(hipsNow),
                        String.format("%.0f", health), body.phase, body.fallen());
            }
        }
    }

    private static final boolean DEBUG_GUNS = Boolean.getBoolean("activeragdoll.debugGuns");

    private static String fmt(double[] v) {
        return v == null ? "null" : String.format("(%.2f, %.2f, %.2f)", v[0], v[1], v[2]);
    }

    /**
     * Where a TACZ bullet crosses a drawn body this tick that TACZ itself didn't hit, or null: first along the stretch
     * it has just flown (a bullet fired close by crosses the body in its first tick, before any later check), then
     * along the stretch it will fly next. `hitbox` (or null): a stretch through it is TACZ's to take.
     */
    private static Vec3 bulletCrossing(ServerLevel level, Projectile bullet, double[] state, AABB hitbox, BipedSize size) {
        Vec3 now = bullet.position(), v = bullet.getDeltaMovement();
        Vec3[][] stretches = {{new Vec3(bullet.xo, bullet.yo, bullet.zo), now}, {now, now.add(v)}};
        for (int i = 0; i < stretches.length; i++) {
            Vec3 from = stretches[i][0], to = stretches[i][1], step = to.subtract(from);
            double len = step.length();
            if (len < 0.1) continue;
            Wounds.Entry e = Wounds.entry(state, new double[]{from.x, from.y, from.z}, new double[]{step.x, step.y, step.z}, len + 0.3, size);
            if (e == null) continue;
            Vec3 at = new Vec3(e.world()[0], e.world()[1], e.world()[2]);
            if (i == 1 && hitbox != null && hitbox.clip(from, to).isPresent()) return null;   // TACZ takes it next tick
            if (blocked(level, bullet, from, at)) return null;
            return at;
        }
        return null;
    }

    /**
     * TACZ bullets crossing a ragdolled host's drawn body but missing its vanilla hitbox (an upright box at the hips
     * while the body lies on the ground): hit it with the bullet's own damage.
     */
    private static void catchBullets(ServerLevel level, Host h) {
        double[] state = h.body.renderState();
        AABB body = BodyIO.bounds(state, h.body.size());
        for (Projectile bullet : level.getEntitiesOfClass(Projectile.class, body.inflate(BULLET_LOOKOUT),
                e -> e.isAlive() && Tacz.isBullet(e) && !Tacz.isExplosive(e))) {
            Entity owner = bullet.getOwner();
            if (owner == h.mob || GunHits.has(h.mob, bullet)) continue;
            Vec3 at = bulletCrossing(level, bullet, state, h.mob.getBoundingBox().inflate(0.3), h.body.size());
            if (at == null) continue;
            float damage = Tacz.damage(bullet, at, 4f);
            h.mob.invulnerableTime = 0;
            h.mob.hurt(level.damageSources().thrown(bullet, owner), damage);
            bullet.discard();
            if (!h.mob.isAlive() || ACTIVE.get(h.mob) != h) return;
        }
    }

    /** The same for a corpse or dummy (TACZ doesn't hit them itself): no damage, only the hit. */
    public static void catchBullets(ServerLevel level, RagdollEntity ragdoll, double[] state) {
        if (!Tacz.loaded() || state == null) return;
        AABB body = BodyIO.bounds(state, ragdoll.size());
        for (Projectile bullet : level.getEntitiesOfClass(Projectile.class, body.inflate(BULLET_LOOKOUT),
                e -> e.isAlive() && Tacz.isBullet(e) && !Tacz.isExplosive(e))) {
            if (GunHits.has(ragdoll, bullet)) continue;
            Vec3 at = bulletCrossing(level, bullet, state, null, ragdoll.size());
            if (at == null) continue;
            GunHits.add(ragdoll, bullet, Tacz.damage(bullet, at, 4f), null);
            bullet.discard();
        }
    }

    private static boolean blocked(ServerLevel level, Entity bullet, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bullet))
                .getType() == HitResult.Type.BLOCK;
    }

    /**
     * Arrows that cross a ragdolled host's drawn body but miss its vanilla hitbox (which stays an
     * upright box at the hips while the body lies on the ground): hit it through the normal damage path.
     */
    private static void catchArrows(ServerLevel level, Host h) {
        double[] state = h.body.renderState();
        AABB area = BodyIO.bounds(state, h.body.size()).inflate(4);
        for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, area, Entity::isAlive)) {
            if (((ArrowAccessor) arrow).activeragdoll$isInGround()) continue;
            if (arrow.getOwner() == h.mob) continue;
            Vec3 v = arrow.getDeltaMovement();
            double len = v.length();
            if (len < 0.1) continue;
            Wounds.Entry e = Wounds.entry(state, new double[]{arrow.getX(), arrow.getY(), arrow.getZ()}, new double[]{v.x, v.y, v.z}, len + 0.3,
                    h.body.size());
            if (e == null) continue;
            if (h.mob.getBoundingBox().inflate(0.3).clip(arrow.position(), arrow.position().add(v)).isPresent()) continue; // vanilla takes it
            float dmg = (float) Math.ceil(Mth.clamp(len * arrow.getBaseDamage(), 0, Integer.MAX_VALUE));
            h.mob.hurt(level.damageSources().arrow(arrow, arrow.getOwner()), dmg);
            level.playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 1.0f, 1.1f);
            arrow.discard();
            if (!h.mob.isAlive()) return;
        }
    }

    /** Debug: shove every host mob / dummy near a point. */
    public static int shoveNear(ServerLevel level, Vec3 at, Vec3 dir, double strength, Vec3 lookAt) {
        int n = 0;
        double[] imp = {dir.x * strength, dir.y * strength, dir.z * strength};
        double[] look = {lookAt.x, lookAt.y, lookAt.z};
        for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(6), BodyManager::isHost)) {
            Host h = ensure(mob, level);
            if (h != null && h.body.phase == NmBody.Phase.ACTIVE) {
                h.react();
                h.body.shove(null, imp, look);
                n++;
            }
        }
        for (RagdollEntity r : level.getEntities(RagdollForge.RAGDOLL.get(), e -> e.position().distanceToSqr(at) < 36)) {
            if (r.shove(imp, look)) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ death

    /** The mob died: its body (taken over now if it had none) goes limp and becomes a corpse entity. */
    public static boolean onDeath(LivingEntity host, DamageSource source, ServerLevel level) {
        if (!(host instanceof Mob mob)) return false;
        Host h = ACTIVE.remove(mob);
        if (h == null) {
            h = ensure(mob, level);
            if (h == null) return false;
            ACTIVE.remove(mob);
            if (isPhysicalHit(source)) applyHit(mob, h.body, source, 4f, 0);
        }
        h.body.die();
        RagdollEntity r = new RagdollEntity(RagdollForge.RAGDOLL.get(), level);
        r.initFromBody(h.body, true);
        r.captureEquipment(host);
        if (!level.addFreshEntity(r)) {
            h.body.destroy();
            BodyIO.sendDrop(mob);
            return false;
        }
        Wounds.transfer(mob, r);
        GunHits.transfer(mob, r);   // the killing shot lands on the corpse
        if (source.getDirectEntity() instanceof IronGolem) GOLEM_CORPSES.put(mob, r);
        return true;
    }

    public static List<Host> active() {
        return List.copyOf(ACTIVE.values());
    }

    /** Where a mob's chest is drawn: its physical body's while Delirium drives it, else the vanilla box's (for tests). */
    public static Vec3 drawnChest(Mob mob) {
        Host h = ACTIVE.get(mob);
        return h != null ? HostEnvironment.vector(h.body.chestMc()) : mob.position().add(0, 1.25, 0);
    }

    /** Whether Delirium drives this mob now (for tests). */
    public static boolean hasBody(Mob mob) {
        return ACTIVE.containsKey(mob);
    }
}
