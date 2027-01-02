package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.CowBodyEntity;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.compat.CombatStrike;
import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.BodyContacts;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;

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

    public static final Set<EntityType<?>> HOST_TYPES = java.util.Collections.unmodifiableSet(new java.util.AbstractSet<>() {
        public java.util.Iterator<EntityType<?>> iterator() {return new java.util.ArrayList<EntityType<?>>(HostTypes.types()).iterator();}
        public int size() {return HostTypes.types().size();}
        public boolean contains(Object type) {return HostTypes.types().contains(type);}
    });
    // impulses in N s (kg m/s). The guide: 60 is a solid shove, 200 knocks most people down.
    public static final double PUNCH_BASE = 45, PUNCH_PER_DAMAGE = 7, SPRINT_BONUS = 40;
    private static final double MELEE_KNOCKBACK_SPEED = 1.6, ARROW_PUNCH_SPEED = 2.2;
    private static final double MAX_ENCHANTMENT_PUSH = 5;
    public static final double ARROW_PUSH_PER_SPEED = 0.8;     // * projectile speed (blocks/s)
    public static final double BUMP_IMPULSE = 30, BUMP_MIN_SPEED = 2.5;
    public static final int BUMP_COOLDOWN = 50, TERRAIN_INTERVAL = 5;
    private static final int LEDGE_REACH_TICKS = 10, LEDGE_HANG_TICKS = 22;
    private static final int ATTACK_SWING_TICKS = 6, ATTACK_BALANCE_TICKS = 15;
    private static final int ARROW_REACH_TICKS = 20;
    private static final double ZOMBIE_REACH_RANGE = 6;
    private static final double CORPSE_LAUNCH_VERTICAL = 0.48, CORPSE_LAUNCH_HORIZONTAL = 0.28;

    private enum Air { NONE, LAUNCHED, HIGH_FALL, REACHING, HANGING, CATCH_FALL }
    private enum StepWalk { NONE, BALANCE, GUIDED }

    static final class Host {
        final Mob mob;
        final NmBody body;
        final ImpactContacts impacts = new ImpactContacts();
        boolean terminalPose;
        int terrainTimer, reactionTick, slowWalkTicks, airTick, braceTick, vehicleHitTick = -20;
        boolean descendingSteps;
        int walkResumeAt, playerContactUntil, lowStepUntil, jumpAssistUntil;
        int pivotStarted, turnSettleUntil;
        int handSupportUntil, handSupportReadyAt;
        int attackSwingUntil, attackBalanceUntil;
        private Wounds.Entry pendingArrowWound;
        private Vec3 pendingArrowStep;
        private int arrowReachUntil;
        long lastSwingTick = Long.MIN_VALUE;
        Vec3 thrustStep = Vec3.ZERO;
        int thrustTicks;
        final TerrainImpacts terrain = new TerrainImpacts();
        long lastRangedShot = -1;
        HumanoidGun.Release gunRelease;
        boolean locomotion, walking, guided, airborneGuidance, burning, bracing, triedGrab;
        boolean stepObstacleBlocked;
        float stepPace = 1;
        final HostRecovery recovery = new HostRecovery();
        double guidedHipHeight;
        double launchHipHeight = Double.NaN;
        Vec3 combatVelocity = Vec3.ZERO;
        int footingUntil, replantAfter;
        Vec3 lastFeet;
        ArrowImpact lethalArrow;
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

        boolean reachingForWound() {
            return pendingArrowWound != null || arrowReachUntil != 0;
        }

        // A new host may rebuild its rig on the first knockback step. Start the reach
        // afterwards, using the entry on the replanted body.
        void finishArrowHit() {
            // The first grounded solve can replant the rig. Let the feet follow the
            // physical centre of mass AFTER that handoff. Never reapply Punch or lift.
            if (pendingArrowStep != null) {
                // The first solve can plant a new rig. After that, keep the backstep physical
                // even on a head hit (no wound reach), or a strafe reset snaps it upright.
                replantAfter = Math.max(replantAfter, footingUntil);
                Vec3 step = pendingArrowStep;
                pendingArrowStep = null;
                if (locomotion && impactOnFoot() && mob.onGround() && !body.fallen()
                        && !body.navigationLanding() && !body.usingStepSupport()) {
                    Vec3 axis = step.normalize();
                    double speed = HostEnvironment.vector(body.motionMc()).dot(axis);
                    double add = Mth.clamp(step.length() - speed, 0, step.length() * 1.7);
                    if (add > .01) body.kick(HostEnvironment.xyz(axis.scale(add)));
                }
            }
            if (pendingArrowWound == null) return;
            var wound = pendingArrowWound;
            pendingArrowWound = null;
            if (body.phase != NmBody.Phase.ACTIVE || body.fallen() || !body.balancing() || body.severedMask() != 0) return;
            body.reachForArrowWound(wound.part(), wound.local(), wound.localDir());
            arrowReachUntil = body.ticks + ARROW_REACH_TICKS;
        }

        void stopArrowReach() {
            pendingArrowStep = null;
            pendingArrowWound = null;
            if (arrowReachUntil == 0) return;
            arrowReachUntil = 0;
            // The SDK has no individual stop command for a low-level shot. Restore balance
            // only if we still own it. A fall, grab or subsequent reaction takes priority.
            if (body.phase == NmBody.Phase.ACTIVE && air == Air.NONE && !burning && !bracing && handSupport == null
                    && !body.fallen() && body.balancing() && !body.taskRunning()) body.restoreBalanceAfterArrow();
        }

        boolean current() { return ACTIVE.get(mob) == this; }
        boolean canRecover() { return !burning && !bracing && air == Air.NONE; }

        void reactFromWalk() {
            if (locomotion) recovery.rememberRoute(mob);
            react();
        }

        void react() {
            impacts.cancel(body);
            body.stopPartial();
            if (terminalPose) {
                body.stopGroundInjury();
                terminalPose = false;
            }
            stopArrowReach();
            if (locomotion) dev.ragdoll.forge.compat.CombatInterrupt.cancel(mob);
            stopAttackSwing();
            attackBalanceUntil = 0;
            thrustTicks = 0;
            body.lookAlong(null);
            lastRangedShot = -1;
            releaseHandSupport();
            if (ledge != null) {
                releaseLedge();
                air(Air.HIGH_FALL);
            }
            body.finishStepSupport();
            descendingSteps = false;
            lowStepUntil = 0;
            body.cancelNavigationLanding();
            body.cancelGetUp();
            recovery.interrupt();
            body.resetGetUpWait();
            mob.getNavigation().stop();
            stopMovementInput(mob);
            if (walking) {
                body.stopWalking();
                walking = false;
            }
            setStepAssist(mob, false);
            locomotion = false;
            guided = false;
            airborneGuidance = false;
            jumpAssistUntil = 0;
            pivotStarted = turnSettleUntil = 0;
            reactionTick = body.ticks;
            footingUntil = 0;
            combatVelocity = Vec3.ZERO;
            body.refreshWaterAfterReaction();
        }

        boolean showCombatPose(boolean allowMelee) {
            return !terminalPose && !reachingForWound() && (HumanoidGun.usesPose(mob) ? body.showingHumanoidGun() : allowMelee && combatPoseAllowed());
        }

        boolean combatPoseAllowed() {
            return locomotion && !terminalPose && body.phase == NmBody.Phase.ACTIVE && air == Air.NONE && mob.onGround()
                    && !burning && !bracing && !airborneGuidance && handSupport == null
                    && !body.usingStepSupport() && !body.navigationLanding();
        }

        int rangedShotAge() {
            long elapsed = mob.level().getGameTime() - lastRangedShot;
            return lastRangedShot >= 0 && elapsed >= 0 && elapsed <= Byte.MAX_VALUE ? (int) elapsed : -1;
        }

        boolean followingLaunch() { return Double.isFinite(launchHipHeight); }
        boolean impactOnFoot() { return air == Air.NONE && !airborneGuidance && !followingLaunch(); }

        void air(Air next) {
            air = next;
            airTick = body.ticks;
        }
    }

    private static final Map<Mob, Host> ACTIVE = new IdentityHashMap<>();
    static final String SIMULATE_HEADLESS = "activeragdoll.testSimulateWithoutPlayers";
    private static final GunHits GUN_HITS = new GunHits();
    // The golem adds its vertical velocity after the damage call has already spawned the corpse.
    private static final Map<Mob, RagdollEntity> GOLEM_CORPSES = new WeakHashMap<>();
    private static final Map<Entity, Integer> LAST_BUMP = new WeakHashMap<>();
    private static final Map<Mob, Integer> TAKEOVER_RETRY = new WeakHashMap<>();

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

    private static NmBody projectileBody(Entity target) {
        Host host = target instanceof Mob mob ? ACTIVE.get(mob) : null;
        if (host != null) return host.body;
        return target instanceof RagdollEntity ragdoll ? ragdoll.physicsBody() : null;
    }

    private static final Map<Mob, AnimationFrames.Gait> LAST_GAIT = new WeakHashMap<>();

    public static boolean hasPhysicalBody(Entity target) {
        return projectileBody(target) != null;
    }

    /** Null leaves the vanilla eye-position check in charge of upright or untracked mobs. */
    public static Boolean physicalSuffocation(Mob mob, ServerLevel level) {
        Host host = ACTIVE.get(mob);
        if (host == null || host.locomotion) return null;
        NmBody body = host.body;
        Vec3 head = HostEnvironment.vector(body.headCenterMc());
        if (!headInsideSolid(level, mob, body, head)) return false;
        // A loose head can clip the wall as the body folds. Only an enclosed body can suffocate.
        Vec3 hips = HostEnvironment.vector(body.hipsMc());
        double core = .20 * body.size().body;
        return level.collidesWithSuffocatingBlock(mob, AABB.ofSize(hips, core, core, core));
    }

    private static boolean headInsideSolid(ServerLevel level, Mob mob, NmBody body, Vec3 head) {
        double width = .22 * body.size().part(Skeleton.HEAD);
        return level.collidesWithSuffocatingBlock(mob, AABB.ofSize(head, width, width, width));
    }

    public static boolean hasProjectileBody(Entity target) {
        return hasPhysicalBody(target) || isAnimatedHost(target)
                || (target instanceof CowBodyEntity cow && cow.isCorpse()) || CowBodyEntity.attached(target) != null;
    }

    public static boolean isAnimatedHost(Entity target) {
        return target instanceof Mob mob && (animatedLocomotion() || HostTypes.swimming(mob)) && mob.isAlive() && isHost(mob)
                && !HostTypes.usesNativePose(mob);
    }

    /** The vanilla box is adequate for finding nearby bodies, with room for extended limbs. */
    public static List<Entity> projectileBodies(Projectile projectile, Vec3 from, Vec3 to) {
        Entity owner = projectile.getOwner();
        return projectile.level().getEntities(projectile, new AABB(from, to).inflate(2),
                target -> target != owner && target.isAlive() && !target.isSpectator()
                        && (owner == null || !target.isPassengerOfSameVehicle(owner)) && hasProjectileBody(target));
    }

    /** Keep the model-space height from the original contact, before the hit changes the pose. */
    public record ProjectileContact(Vec3 position, int part, double localY, HumanoidGun.Pose gunPose) {
        public ProjectileContact(Vec3 position, int part, double localY) {
            this(position, part, localY, null);
        }
    }

    public static ProjectileContact projectileContact(Entity target, Vec3 from, Vec3 to) {
        var cow = CowBodyEntity.targetPose(target, 1);
        if (cow != null) {
            var hit = CowParts.trace(cow, from, to);
            return hit == null ? null : new ProjectileContact(hit.point(), hit.part(), hit.local().y);
        }
        NmBody body = projectileBody(target);
        Vec3 segment = to.subtract(from);
        if (segment.lengthSqr() < 1e-8 || body == null && !isAnimatedHost(target)) return null;
        double[] pose = body == null ? animatedRenderState((Mob) target) : body.renderState();
        Wounds.Entry entry = Wounds.entry(pose, HostEnvironment.xyz(from), HostEnvironment.xyz(segment),
                segment.length(), body == null ? HostTypes.size(target) : body.size(), slimProjectileBody(target));
        if (entry == null) return null;
        // Sample the same pose as the raycast, before damage can switch an animated
        // mob to physics or pull a wounded arm out of its grip.
        HumanoidGun.Pose gunPose = null;
        if (target instanceof Mob mob && HumanoidGun.handHit(entry.part(), entry.local()[1])
                && HumanoidGun.holding(mob)) {
            gunPose = HumanoidGun.held(mob, pose, body == null && HostTypes.swimming(mob),
                    body == null || body.showingHumanoidGun());
        }
        return new ProjectileContact(HostEnvironment.vector(entry.world()), entry.part(), entry.local()[1], gunPose);
    }

    private static boolean slimProjectileBody(Entity target) {
        return RagdollOptions.skeletonHitbox() == RagdollOptions.SkeletonHitbox.SLIM
                && ImpactMaterial.skeletonModel(target);
    }

    public static void register(IEventBus bus) {
        bus.addListener((LivingFallEvent event) -> {
            if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) return;
            Host host = ACTIVE.get(mob);
            if (host != null && host.terrain.alreadyLanded(mob.tickCount)) event.setCanceled(true);
        });
        // A queued attack can run outside Mob.serverAiStep or bypass Mob.doHurtTarget.
        // Only reject direct melee damage. Arrows already in flight and thorns still work.
        bus.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) -> {
            DamageSource source = event.getSource();
            if (source.getDirectEntity() instanceof Mob mob && source.getEntity() == mob
                    && (source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)
                    || source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK_NO_AGGRO))
                    && isRecoveringFromHit(mob)) event.setCanceled(true);
        });
        bus.addListener(BladeContact::clash);
        bus.addListener((AttackEntityEvent event) -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            if (player.getMainHandItem().is(RagdollForge.GRAVITY_GUN.get())) {
                event.setCanceled(true);
                return;
            }
            Entity target = event.getTarget();
            NmBody body = projectileBody(target);
            if (body != null && playerMeleeContact(player, body) == null) event.setCanceled(true);
        });
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)
                    || !(event.getEntity() instanceof Projectile projectile)
                    || !(projectile.getOwner() instanceof Mob mob)
                    || !(projectile instanceof AbstractArrow || projectile instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity
                        || Tacz.isBullet(projectile) && HumanoidGun.holding(mob))) return;
            Host host = ACTIVE.get(mob);
            if (isRecoveringFromHit(mob) && projectile.tickCount == 0) {
                event.setCanceled(true);
                return;
            }
            if (host != null && host.combatPoseAllowed()) {
                host.stopArrowReach();
                host.lastRangedShot = level.getGameTime();
                host.footingUntil = Math.max(host.footingUntil,host.body.ticks + 20);
            }
            if (animatedLocomotion() && isHost(mob)) {
                AnimationCombat.shot(mob);
                dev.ragdoll.forge.net.Net.toTracking(mob, new dev.ragdoll.forge.net.Net.Shot(mob.getId()));
            }
        });
        bus.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                GUN_HITS.discard(level);
                CowBodyEntity.unload(level);
                DropWorld.unload(level);
                for (Host h : List.copyOf(ACTIVE.values())) {
                    if (h.mob.level() == level) {
                        SuspendedPose.save(h);
                        release(h);
                    }
                }
            }
        });
        bus.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) -> {
            for (Host h : List.copyOf(ACTIVE.values())) release(h);
            LAST_POS.clear();
            PLAYER_VEL.clear();
            TAKEOVER_RETRY.clear();
            LAST_GAIT.clear();
            GOLEM_CORPSES.clear();
            BodyIO.clear();
            ItemPhysics.clearProfiles();
            PhysicsExecutor.shutdown();
        });
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel().isClientSide()) return;
            if (event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item) DropWorld.leave(item);
            if (event.getEntity() instanceof Player player) GravityGun.releaseBy(player);
            if (event.getEntity() instanceof Mob m) {
                Duels.leave(m);
                BladeContact.clear(m);
                AnimationCombat.remove(m);
                LAST_GAIT.remove(m);
                GOLEM_CORPSES.remove(m);
                Host h = ACTIVE.remove(m);
                if (h != null) {
                    try {
                        setStepAssist(m, false);
                        GravityGun.releaseTarget(m);
                        if (m.isAlive() && m.getRemovalReason() != null && !m.getRemovalReason().shouldDestroy()) {
                            SuspendedPose.save(h);
                        }
                        Dismemberment.save(m, h.body);
                    } finally {
                        h.body.destroy();
                    }
                }
            }
        });
        bus.addListener((ExplosionEvent.Detonate event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                onDetonate(level, event.getExplosion(), event.getAffectedEntities());
            }
        });
        bus.addListener((LevelTickEvent.Post event) -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Duels.tick(level);
                tickWorld(level);
                DropWorld.tick(level);
            }
        });
        bus.addListener((PlayerEvent.StartTracking event) -> {
            Entity entity = event.getTarget();
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            if (entity instanceof net.minecraft.world.entity.item.ItemEntity item && ItemPhysics.enabled(item)) {
                ItemPhysics.sendTo(item, player);
            }
            if (entity.getPersistentData().getBoolean("RagdollCorpseCreated"))
                Net.toPlayer(player, new Net.CorpseCreated(entity.getId()));
            if (Wounds.has(entity)) Wounds.send(entity, player);
            if(entity.getPersistentData().contains(BloodMarks.KEY))dev.ragdoll.forge.net.Net.toPlayer(player,new dev.ragdoll.forge.net.Net.Marks(entity.getId(),BloodMarks.data(entity)));
            if (entity instanceof Mob mob && isHost(mob) && mob.isAlive()) {
                try {
                    Duels.track(mob, player);
                    Host h = animatedLocomotion() ? ACTIVE.get(mob) : ensure(mob, player.serverLevel(), true);
                    if (h != null) BodyIO.sendState(mob, h.body.renderState(), player, h.showCombatPose(true), h.rangedShotAge());
                    else if (isAnimatedHost(mob)) Net.toPlayer(player, new Net.AnimationGait(mob.getId(), AnimationFrames.gait(mob)));
                } catch (RuntimeException e) {
                    RagdollForge.LOG.error("Could not start physical rendering for {}", mob, e);
                }
            }
        });
    }

    public static boolean isHost(Entity e) {
        return HostTypes.eligible(e);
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
        if ((h == null || h.locomotion) && !TerminalInjury.active(mob)) return false;
        stopMovementInput(mob);
        return true;
    }

    /** Whether a host is still in a physical hit reaction and cannot follow navigation. */
    public static boolean isRecoveringFromHit(Mob mob) {
        if (mob.level().isClientSide) return false;
        Host h = ACTIVE.get(mob);
        return h != null && !h.locomotion || TerminalInjury.active(mob);
    }

    /** Whether navigation is currently driving a live physical walking body. */
    public static boolean usesPhysicalWalking(Mob mob) {
        if (mob.level().isClientSide) return false;
        Host h = ACTIVE.get(mob);
        return h != null && h.locomotion;
    }

    public static boolean walkingOnStairs(Mob mob) {
        Host h = ACTIVE.get(mob);
        return h != null && h.body.usingStepSupport();
    }

    public static boolean steppingThroughNavigationTurn(Mob mob) {
        Host host = ACTIVE.get(mob);
        return host != null && host.walking && AnimationOptions.physicalTurning() && host.body.steppingThroughNavigationTurn();
    }

    public static boolean steppingOverObstacle(Mob mob) {
        Host h = ACTIVE.get(mob);
        return h != null && h.body.clearingStepObstacle();
    }

    public static float stairPace(Mob mob, double wantedX, double wantedZ) {
        Host h = ACTIVE.get(mob);
        if (h == null || !h.locomotion || !mob.onGround() || !(mob.level() instanceof ServerLevel level)) return 1;
        h.stepPace = h.stepObstacleBlocked ? 0.25f : HostEnvironment.stairPace(level, mob, wantedX, wantedZ, h.body.usingStepSupport());
        return h.stepPace;
    }

    public static boolean walkInsteadOfJump(Mob mob, double x, double y, double z) {
        Host h = ACTIVE.get(mob);
        if (h == null || !h.locomotion || !(mob.level() instanceof ServerLevel level)
                || mob.isInWater() || mob.isInLava() || mob.onClimbable()) return false;
        HostEnvironment.Step step = HostEnvironment.stepAhead(level, mob, x, z);
        // MoveControl also tests the highest part of the current block, even on an open lower tread.
        double rise = y - mob.getY();
        if (step == HostEnvironment.Step.BLOCKED && mob.onGround() && !mob.getNavigation().isDone()
                && rise > HostEnvironment.lowStepHeight(mob) && rise <= 1.001
                && HostEnvironment.canStandAt(level, mob, new Vec3(x, y, z))) {
            h.jumpAssistUntil = mob.tickCount + 14;
        }
        return step.rises() || step == HostEnvironment.Step.DOWN || step == HostEnvironment.Step.BALANCE_DOWN
                || (step != HostEnvironment.Step.BLOCKED && y - mob.getY() <= HostEnvironment.lowStepHeight(mob)
                    && HostEnvironment.onStairTread(level, mob));
    }

    private static final ResourceLocation STEP_ASSIST = ResourceLocation.fromNamespaceAndPath(RagdollForge.MOD_ID, "step_assist");

    static void setStepAssist(Mob mob, boolean active) {
        var attribute = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT);
        if (attribute == null) return;
        attribute.removeModifier(STEP_ASSIST);
        double extra = 1 - mob.maxUpStep();
        if (active && extra > 0) attribute.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                STEP_ASSIST, extra, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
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

    static void handImpulse(Mob mob,Vec3 force,double give) {
        Host h=ACTIVE.get(mob);
        if (h==null && give>0 && mob.level() instanceof ServerLevel level) h=ensure(mob,level,true);
        if (h==null || h.body.phase!=NmBody.Phase.ACTIVE || !mob.isAlive()) return;
        boolean left=mob.getMainArm()==net.minecraft.world.entity.HumanoidArm.LEFT;
        int arm=left?Skeleton.L_LARM:Skeleton.R_LARM;
        double[] hand=Bleeding.world(h.body.renderState(),arm,dev.ragdoll.pose.M.mul(
                new double[]{left?-.375:.375,-.71,-.08},h.body.size().part(arm)));
        h.body.weaponImpulse(arm,hand,HostEnvironment.xyz(force),give);
    }

    static NmBody gravityBody(Mob mob, ServerLevel level) {
        Host host = ensure(mob, level);
        if (host == null) return null;
        host.react();
        host.bracing = false;
        host.air(Air.NONE);
        host.launchHipHeight = Double.NaN;
        return host.body;
    }

    static void gravityReleased(Mob mob, NmBody body) {
        Host host = ACTIVE.get(mob);
        if (host == null || host.body != body || !mob.isAlive()) return;
        host.air(Air.HIGH_FALL);
        host.triedGrab = false;
        mob.setDeltaMovement(0, body.verticalSpeed() / 20, 0);
        mob.setOnGround(false);
    }

    public static boolean inSimulationRange(ServerLevel level, Entity entity) {
        int distance = RagdollOptions.simulationDistance();
        if (distance == 0) return true;
        if (level.players().isEmpty()) return Boolean.getBoolean(SIMULATE_HEADLESS);
        double limit = (double) distance * distance;
        for (ServerPlayer player : level.players()) {
            if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(entity) <= limit) return true;
        }
        return false;
    }

    private static Host ensure(Mob mob, ServerLevel level, boolean locomotion) {
        return inSimulationRange(level, mob) ? takeOver(mob, level, locomotion) : null;
    }

    private static Host takeOver(Mob mob, ServerLevel level, boolean locomotion) {
        Host h = ACTIVE.get(mob);
        if (h != null) return h;
        HostTypes.Profile profile=HostTypes.profile(mob);
        if (profile == null || locomotion && (!profile.autoWalkingTakeover() || HostTypes.usesNativePose(mob) || HostTypes.swimming(mob))) return null;
        NmSystem nm = nm();
        if (nm == null) return null;
        double[] feet = {mob.getX(), mob.getY(), mob.getZ()};
        Vec3 v = mob.getDeltaMovement();
        double armPitch = !locomotion ? profile.hitArmPitch() : 0;
        double vy = mob.onGround() ? 0 : v.y;
        NmBody body = NmBody.takeOver(nm, feet, mob.yBodyRot, mob.walkAnimation.position(),
                locomotion ? 0 : mob.walkAnimation.speed(), armPitch, new double[]{v.x * 20, vy * 20, v.z * 20},
                BodyIO.collectTerrain(level, feet), HostTypes.size(mob));
        // Until registration succeeds the caller owns the native handles. This also covers
        // strength, animation sampling, suspended poses and equipment compatibility hooks.
        try {
            body.health = nmHealth(mob);
            body.setStrength(1 + 0.6 * mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            h = new Host(mob, body);
            if (SuspendedPose.resume(mob, body, feet)) {
                h.react();
            } else {
                int severed = mob.getPersistentData().getInt(Dismemberment.KEY);
                if (severed == 0 && (animatedLocomotion() || HostTypes.swimming(mob)) && !HostTypes.usesNativePose(mob)) {
                    takeAnimationPose(mob, body, v);
                }
                h.locomotion = locomotion;
                if (locomotion) body.startWalking();
                if (severed != 0) {
                    h.react();
                    Dismemberment.restore(mob, body);
                }
            }
            h.terrainTimer = TERRAIN_INTERVAL;
            setStepAssist(mob, h.locomotion);
            ACTIVE.put(mob, h);
        } catch (RuntimeException | Error failure) {
            body.destroy();
            throw failure;
        }
        mob.getPersistentData().remove(SuspendedPose.KEY);
        TAKEOVER_RETRY.remove(mob);
        LAST_GAIT.remove(mob);
        if (!h.locomotion) dev.ragdoll.forge.compat.CombatInterrupt.cancel(mob);
        return h;
    }

    private static void takeAnimationPose(Mob mob, NmBody body, Vec3 velocity) {
        Vec3 displacement = mob.position().subtract(mob.xo, mob.yo, mob.zo);
        // Ignore placement jumps. A large displacement consistent with velocity can be a real fall.
        if (mob.tickCount < 2 || displacement.lengthSqr() > 1 && displacement.distanceToSqr(velocity) > .25) {
            displacement = Vec3.ZERO;
        }
        if (mob.onGround()) displacement = displacement.multiply(1, 0, 1);
        body.takeLocomotionPose(AnimationFrames.sample(mob, body.origin, 1),
                AnimationFrames.sample(mob, body.origin, 0), NmBody.DT, HostEnvironment.xyz(displacement.scale(20)));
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

    public static List<double[]> corpseMovers(ServerLevel level, RagdollEntity corpse) {
        AABB bounds = corpse.getBoundingBox().inflate(1.5);
        List<double[]> movers = playerBoxes(level, bounds);
        for (Entity vehicle : level.getEntities(corpse, bounds, HostEnvironment::isVehicle)) {
            movers.add(HostEnvironment.vehicle(vehicle).mover());
        }
        return movers;
    }

    private static void tickWorld(ServerLevel level) {
        trackPlayers(level);
        for (ServerPlayer player : level.players()) CowBodyEntity.bump(level, player, velocity(player));
        if (nm() == null) {
            if (animatedLocomotion()) {
                for (Mob mob : level.getEntities(EntityTypeTest.forClass(Mob.class),
                        e -> isAnimatedHost(e) && level.isPositionEntityTicking(e.blockPosition()))) {
                    publishAnimationGait(mob);
                }
            }
            return;
        }
        applyGunHits(level);
        List<Mob> wounded = discoverHosts(level);
        bumps(level);
        // Bumps can take over a swimmer this tick. Update only those still using animation.
        for (Mob mob : wounded) {
            if (mob.isAlive() && !ACTIVE.containsKey(mob)) Bleeding.tickAnimated(mob);
        }
        List<Host> hosts = new ArrayList<>();
        List<NmBody> bodies = new ArrayList<>();
        for (Host h : List.copyOf(ACTIVE.values())) {
            Mob mob = h.mob;
            if (mob.level() != level || ACTIVE.get(mob) != h) continue;
            if (!mob.isAlive() || !isHost(mob)) {
                release(h);
                continue;
            }
            if (!inSimulationRange(level, mob) || !level.isPositionEntityTicking(mob.blockPosition())) {
                SuspendedPose.save(h);
                release(h);
                continue;
            }
            if (mob.position().distanceToSqr(h.lastFeet) > 36) {
                release(h);
                continue;
            }
            hosts.add(h);
            bodies.add(h.body);
        }
        List<? extends RagdollEntity> ragdolls = level.getEntities(RagdollForge.RAGDOLL.get(),
                r -> r.isAlive() && r.physicsBody() != null && level.isPositionEntityTicking(r.blockPosition())
                        && inSimulationRange(level, r));
        for (RagdollEntity ragdoll : ragdolls) bodies.add(ragdoll.physicsBody());
        boolean walkThroughCorpses = RagdollOptions.walkThroughCorpses();
        try {
            BodyContacts.resolve(bodies, true, walkThroughCorpses);
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not resolve ragdoll contacts", e);
        }

        CorpseSteps corpses = new CorpseSteps(level, !walkThroughCorpses && ragdolls.stream().anyMatch(RagdollEntity::isCorpse));
        List<HostStep> hostSteps = new ArrayList<>(hosts.size());
        List<RagdollEntity.CorpseStep> corpseSteps = new ArrayList<>(ragdolls.size());
        List<Runnable> nativeTasks = new ArrayList<>(hosts.size() + ragdolls.size());
        // Stage 1: prepare inputs on the server thread before kicking off parallel native ticks.
        for (Host h : hosts) {
            Mob mob = h.mob;
            if (ACTIVE.get(mob) != h) continue;
            try {
                HostStep step = prepareHost(level, h, corpses);
                if (step == null) release(h);
                else if (step != HostStep.KEEP_NO_STEP) {
                    hostSteps.add(step);
                    nativeTasks.add(step::stepNative);
                }
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Ragdoll of {} failed", mob, e);
                release(h);
            }
        }
        for (RagdollEntity ragdoll : ragdolls) {
            RagdollEntity.CorpseStep step = ragdoll.preparePhysics(level);
            if (step != null) {
                corpseSteps.add(step);
                nativeTasks.add(step::stepNative);
            }
        }
        // Stage 2: run independent native body steps concurrently across worker threads.
        PhysicsExecutor.stepAll(nativeTasks);
        // Stage 3: publish native outputs back to MC entities in deterministic order.
        for (HostStep step : hostSteps) {
            if (ACTIVE.get(step.mob) != step.host) continue;
            try {
                if (!finishHost(level, step)) release(step.host);
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Ragdoll of {} failed", step.mob, e);
                release(step.host);
            }
        }
        for (RagdollEntity.CorpseStep step : corpseSteps) {
            step.entity.finishPhysics(level, step);
        }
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

    private static List<Mob> discoverHosts(ServerLevel level) {
        boolean animated = animatedLocomotion();
        List<Mob> wounded = new ArrayList<>();
        for (Mob mob : level.getEntities(EntityTypeTest.forClass(Mob.class),
                e -> e.isAlive() && isHost(e) && level.isPositionEntityTicking(e.blockPosition())
                        && !ACTIVE.containsKey(e) && inSimulationRange(level, e))) {
            try {
                if (mob.tickCount >= TAKEOVER_RETRY.getOrDefault(mob, 0)) {
                    HostEnvironment.Vehicle threat = HostEnvironment.threat(level, mob);
                    if (TerminalInjury.active(mob) || LimbInjuries.active(mob) || mob.getPersistentData().contains(SuspendedPose.KEY)
                            || mob.getPersistentData().getInt(Dismemberment.KEY) != 0 || mob.isOnFire()
                            || longFall(level, mob, mob.getDeltaMovement().y) || threat != null) {
                        Host h = ensure(mob, level);
                        if (h != null && threat != null) h.vehicle = threat.entity();
                    } else if (animated ? mob.onGround() && wantsPhysicalReach(mob)
                            : HostEnvironment.walking(mob) || mob.onGround() && (HumanoidGun.usesPose(mob) || rangedTarget(mob) != null)) {
                        ensure(mob, level, true);
                    }
                }
                if (!ACTIVE.containsKey(mob)) {
                    if (isAnimatedHost(mob)) publishAnimationGait(mob);
                    if (mob.getPersistentData().contains(Bleeding.KEY)) wounded.add(mob);
                }
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Could not take over {}", mob, e);
                TAKEOVER_RETRY.put(mob, mob.tickCount + 60);
            }
        }
        return wounded;
    }

    private static void publishAnimationGait(Mob mob) {
        AnimationFrames.Gait gait = AnimationFrames.gait(mob);
        if (!gait.equals(LAST_GAIT.put(mob, gait))) Net.toTracking(mob, new Net.AnimationGait(mob.getId(), gait));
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

    private static Vec3 carryKnockbackOffEdge(ServerLevel level, Host h, Vec3 feet, Vec3 movement) {
        Mob mob = h.mob;
        NmBody body = h.body;
        Vec3 horizontal = movement.multiply(1, 0, 1);
        if (h.air != Air.NONE || body.phase != NmBody.Phase.ACTIVE || horizontal.lengthSqr() < .0025
                || mob.isInWater() || mob.isInLava() || mob.onClimbable() || GravityGun.isHeld(mob)) return null;

        // Vanilla moves first. If that move carried the mob off its footing, keep the resolved
        // displacement before the physical pose (still beside the lip) takes over its position.
        Vec3 hips = HostEnvironment.vector(body.hipsMc());
        Vec3 direction = horizontal.normalize();
        double lead = feet.subtract(hips).dot(direction);
        AABB box = mob.getBoundingBox();
        if (lead < .05 || HostEnvironment.floorDistance(level, mob, box, 1.5) < 1.5
                || HostEnvironment.floorDistance(level, mob, box.move(h.lastFeet.subtract(feet)), .12) >= .12) return null;

        Vec3 target = hips.add(direction.scale(lead)).add(0, Math.max(0, movement.y), 0);
        double scale = body.size().body;
        Vec3 resolved = HostEnvironment.resolveBodyMovement(level, mob, hips, target, .34 * scale, .18 * scale);
        if (resolved.subtract(hips).dot(direction) < .05) return null;

        Vec3 velocity = HostEnvironment.vector(body.motionMc());
        // The native reaction may already carry the hit. Bring it up to the vanilla push only if needed.
        Vec3 launch = velocity.add(direction.scale(Math.max(0, horizontal.length() * 20 - velocity.dot(direction))));
        double upward = mob.getDeltaMovement().y;
        if (upward > 0) launch = new Vec3(launch.x, Math.max(launch.y, upward * 20), launch.z);
        body.followNavigation(HostEnvironment.xyz(resolved), HostEnvironment.xyz(launch));
        mob.setOnGround(false);
        if (upward > 0) {
            h.react();
            h.air(Air.LAUNCHED);
            h.launchHipHeight = Mth.clamp(resolved.y - feet.y, .18, .82);
            body.launch(HostEnvironment.xyz(launch));
        } else {
            beginFall(h);
        }
        return resolved;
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

    /** Prepared on the server thread. Workers read only the step inputs and report errors here. */
    private static final class HostStep {
        static final HostStep KEEP_NO_STEP = new HostStep();

        final Host host;
        final Mob mob;
        final NmBody body;
        final Vec3 before, headBefore;
        boolean held, idle, allowRunning;
        Vec3 vanillaFeet, movement, transferred, walkingDirection, aim;
        boolean injured, carriedByCurrent, lowStep, landing, gunAim, bodyContact, yieldMovement,
                followBalance, balanceWalk, meleeFootwork;
        HostEnvironment.Vehicle vehicle;
        RuntimeException error;

        private HostStep() {
            host = null;
            mob = null;
            body = null;
            before = headBefore = null;
        }

        HostStep(Host host, Vec3 before, Vec3 headBefore) {
            this.host = host;
            this.mob = host.mob;
            this.body = host.body;
            this.before = before;
            this.headBefore = headBefore;
        }

        void stepNative() {
            try {
                if (held) body.tick(false);
                else body.tick(idle, allowRunning);
            } catch (RuntimeException e) {
                error = e;
            }
        }
    }

    /** One server tick using vanilla health and vertical collision on the live mob. */
    private static HostStep prepareHost(ServerLevel level, Host h, CorpseSteps corpses) {
        Mob mob = h.mob;
        NmBody b = h.body;
        TerminalInjury.tick(h);
        boolean injured = LimbInjuries.update(mob, b);
        // A cancelled equipment drop may have synchronously transferred this body to a corpse.
        if (ACTIVE.get(mob) != h || !mob.isAlive()) return null;
        BladeContact.tick(mob,b);
        Bleeding.tick(mob,b);
        if (!injured && h.locomotion && b.severedMask() == 0 && (HostTypes.usesNativePose(mob) || HostTypes.swimming(mob))) return null;
        if(mob.tickCount%20==0) Dismemberment.save(mob,b);
        Vec3 vanillaFeet = mob.position();
        Vec3 movement = vanillaFeet.subtract(h.lastFeet);
        Vec3 transferred = carryKnockbackOffEdge(level, h, vanillaFeet, movement);
        boolean refreshMesh = --h.terrainTimer <= 0 || h.air != Air.NONE || (h.guided && !mob.onGround());
        BodyIO.refreshTerrain(level, b, refreshMesh);
        if (refreshMesh) h.terrainTimer = TERRAIN_INTERVAL;

        double[] waterHips = b.hipsMc();
        double surface = BodyIO.waterSurface(level, waterHips);
        double wadingDepth = HostTypes.wadingDepth(b.size());
        double floor = Double.isFinite(surface) ? b.groundHeight(waterHips[0], waterHips[2],
                surface - wadingDepth, surface + .01) : Double.NaN;
        boolean wading = Double.isFinite(floor) && surface - floor <= wadingDepth;
        b.setWaterLevel(!wading && !h.locomotion && b.phase == NmBody.Phase.ACTIVE ? surface : Double.NaN);
        boolean flowing = b.phase == NmBody.Phase.ACTIVE && BodyIO.applyWaterCurrent(level, b, surface);
        b.updateLivingHealth(nmHealth(mob));
        if (GravityGun.update(mob, b)) {
            b.setHostMovers(playerBoxes(level, BodyIO.bounds(b.renderState(), b.size(), b.severedMask()).inflate(1.5)), null, false);
            Vec3 headBefore = HostEnvironment.vector(b.headCenterMc());
            Vec3 before = HostEnvironment.vector(b.hipsMc());
            HostStep held = new HostStep(h, before, headBefore);
            held.held = true;
            return held;
        }
        if (h.recovery.feet() != null && !HostEnvironment.canStandAt(level, mob, h.recovery.feet())) h.react();
        h.impacts.tick(h);
        if (b.phase == NmBody.Phase.ACTIVE) {
            updateFire(h);
            updateFall(level, h);
        }
        HostEnvironment.Vehicle vehicle = updateVehicle(level, h);
        if (h.thrustTicks > 0) continueThrust(h, vehicle != null);

        double[] previousPose = b.renderState();
        AABB bodyBounds = BodyIO.bounds(previousPose, b.size(), b.severedMask());
        List<double[]> players = playerBoxes(level, bodyBounds.inflate(1.5));
        if (HostEnvironment.movingPlayerContact(players, bodyBounds)) h.playerContactUntil = mob.tickCount + 5;
        boolean playerContact = mob.tickCount < h.playerContactUntil;
        boolean bodyContact = b.hasPendingBodyContact() || playerContact;
        if (h.attackSwingUntil != 0 && (b.ticks >= h.attackSwingUntil || h.air != Air.NONE)) h.stopAttackSwing();
        boolean attackBalance = h.attackBalanceUntil > b.ticks && mob.onGround() && h.air == Air.NONE;
        updateHandSupport(level, h, bodyContact);
        if (h.reachingForWound()) {
            // An old swing may still be winding down when the arrow arrives.
            boolean finished = h.arrowReachUntil != 0 && (b.ticks >= h.arrowReachUntil || mob.swinging && mob.swingTime <= 1);
            if (finished || h.air != Air.NONE || h.burning || h.bracing || h.handSupport != null
                    || b.severedMask() != 0) h.stopArrowReach();
        }
        StepWalk step = h.locomotion && !playerContact ? walkingStep(level, h, movement) : StepWalk.NONE;
        Vec3 route = stepDirection(mob, movement);
        CorpseSteps.Probe obstacle = h.locomotion && h.air == Air.NONE && !playerContact && !h.airborneGuidance
                && !b.navigationLanding() && mob.onGround() && !mob.isInWater() && !mob.isInLava() && !mob.onClimbable()
                && mob.getDeltaMovement().y <= 0.1 && !mob.getNavigation().isDone() && route.lengthSqr() > 0.5
                ? corpses.ahead(vanillaFeet, route, b.size().body) : null;
        h.stepObstacleBlocked = obstacle != null && obstacle.blocked();
        boolean steppingOver = obstacle != null && !obstacle.blocked();
        boolean steadyFootwork = step == StepWalk.GUIDED || steppingOver || b.usingStepSupport();
        // Stop for a real impact, but let queued neighbors brush past a guided body without restarting its gait.
        boolean yieldMovement = playerContact || b.hasPendingBodyImpact()
                && (!steadyFootwork || b.pendingBodyClosingSpeed() > 3.25);
        if (yieldMovement) step = StepWalk.NONE;
        if (playerContact || b.pendingBodyClosingSpeed() > 3.25) {
            h.replantAfter = Math.max(h.replantAfter, b.ticks + 6);
        }
        if (yieldMovement) h.impacts.bump(h, players);
        // Vanilla resolves a half- or full-block rise in one movement. Lift the whole rig by the same
        // displacement before the next collision solve so its legs cannot remain inside the riser.
        boolean steppedUp = h.locomotion && !yieldMovement && vehicle == null && h.air == Air.NONE
                && mob.onGround() && movement.y >= .499 && movement.y <= 1.001;
        if (steppedUp) {
            h.descendingSteps = false;
            b.finishStepSupport();
            beginGuidance(h);
            b.followNavigation(HostEnvironment.xyz(vanillaFeet.add(0, b.standingHipHeight(), 0)), new double[3]);
            b.startNavigationLanding();
            step = StepWalk.NONE;
        }
        boolean lowStep = !yieldMovement && (step == StepWalk.GUIDED || steppingOver || b.clearingStepObstacle());
        boolean followBalance = yieldMovement || (attackBalance && !lowStep);
        if (!lowStep && b.finishStepSupport()) {
            boolean settle = !yieldMovement && mob.onGround() && h.air == Air.NONE && vehicle == null
                    && h.descendingSteps;
            h.descendingSteps = false;
            h.lowStepUntil = 0;
            if (settle) {
                beginGuidance(h);
                h.guidedHipHeight = b.standingHipHeight();
                b.startNavigationLanding();
            } else if (yieldMovement) b.startWalking();
            else b.resumeFromStairs(HostEnvironment.v3(movement));
        }
        Vec3 walkingDirection = Vec3.ZERO;
        LivingEntity opponent = null;
        boolean assistJump = !mob.onGround() && mob.tickCount < h.jumpAssistUntil && h.locomotion
                && h.air == Air.NONE && !yieldMovement && vehicle == null && !lowStep && mob.fallDistance < .6f;
        if (yieldMovement || vehicle != null || h.air != Air.NONE) h.jumpAssistUntil = 0;
        if (assistJump) {
            beginGuidance(h);
            h.airborneGuidance = true;
            if (!b.navigationLanding()) b.startNavigationLanding();
        } else if (lowStep) {
            guideLowStep(level, h, vanillaFeet, movement, route, steppingOver ? obstacle : null);
        } else if (h.locomotion) {
            if (followBalance && mob.onGround() && !h.airborneGuidance && !b.navigationLanding()) {
                // Keep the balancer active and let the contact choose the next step.
                if (h.walking) b.stopWalking();
                h.walking = false;
            } else {
                if (!followBalance && step != StepWalk.BALANCE && vehicle == null) opponent = meleeOpponent(h);
                walkingDirection = prepareLocomotion(h, movement, step == StepWalk.BALANCE, opponent != null);
            }
        }
        boolean landing = b.navigationLanding();
        if (landing) b.guideNavigationLanding(HostEnvironment.xyz(vanillaFeet), mob.yBodyRot, assistJump);
        boolean armsFree = !h.reachingForWound() && h.attackSwingUntil == 0;
        boolean canAim = armsFree && h.locomotion && h.air == Air.NONE && h.handSupport == null
                && !h.burning && !h.bracing && !lowStep && !landing;
        boolean carryingGun = canAim && HumanoidGun.usesPose(mob);
        boolean humanoidGun = carryingGun && !HostTypes.swimming(mob) && (b.severedMask() & 0x3c) == 0;
        Vec3 aim = canAim && (!carryingGun || humanoidGun) ? rangedTarget(mob) : null;
        // Navigation owns the lower body while pursuing. Rotating the entire rig towards
        // the target after every stride also rotates its planted feet and linear velocity.
        boolean navigating = humanoidGun && !mob.getNavigation().isDone();
        boolean gunAim = !navigating && aim != null && (humanoidGun || CompatOptions.gunPoses() && HundredYearsWar.holdingGun(mob));
        if (aim != null && !humanoidGun) h.footingUntil = Math.max(h.footingUntil, b.ticks + 20);
        if (humanoidGun) {
            // Carrying a gun without a target must not override navigation or turn the body.
            Vec3 sight = aim != null ? aim : mob.getEyePosition().add(mob.getViewVector(1).scale(12));
            boolean pistol = HumanoidGun.pistol(mob);
            b.aimHumanoidGunAt(HostEnvironment.xyz(sight), mob.getMainArm() == HumanoidArm.LEFT,
                    pistol, HumanoidGun.elevation(mob, h.rangedShotAge(), pistol, HumanoidGun.ready(mob)));
        } else if (gunAim) b.aimGunAt(HostEnvironment.xyz(aim), mob.getMainArm() == HumanoidArm.LEFT);
        else b.aimAt(aim == null ? null : HostEnvironment.xyz(aim));
        boolean reach = armsFree && aim == null && h.combatPoseAllowed() && !yieldMovement && !bodyContact && !lowStep
                && (b.severedMask() & 0x3c) == 0 && wantsPhysicalReach(mob);
        if (reach) {
            b.reachAt(HostEnvironment.xyz(meleeTargetPoint(mob, mob.getTarget())));
        }
        // Give the feet time to settle before resuming upper-body control after a pivot.
        if (b.navigationTurning() && AnimationOptions.physicalTurning()) {
            if (h.pivotStarted == 0) h.pivotStarted = b.ticks;
            h.turnSettleUntil = b.ticks + PIVOT_SUPPORT_TICKS;
        } else h.pivotStarted = 0;
        boolean upperAction = reach || aim != null || humanoidGun || opponent != null;
        if (canAim && (upperAction || h.walking && b.ticks >= h.turnSettleUntil)
                && mob.onGround() && !followBalance && !bodyContact && vehicle == null
                && step == StepWalk.NONE && !h.airborneGuidance && !h.impacts.active() && mob.hurtTime == 0
                && !mob.isInWater() && !mob.onClimbable() && b.severedMask() == 0) {
            // Build weapon targets around the physical chest, never around a second animated root.
            // The worker gets only the sampled bones. The legs stay under the native balancer.
            double[][] pose = null;
            if (!reach && aim == null && !humanoidGun && !mob.getMainHandItem().isEmpty()) {
                pose = b.poseForAnimation();
                AnimationCombat.apply(pose, mob, 1, mob.yBodyRot, false, 0, false);
            }
            b.requestPartial(pose);
        }
        boolean free = h.locomotion && h.air == Air.NONE && h.attackSwingUntil == 0 && h.handSupport == null
                && !h.burning && !h.bracing && !lowStep && !landing && !followBalance && mob.onGround();
        // A short combat step may go sideways or backwards, even during the swing.
        Vec3 face = opponent != null ? opponent.getEyePosition() : free ? facingTarget(h, aim, movement) : null;
        // While the rig supports the host, vanilla onGround can be false even on flat terrain.
        if (aim != null && !bodyContact && vehicle == null) face = aim;
        b.faceToward(navigating || face == null ? null : HostEnvironment.xyz(face));
        boolean idle = armsFree && !humanoidGun && aim == null && face == null && h.locomotion && !h.walking && !lowStep && !landing && !followBalance
                && h.handSupport == null && !h.burning && !h.bracing && h.air == Air.NONE && mob.onGround()
                && movement.lengthSqr() < 1e-6 && vehicle == null;
        if (idle && !b.recoveringBalance() && !bodyContact && players.isEmpty() && b.idleArmsReady() && b.settledStanding()) {
            return canReturnToAnimation(h, injured, bodyContact, vehicle != null) ? null : HostStep.KEEP_NO_STEP;
        }
        b.setHostMovers(players, vehicle == null ? null : vehicle.mover(), vehicle != null && vehicle.playerDriven());
        Vec3 headBefore = HostEnvironment.vector(b.headCenterMc());
        Vec3 before = HostEnvironment.vector(b.hipsMc());
        HostStep result = new HostStep(h, before, headBefore);
        result.injured = injured;
        result.vanillaFeet = vanillaFeet;
        result.movement = movement;
        result.transferred = transferred;
        result.carriedByCurrent = wading && flowing;
        result.vehicle = vehicle;
        result.bodyContact = bodyContact;
        result.meleeFootwork = opponent != null;
        result.yieldMovement = yieldMovement;
        result.lowStep = lowStep;
        result.followBalance = followBalance;
        result.balanceWalk = step == StepWalk.BALANCE;
        result.walkingDirection = walkingDirection;
        result.landing = landing;
        result.aim = aim;
        result.gunAim = gunAim;
        result.idle = idle;
        result.allowRunning = armsFree && free && h.walking && step == StepWalk.NONE && vehicle == null;
        return result;
    }

    private static boolean finishHost(ServerLevel level, HostStep s) {
        if (s.error != null) throw s.error;
        Host h = s.host;
        Mob mob = s.mob;
        NmBody b = s.body;
        if (!b.finite()) throw new IllegalStateException(s.held ? "non-finite held physics pose" : "non-finite physics pose");
        if (s.held) {
            Vec3 hips = BodyIO.resolveRigMotion(level, mob, b, s.before, s.headBefore);
            moveReactionHost(level, h, hips, hips.y - b.standingHipHeight());
            mob.setDeltaMovement(Vec3.ZERO);
            mob.setOnGround(false);
            mob.fallDistance = 0;
            h.lastFeet = mob.position();
            BodyIO.sendState(mob, b.renderState());
            return true;
        }

        h.terrain.apply(level, h);
        if (ACTIVE.get(mob) != h || !mob.isAlive()) return false;

        HostEnvironment.Vehicle vehicle = s.vehicle;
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

        if (h.followingLaunch()) b.followLaunchHeight(s.vanillaFeet.y + h.launchHipHeight, mob.getDeltaMovement().y * 20);
        if (s.gunAim && !AnimationOptions.physicalTurning() && !s.bodyContact && vehicle == null && !b.fallen()) {
            b.alignStandingAim(HostEnvironment.xyz(s.aim));
            double[] forward = b.facingMc();
            mob.setYBodyRot((float) Math.toDegrees(Math.atan2(-forward[0], forward[1])));
        }
        Vec3 hips = HostEnvironment.vector(b.hipsMc());
        if (h.ledge == null && b.phase == NmBody.Phase.ACTIVE) {
            hips = resolveTerrainMotion(level, h, s.before, s.headBefore, s.transferred, s.movement);
        } else if (h.ledge == null && b.phase == NmBody.Phase.GETUP) {
            // Keep the approved standing spot and constrain the in-between frames to the corridor.
            hips = BodyIO.resolveRigMotion(level, mob, b, s.before, s.headBefore);
            double scale = b.size().body;
            // Native poses are float-backed. Treat contact at the sweep boundary as clear.
            double headWidth = .22 * b.size().part(Skeleton.HEAD);
            if (HostEnvironment.overlapsBlock(level, mob, HostEnvironment.vector(b.headCenterMc()), headWidth, headWidth)
                    || HostEnvironment.overlapsBlock(level, mob, hips, .34 * scale, .18 * scale)) h.react();
        }
        // Reuse the landing blend when an unopposed pivot loses its footing on flat ground.
        // Start at the live pose. A real blow, a drop or a collision must still interrupt it.
        if (h.locomotion && h.turnSettleUntil > 0 && b.ticks < h.turnSettleUntil + PIVOT_STEER_TICKS
                && b.phase == NmBody.Phase.ACTIVE && b.severedMask() == 0 && !b.navigationTurning()
                && s.walkingDirection.lengthSqr() > .5 && (b.fallen() || Math.abs(chestError(b, s.walkingDirection)) > .75)
                && !s.landing && !s.lowStep && !s.bodyContact && !h.airborneGuidance && h.air == Air.NONE
                && vehicle == null && !h.burning && !h.bracing && !h.impacts.active() && b.ticks > h.replantAfter
                && mob.hurtTime == 0 && mob.onGround() && !mob.isInWater() && !mob.onClimbable()
                && Math.abs(s.movement.y) < .06 && HostEnvironment.safeWalk(level, mob, mob.position())) {
            beginGuidance(h);
            b.startNavigationLanding();
            s.landing = true;
        }
        // Replant on a supported floor before a strafe reversal becomes a full get-up cycle.
        if (h.locomotion && !s.lowStep && !s.landing && !h.airborneGuidance && mob.onGround()
                && (b.fallen() || b.headMc()[1]-hips.y < .50*b.size().body)
                && (s.aim!=null || Duels.current(mob)!=BladeMotion.STOP || h.footingUntil>b.ticks)
                && b.ticks > h.replantAfter && vehicle==null && h.air==Air.NONE && !h.burning && !h.bracing
                && h.handSupport==null && b.severedMask()==0 && b.phase==NmBody.Phase.ACTIVE
                && !mob.isInWater() && !mob.onClimbable() && Math.abs(s.movement.y)<.06
                && HostEnvironment.safeWalk(level,mob,mob.position())) {
            Vec3 carry=h.combatVelocity.scale(.45);
            var pose=AnimationFrames.sample(mob,b.origin,1);
            if (b.takeLocomotionPose(pose,pose,NmBody.DT,HostEnvironment.xyz(carry))) {
                // The SDK can retain its fallen flag across an incoming pose.
                b.resumeWalking();
                h.walking=false;
                h.guided=false;
                h.combatVelocity=carry;
                hips=HostEnvironment.vector(b.hipsMc());
            }
        }
        if (h.locomotion && !s.lowStep && !s.landing && !h.airborneGuidance && mob.onGround()
                && (b.fallen() || b.headMc()[1] - hips.y < 0.40 * b.size().body)) {
            h.reactFromWalk();
        }
        boolean floating = b.floating();
        if (h.locomotion) {
            if (!s.landing && !s.lowStep) moveWithLocomotion(level, h, s.vanillaFeet, s.movement, hips,
                    s.walkingDirection, s.followBalance, s.balanceWalk);
        } else if (floating) {
            mob.getNavigation().stop();
            mob.setDeltaMovement(Vec3.ZERO);
            mob.setOnGround(false);
            moveReactionHost(level, h, hips, hips.y - 0.4 * b.size().body);
        } else {
            mob.getNavigation().stop();
            Vec3 riseFeet = h.recovery.feet();
            double y = riseFeet != null ? riseFeet.y : mob.getY();
            double vy = riseFeet != null ? -0.08 : mob.getDeltaMovement().y;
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
            if (h.ledge != null) mob.setPos(feet.x, feet.y, feet.z);
            else moveReactionHost(level, h, hips, feet.y);
            if (riseFeet != null) mob.setOnGround(true);
        }
        if (floating) {
            b.resetGetUpWait();
            // A swimmer resumes vanilla navigation once the physical hit reaction has settled.
            if (!s.injured && (HostTypes.usesNativePose(mob) || HostTypes.swimming(mob)) && b.severedMask() == 0 && !h.burning
                    && b.ticks - h.reactionTick >= 12 && b.movingSlowly(1.25)) return false;
        } else {
            h.recovery.tick(level, h, hips, s.carriedByCurrent);
        }
        if (canReturnToAnimation(h, s.injured, s.bodyContact, vehicle != null)) return false;
        // Navigation and aiming can both move the rig after the native collision solve.
        // Keep the standing footprint on the same side of the wall without blocking motion along it.
        if (h.locomotion && !s.lowStep && !s.landing && !h.airborneGuidance
                && Math.abs(s.movement.y) < .02 && mob.onGround() && !b.fallen()) {
            Vec3 pelvis = HostEnvironment.vector(b.hipsMc());
            // For ordinary walking use eye height so the upper surface of a step does not block the footprint.
            double height = s.aim == null ? mob.getEyeY() : pelvis.y;
            Vec3 from = new Vec3(s.before.x, height, s.before.z);
            Vec3 footprint = new Vec3(pelvis.x, height, pelvis.z);
            Vec3 safe = HostEnvironment.resolveBodyMovement(level, mob, from, footprint, mob.getBbWidth(), .18);
            Vec3 offset = safe.subtract(footprint).multiply(1, 0, 1);
            boolean corrected = offset.lengthSqr() > 1e-8;
            if (corrected) b.correctTerrainOverlap(HostEnvironment.xyz(offset));
            Vec3 anchor = new Vec3(mob.getX(), height, mob.getZ());
            if (corrected || HostEnvironment.overlapsBlock(level, mob, anchor, mob.getBbWidth(), .18)) {
                moveReactionHost(level, h, pelvis.add(offset), mob.getY());
            }
        }
        h.finishArrowHit();
        updateSoldierGaze(h, s);
        h.lastFeet = mob.position();
        boolean combatPose = h.showCombatPose(!s.yieldMovement
                && (!s.bodyContact || s.meleeFootwork && !b.fallen() && mob.hurtTime == 0));
        BodyIO.sendState(mob, b.renderState(), combatPose, h.rangedShotAge());
        return true;
    }

    private static Vec3 resolveTerrainMotion(ServerLevel level, Host h, Vec3 before, Vec3 headBefore,
                                             Vec3 transferred, Vec3 movement) {
        NmBody body = h.body;
        Vec3 hips = BodyIO.resolvePelvisMotion(level, h.mob, body, before);
        if (transferred != null) {
            // Vanilla has already advanced the host this tick. Keep the native impulse for the next tick.
            Vec3 direction = movement.multiply(1, 0, 1).normalize();
            double extra = hips.subtract(transferred).dot(direction);
            if (extra <= 1e-4) return hips;
            Vec3 target = hips.subtract(direction.scale(extra));
            double scale = body.size().body;
            Vec3 resolved = HostEnvironment.resolveBodyMovement(level, h.mob, hips, target, .34 * scale, .18 * scale);
            body.followNavigation(HostEnvironment.xyz(resolved), body.motionMc());
            return resolved;
        }
        return BodyIO.resolveHeadMotion(level, h.mob, body, hips, headBefore);
    }

    private static void moveReactionHost(ServerLevel level, Host h, Vec3 hips, double feetY) {
        Mob mob = h.mob;
        // Keep the lower part of the vanilla entity on the same side of the wall as the physical body.
        // Checking the full standing box here would catch the entity on low ceilings.
        double anchorY = Math.max(hips.y, feetY + .10);
        Vec3 from = new Vec3(mob.getX(), anchorY, mob.getZ());
        Vec3 to = new Vec3(hips.x, anchorY, hips.z);
        Vec3 resolved = HostEnvironment.resolveBodyMovement(level, mob, from, to, mob.getBbWidth(), .18);
        mob.setPos(resolved.x, feetY, resolved.z);
    }

    /**
     * Use the live target's upper chest between shots. Gun AI may track a target without
     * setting the vanilla archer's aggressive flag.
     */
    static Vec3 rangedTarget(Mob mob) {
        boolean gun = CompatOptions.gunPoses() && HundredYearsWar.holdingGun(mob);
        LivingEntity target = gun ? dev.ragdoll.forge.compat.HundredYearsWar.aimTarget(mob)
                : dev.ragdoll.forge.compat.HundredYearsWar.target(mob);
        if (gun && (target == null || !target.isAlive())) {
            return dev.ragdoll.forge.compat.HundredYearsWar.aimingGun(mob)
                    ? mob.getEyePosition().add(mob.getViewVector(1).scale(12)) : null;
        }
        if (!gun && !HumanoidGun.usesPose(mob)) {
            if (!mob.isHolding(stack -> stack.getItem() instanceof BowItem
                    || stack.getItem() instanceof net.minecraft.world.item.CrossbowItem)) return null;
            if (!mob.isAggressive() && !mob.isUsingItem() && HundredYearsWar.profile(mob) == null) return null;
        }
        if (target == null || !target.isAlive()) return null;
        return target.position().add(0, target.getBbHeight() * 0.7, 0);
    }

    private static void updateSoldierGaze(Host h, HostStep step) {
        NmBody body = h.body;
        Mob mob = h.mob;
        // HundredYearsWar.target also returns vanilla AI targets. Gate both tracking and the
        // walking posture here, independently of the balancer's turn and ranged aim.
        if (HundredYearsWar.profile(mob) == null || !CompatOptions.Feature.SOLDIER_GAZE.enabled()) {
            body.lookAlong(null);
            return;
        }
        // Let the neck absorb the impact first. A balanced backstep can then reacquire the opponent
        // before AI navigation resumes, without touching the physical recovery or attack lockout.
        boolean backstep = !h.locomotion && body.ticks - h.reactionTick >= 8 && body.balancing()
                && body.uprightAt(mob.getY());
        if (step.aim != null || step.vehicle != null || step.yieldMovement || step.injured
                || !(h.locomotion || backstep) || h.bracing || h.burning || h.air != Air.NONE || h.handSupport != null
                || h.airborneGuidance || step.landing || body.severedMask() != 0 || mob.isInWater()
                || body.headMc()[1] - body.hipsMc()[1] < .48 * body.size().body) {
            body.lookAlong(null);
            return;
        }
        LivingEntity target = HundredYearsWar.target(mob);
        if (target != null && target.isAlive() && target.level() == mob.level()
                && target.distanceToSqr(mob) < FACE_TARGET_RANGE * FACE_TARGET_RANGE) {
            NmBody other = projectileBody(target);
            Vec3 focus = other == null ? target.getEyePosition().lerp(target.getBoundingBox().getCenter(), .16)
                    : HostEnvironment.vector(other.headMc()).lerp(HostEnvironment.vector(other.chestMc()), .24);
            body.lookAlong(HostEnvironment.xyz(focus.subtract(HostEnvironment.vector(body.headMc()))));
        } else if (!backstep) {
            Vec3 direction = step.walkingDirection;
            if (direction.horizontalDistanceSqr() < .5) direction = step.movement.multiply(1, 0, 1).normalize();
            if (direction.horizontalDistanceSqr() < .5) {
                double[] forward = body.facingMc();
                direction = new Vec3(forward[0], 0, forward[1]);
            }
            body.lookAlong(new double[]{direction.x, -.075 + Mth.clamp(step.movement.y, -.12, .12), direction.z});
        } else body.lookAlong(null);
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
        LivingEntity target = dev.ragdoll.forge.compat.HundredYearsWar.target(mob);
        if (!h.walking && target != null && target.isAlive() && dev.ragdoll.forge.compat.HundredYearsWar.profile(mob) != null
                && target.distanceToSqr(mob) < FACE_TARGET_RANGE * FACE_TARGET_RANGE) return target.getEyePosition();
        if (h.walking) return null;
        Vec3 flat = movement.multiply(1, 0, 1);
        if (h.guided && flat.lengthSqr() > 0.02 * 0.02) {
            return mob.getEyePosition().add(flat.normalize().scale(3));
        }
        if (target != null && target.isAlive() && target.distanceToSqr(mob) < FACE_TARGET_RANGE * FACE_TARGET_RANGE) {
            return target.getEyePosition();
        }
        return null;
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
            return canBalance && travelled + below <= .125 * h.body.size().body ? StepWalk.BALANCE : StepWalk.GUIDED;
        }
        if (mob.onGround() && (mob.tickCount < h.lowStepUntil
                || h.body.usingStepSupport() && movement.horizontalDistanceSqr() > 0.0001
                    && !h.body.stairFeetPlanted(HostEnvironment.v3(mob.position())))) return StepWalk.GUIDED;
        var move = mob.getMoveControl();
        HostEnvironment.Step step = HostEnvironment.stepAhead(level, mob, move.getWantedX(), move.getWantedZ());
        return switch (step) {
            case BALANCE_UP, BALANCE_DOWN -> canBalance ? StepWalk.BALANCE : StepWalk.GUIDED;
            case UP, DOWN -> StepWalk.GUIDED;
            case LEVEL, BLOCKED -> mob.onGround() && HostEnvironment.nearNarrowObstacle(level, mob, h.body.size().body)
                    && rangedTarget(mob) == null ? StepWalk.GUIDED : StepWalk.NONE;
        };
    }

    private static Vec3 stepDirection(Mob mob, Vec3 movement) {
        Vec3 forward = movement.multiply(1, 0, 1);
        if (forward.lengthSqr() > 0.0004) return forward.normalize();
        var path = mob.getNavigation().getPath();
        if (path != null && !path.isDone()) {
            Vec3 toward = path.getNextEntityPos(mob).subtract(mob.position()).multiply(1, 0, 1).normalize();
            if (toward.lengthSqr() > 0.5) return toward;
        }
        return mob.getLookAngle().multiply(1, 0, 1).normalize();
    }

    private static void guideLowStep(ServerLevel level, Host h, Vec3 feet, Vec3 movement,
                                     Vec3 direction, CorpseSteps.Probe obstacle) {
        Mob mob = h.mob;
        if (Math.abs(movement.y) > .02) h.descendingSteps = movement.y < 0;
        if (Math.abs(movement.y) > 0.02) h.lowStepUntil = mob.tickCount + 5;
        Vec3 forward = movement.multiply(1, 0, 1);
        h.body.stepSupport(HostEnvironment.v3(feet), HostEnvironment.v3(direction), forward.horizontalDistance(), mob.yBodyRot,
                (x, z) -> HostEnvironment.treadHeight(level, mob, x, z), obstacle,
                obstacle == null ? null : obstacle.body());
        h.walking = true;
        h.guided = false;
        h.slowWalkTicks = 0;
    }

    /** Slow the approach before the first swing. Don't steer the rig during a hit, step or landing. */
    private static LivingEntity meleeOpponent(Host h) {
        Mob mob = h.mob;
        if (!h.combatPoseAllowed() || mob.hurtTime > 0 || mob.isInWater() || mob.onClimbable()
                || mob.getMainHandItem().isEmpty() || HundredYearsWar.profile(mob) == null) return null;
        LivingEntity target = HundredYearsWar.target(mob);
        if (target == null || !target.isAlive() || target.level() != mob.level()
                || Math.abs(mob.getY() - target.getY()) >= .65) return null;
        DuelWeapon weapon = DuelWeapon.of(mob.getMainHandItem().getItem());
        if (weapon == DuelWeapon.NONE) return null;
        double range = weapon.longGrip ? 5.2 : 3.4;
        return mob.distanceToSqr(target) < range * range && mob.getSensing().hasLineOfSight(target) ? target : null;
    }

    // The step controller adds angular momentum. Let the coordinated walk controller
    // finish long pivots before the navigation timeout, then track chest drift as it settles.
    private static final int PIVOT_DRIVE_TICKS = 28;
    private static final int PIVOT_SUPPORT_TICKS = 26;
    private static final int PIVOT_STEER_TICKS = 40;

    private static Vec3 prepareLocomotion(Host h, Vec3 movement, boolean balanceStep, boolean melee) {
        NmBody b = h.body;
        if (!h.mob.onGround() && !balanceStep) {
            b.cancelNavigationLanding();
            h.airborneGuidance = true;
        } else if (h.airborneGuidance) {
            h.airborneGuidance = false;
            b.startNavigationLanding();
            h.guidedHipHeight = b.standingHipHeight();
        }
        if (Duels.current(h.mob)!=BladeMotion.STOP || h.mob.isAggressive()
                && h.mob.isHolding(stack -> stack.getItem() instanceof net.minecraft.world.item.CrossbowItem))
            h.footingUntil=Math.max(h.footingUntil,b.ticks+10);
        // A navigating TaCZ gunner still follows its route. Reserve lateral steps for an
        // actual aim or duel, and let the last strafe settle before resuming guidance.
        boolean carryingGun = HumanoidGun.usesPose(h.mob);
        boolean combatStep = !balanceStep && h.mob.onGround()
                && (!carryingGun || h.mob.getNavigation().isDone())
                && (melee || rangedTarget(h.mob) != null || b.ticks < h.footingUntil);
        if (!combatStep) h.combatVelocity=Vec3.ZERO;
        if (!h.airborneGuidance && !b.navigationLanding() && b.ticks >= h.walkResumeAt
                && !combatStep && (balanceStep || carryingGun || rangedTarget(h.mob) == null)
                && (balanceStep || HostEnvironment.walking(h.mob) || b.navigationTurning() && HostEnvironment.walkablePath(h.mob))) {
            var path = h.mob.getNavigation().getPath();
            boolean physical = AnimationOptions.physicalTurning();
            Vec3 next = path.getNextEntityPos(h.mob);
            Vec3 direction = next.subtract(h.lastFeet).multiply(1, 0, 1).normalize();
            // During a physical pivot the support foot can cross the nearest waypoint.
            // Look one node farther down a straight, level segment to avoid a second pivot.
            int following = path.getNextNodeIndex() + 1;
            if (!balanceStep && physical && following < path.getNodeCount()
                    && next.distanceToSqr(h.lastFeet) < 2.25) {
                Vec3 ahead = path.getEntityPosAtNode(h.mob, following);
                if (ahead.y == next.y && ahead.subtract(next).normalize().dot(direction) > .70)
                    direction = ahead.subtract(h.lastFeet).multiply(1, 0, 1).normalize();
            }
            if (balanceStep && direction.horizontalDistanceSqr() < 0.5) direction = movement.multiply(1, 0, 1).normalize();
            if (direction.horizontalDistanceSqr() > 0.5) {
                if (!h.walking) b.resumeWalking();
                h.walking = true;
                h.guided = false;
                // Navigation supplies intent even while the recovering or turning pelvis hardly advances.
                // Using last tick's displacement alone feeds a stalled step back into its own speed target.
                double requested = Math.max(movement.horizontalDistance() * 20, h.mob.getSpeed() * 20);
                if (!balanceStep && path.getNodeCount() - path.getNextNodeIndex() <= 3) {
                    Vec3 destination = path.getEntityPosAtNode(h.mob, path.getNodeCount() - 1);
                    requested = HostEnvironment.approachSpeed(requested, h.lastFeet, destination);
                }
                // Let the leading foot clear a shallow lip before accelerating again.
                // The full flat-ground pace can pitch the body forward over a carpet.
                double maxSpeed = balanceStep ? 2.0 : 2.4;
                boolean settling = physical && !balanceStep && !b.navigationTurning()
                        && h.turnSettleUntil > 0 && b.ticks < h.turnSettleUntil + PIVOT_STEER_TICKS;
                Vec3 heading = settling ? settleHeading(b, direction) : direction;
                b.walkForward(heading.x, heading.z, Mth.clamp(requested, 0.75 * h.stepPace, maxSpeed),
                        physical && !settling && (h.pivotStarted == 0 || b.ticks - h.pivotStarted < PIVOT_DRIVE_TICKS));
                return direction;
            }
        }
        Vec3 flat = movement.multiply(1, 0, 1);
        if (!h.airborneGuidance && !b.navigationLanding() && b.ticks >= h.walkResumeAt
                && combatStep && (flat.lengthSqr() > STRAFE_MIN_STEP * STRAFE_MIN_STEP || h.combatVelocity.lengthSqr()>.01)) {
            // Let the balancer step after the centre of mass while facing the target.
            // Pulling the whole body back to the navigation path tips it over on a reversal.
            Vec3 desired=flat.normalize().scale(Math.min(1.45,flat.length()*20));
            Vec3 change=desired.subtract(h.combatVelocity);
            h.combatVelocity=h.combatVelocity.add(change.normalize().scale(Math.min(.26,change.length())));
            Vec3 direction=h.combatVelocity.normalize();
            if (!h.walking) b.resumeWalking();
            // Backsteps and tiny adjustments in reach are deliberate. Still recover at obstacles.
            if ((melee || b.ticks <= h.replantAfter) && !h.mob.horizontalCollision) h.slowWalkTicks = 0;
            h.walking = true;
            h.guided = false;
            b.strafe(direction.x, direction.z, h.combatVelocity.length());
            return direction;
        }
        beginGuidance(h);
        return Vec3.ZERO;
    }

    // The pelvis can finish a sharp pivot before the chest stops turning. Correct
    // the remaining yaw through the normal walk controller, without resetting the rig.
    private static double chestError(NmBody body, Vec3 route) {
        double[] pose = body.renderState();
        int i = Skeleton.BODY * 7 + 3;
        double x = pose[i], y = pose[i + 1], z = pose[i + 2], w = pose[i + 3];
        double fx = -2 * (x * z + w * y), fz = 2 * (x * x + y * y) - 1;
        return Math.atan2(fz * route.x - fx * route.z, fx * route.x + fz * route.z);
    }

    private static Vec3 settleHeading(NmBody body, Vec3 route) {
        double error = chestError(body, route);
        double[] pelvis = body.facingMc();
        if (pelvis[0] * route.x + pelvis[1] * route.z < 0) return route;
        double turn = Math.atan2(pelvis[0], pelvis[1]) + Mth.clamp(error, -.4, .4);
        return new Vec3(Math.sin(turn), 0, Math.cos(turn));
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
            Vec3 root = HostEnvironment.safeWalk(level, h.mob, next) ? next : feet;
            h.mob.setPos(root.x, feet.y, root.z);
            return;
        }
        if (h.walking) {
            double progress = next.subtract(h.lastFeet).dot(walkingDirection);
            // Sweep the host box along the extra stride before advancing a grounded rig.
            // The previous host position already follows the pelvis and can understate intended travel.
            double stride = h.body.runningPace() / 20;
            if (!balanceStep && !h.body.fallen() && stride > 0 && progress < stride && h.mob.onGround()) {
                Vec3 offset = walkingDirection.scale(Math.min(stride - progress, stride));
                Vec3 advanced = next.add(offset);
                if (HostEnvironment.safeWalk(level, h.mob, advanced)
                        && level.noCollision(h.mob, h.mob.getBoundingBox().move(next.subtract(feet)).expandTowards(offset).deflate(.001))) {
                    h.body.followNavigation(HostEnvironment.xyz(hips.add(offset)), h.body.motionMc());
                    next = advanced;
                    progress += offset.dot(walkingDirection);
                }
            }
            Vec3 root = next;
            if (balanceStep) {
                // Put the host hitbox on the terrain under the physical root as the feet cross the edge.
                double scale = h.body.size().body;
                // The front of the vanilla hitbox reaches thin surfaces before its centre.
                // Keep the exact supporting height across the whole footprint so MoveControl
                // never sees the mob embedded in a carpet and requests a full jump.
                double height = HostEnvironment.treadHeight(level, h.mob, hips.x, hips.z, h.mob.getBbWidth() * .5);
                root = Double.isFinite(height) && NmBody.canBalanceStep(height - h.lastFeet.y, scale)
                        ? new Vec3(hips.x, height, hips.z) : null;
            }
            boolean safe = root != null && HostEnvironment.safeWalk(level, h.mob, root);
            boolean turning = h.body.navigationTurning();
            // The first stride loads the pivot foot. A short pause on level ground is expected.
            boolean planting = h.body.ticks < h.turnSettleUntil && safe && !balanceStep && !h.mob.horizontalCollision;
            boolean stalled = !turning && !planting && (progress < 0.02 || balanceStep && !safe);
            h.slowWalkTicks = stalled ? h.slowWalkTicks + 1 : 0;
            if (!h.body.fallen() && h.slowWalkTicks <= 12 && (safe || balanceStep || turning)) {
                if (safe) {
                    h.mob.setPos(root.x, root.y, root.z);
                    if (balanceStep) {
                        h.mob.setOnGround(true);
                        h.mob.fallDistance = 0;
                    }
                } else if (turning) {
                    Vec3 previous = new Vec3(h.lastFeet.x, feet.y, h.lastFeet.z);
                    if (HostEnvironment.safeWalk(level, h.mob, previous)) {
                        h.mob.setPos(previous.x, previous.y, previous.z);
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
        if (h.air != Air.NONE || h.burning || h.bracing || h.terminalPose || h.attackSwingUntil != 0 || b.phase != NmBody.Phase.ACTIVE || !mob.onGround()) {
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
            h.stopArrowReach();
            h.impacts.cancel(b);
            b.stopPartial();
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
        try {
            setStepAssist(h.mob, false);
            GravityGun.releaseTarget(h.mob);
            BodyIO.sendDrop(h.mob);
        } finally {
            h.body.destroy();
        }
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
                h.impacts.bump(h, speed);
            }
        }
    }

    // ------------------------------------------------------------------ hits

    private static Wounds.Entry playerMeleeContact(Player attacker, NmBody body) {
        double reach = attacker.entityInteractionRange();
        if (reach <= 0) return null;
        Vec3 from = attacker.getEyePosition();
        Vec3 end = from.add(attacker.getViewVector(1).scale(reach));
        var block = attacker.level().clip(new ClipContext(from, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, attacker));
        if (block.getType() == HitResult.Type.BLOCK) end = block.getLocation();
        return Wounds.entry(body.renderState(), from, end, body.size());
    }

    private static Vec3 meleeOrigin(Entity attacker) {
        if (!(attacker instanceof Mob)) return attacker.getEyePosition();
        NmBody body = projectileBody(attacker);
        return body == null ? attacker.getBoundingBox().getCenter() : HostEnvironment.vector(body.chestMc());
    }

    private static Wounds.Entry mobMeleeContact(Mob attacker, NmBody body, double reach) {
        Vec3 from = meleeOrigin(attacker);
        return Wounds.nearest(body.renderState(), from, reach, body.size(), point ->
                attacker.level().clip(new ClipContext(from, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, attacker))
                        .getType() == HitResult.Type.MISS);
    }

    // Reach still uses the nearest exposed point. Once a weapon actually connects, aim through
    // the upper torso and let the first intersected part (including a guarding arm) take the hit.
    static Wounds.Entry strikeContact(Mob attacker, NmBody body) {
        return strikeContact(attacker, body, armedHost(attacker));
    }

    private static Wounds.Entry strikeContact(Mob attacker, NmBody body, boolean armed) {
        if (armed && body.phase == NmBody.Phase.ACTIVE && !body.fallen()
                && body.headMc()[1] - body.hipsMc()[1] > .5 * body.size().body) {
            Vec3 from = meleeOrigin(attacker);
            Vec3 to = HostEnvironment.vector(body.chestMc()).lerp(HostEnvironment.vector(body.hipsMc()), .18);
            var hit = Wounds.entry(body.renderState(), from, to, body.size());
            if (hit != null) {
                Vec3 point = HostEnvironment.vector(hit.world());
                if (from.distanceToSqr(point) <= 36 && attacker.level().clip(new ClipContext(from, point,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, attacker)).getType() == HitResult.Type.MISS) {
                    return hit;
                }
            }
        }
        return mobMeleeContact(attacker, body, ZOMBIE_REACH_RANGE);
    }

    private static boolean armedHost(Mob mob) {
        return armedHost(mob, null);
    }

    private static boolean armedHost(Mob mob, CombatHit selected) {
        return (!mob.getMainHandItem().isEmpty() || !mob.getOffhandItem().isEmpty()) && isHost(mob)
                && (HundredYearsWar.profile(mob) != null || (selected == null
                        ? CombatStrike.current(mob) : selected.strike()) != CombatStrike.NONE);
    }

    /** Preserve the goal's attack reach but measure it to the exposed physical parts. */
    public static boolean withinMeleeReach(Mob attacker, LivingEntity target, AABB attackBox) {
        NmBody body = projectileBody(target);
        if (body == null) return attackBox.intersects(target.getBoundingBox());
        Vec3 from = meleeOrigin(attacker);
        double reach = from.distanceTo(attackBox.getCenter()) + attackBox.getSize() * 2;
        return Wounds.nearest(body.renderState(), from, reach, body.size(), point ->
                attackBox.contains(point) && attacker.level().clip(new ClipContext(from, point,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, attacker)).getType() == HitResult.Type.MISS) != null;
    }

    private record MeleeContact(Wounds.Entry point, CombatHit hit) {
        private static final MeleeContact NONE = new MeleeContact(null, new CombatHit("blood"));
    }

    private static MeleeContact meleeContact(NmBody body, DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker == null || attacker != source.getDirectEntity()) return MeleeContact.NONE;
        CombatHit hit = CombatHit.from(source);
        Wounds.Entry point = null;
        if (attacker instanceof Player player) point = playerMeleeContact(player, body);
        else if (attacker instanceof Mob mob) point = strikeContact(mob, body, armedHost(mob, hit));
        else if (attacker instanceof LivingEntity living) {
            Vec3 from = living.getEyePosition();
            point = Wounds.entry(body.renderState(), from, from.add(living.getLookAngle().scale(6)), body.size());
        }
        return new MeleeContact(point, hit);
    }

    /** Animate a successful vanilla attack on the attacker's rig. The hit has already been applied. */
    public static void meleeAttack(Mob attacker, Entity target) {
        if (!attacker.isAlive() || !isHost(attacker) || !(attacker.level() instanceof ServerLevel level)) return;
        Host h = ACTIVE.get(attacker);
        try {
            if (h == null && (!animatedLocomotion() || unarmedZombie(attacker))) h = ensure(attacker, level, true);
            if (h == null) return;
            NmBody b = h.body;
            if (!h.locomotion || h.air != Air.NONE || b.phase != NmBody.Phase.ACTIVE || b.navigationLanding()
                    || b.fallen() || h.burning || attacker.isInWater() || attacker.onClimbable()) return;

            // A sweeping weapon can report multiple successful doHurtTarget calls in one tick.
            if (h.lastSwingTick == level.getGameTime()) return;
            h.lastSwingTick = level.getGameTime();
            h.stopArrowReach();
            Vec3 point = meleeTargetPoint(attacker, target);
            if (unarmedZombie(attacker)) {
                if (h.combatPoseAllowed() && (b.severedMask() & 0x3c) == 0) b.strikeReach(HostEnvironment.xyz(point));
                return;
            }
            Vec3 toward = point.subtract(HostEnvironment.vector(b.hipsMc())).multiply(1, 0, 1).normalize();
            if (toward.horizontalDistanceSqr() < 0.5) return;
            h.releaseHandSupport();
            // A weapon supplies the reach. Keep the feet free to brake instead of adding
            // a second forward impulse to the chest and freezing the attacker's gait.
            boolean lunge = attacker.onGround() && !b.usingStepSupport() && !armedHost(attacker);
            if (lunge) {
                b.resumeWalking();
                b.stopWalking();
                h.walking = false;
                h.guided = false;
                h.attackBalanceUntil = b.ticks + ATTACK_BALANCE_TICKS;
            }
            boolean left = attacker.getMainArm() == HumanoidArm.LEFT;
            b.attackSwing(HostEnvironment.xyz(point), HostEnvironment.xyz(toward), lunge ? 58 : 0, left);
            h.attackSwingUntil = b.ticks + ATTACK_SWING_TICKS;
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Could not animate the physical attack for {}", attacker, e);
            if (h != null) release(h);
        }
    }

    private static Vec3 meleeTargetPoint(Mob attacker, Entity target) {
        NmBody body = projectileBody(target);
        Wounds.Entry contact = body == null ? null : strikeContact(attacker, body);
        return contact == null ? target.getBoundingBox().getCenter().add(0, target.getBbHeight() * 0.14, 0)
                : HostEnvironment.vector(contact.world());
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

    /** Only a living physics host on solid footing should shed the extra vanilla arrow lift. */
    public static boolean groundedArrowHit(Entity victim, Entity direct) {
        return direct instanceof AbstractArrow && !(direct instanceof net.minecraft.world.entity.projectile.ThrownTrident)
                && victim instanceof Mob mob && !mob.level().isClientSide && mob.isAlive() && mob.onGround()
                && !mob.isInWater() && !mob.isInLava() && !mob.isPassenger() && hasBody(mob);
    }

    /** Light weapon hits interrupt the swing but leave the feet under the balance controller. */
    private static boolean canBraceHit(Host h, DamageSource source, float damage) {
        Mob mob=h.mob;
        if (!mob.isAlive() || !mob.onGround() || h.air!=Air.NONE || h.burning || h.bracing || h.vehicle!=null || TerminalInjury.active(mob)
                || h.body.severedMask()!=0 || h.body.phase!=NmBody.Phase.ACTIVE || h.body.fallen()
                || !h.body.uprightAt(mob.getY()) || damage>=mob.getMaxHealth()*.5 || mob.getHealth()<mob.getMaxHealth()*.18)
            return false;
        if (source.getDirectEntity() instanceof AbstractArrow arrow) return groundedArrowHit(mob, arrow);
        return (BladeContact.armed(mob) || mob.isHolding(s->s.getItem() instanceof BowItem
                    || s.getItem() instanceof net.minecraft.world.item.CrossbowItem))
                && source.getDirectEntity() instanceof Mob attacker && Duels.contact(attacker,mob)!=null
                && knockback(mob, attacker, source)==0;
    }

    private static float knockback(Entity victim, LivingEntity attacker, DamageSource source) {
        return victim.level() instanceof ServerLevel level
                ? EnchantmentHelper.modifyKnockback(level, attacker.getMainHandItem(), victim, source, 0) : 0;
    }

    private static float punch(Entity victim, AbstractArrow arrow) {
        var weapon = arrow.getWeaponItem();
        return weapon != null && victim.level() instanceof ServerLevel level
                ? EnchantmentHelper.modifyKnockback(level, weapon, victim, victim.damageSources().arrow(arrow, arrow.getOwner()), 0) : 0;
    }

    private static boolean tryRiseStep(Host h, DamageSource source, float amount) {
        Mob mob = h.mob;
        if (!mob.isAlive() || amount >= mob.getMaxHealth() * .45 || source.is(DamageTypeTags.IS_EXPLOSION)
                || TerminalInjury.active(mob) || mob.isInWater() || h.burning || GravityGun.isHeld(mob)) return false;
        Entity direct = source.getDirectEntity();
        Vec3 direction;
        if (direct instanceof AbstractArrow arrow && punch(mob, arrow) == 0) {
            direction = arrow.getDeltaMovement();
        } else if (direct instanceof LivingEntity attacker && direct == source.getEntity()
                && knockback(mob, attacker, source) == 0 && !(attacker instanceof IronGolem)) {
            direction = HostEnvironment.vector(h.body.hipsMc()).subtract(attacker.position());
        } else return false;
        Vec3 step = enchantmentPush(mob, direction, .85 + .11 * amount);
        return h.body.braceGetUpHit(HostEnvironment.xyz(step));
    }

    public static void damageApplied(Mob mob, DamageSource source, float amount) {
        if (GunImpact.DEBUG_GUNS && Tacz.isBullet(source.getDirectEntity())) {
            RagdollForge.LOG.info("[guns] {} hurt by a bullet: {} (health {}), host {}", mob.getId(), amount, mob.getHealth(),
                    ACTIVE.containsKey(mob));
        }
        if (amount <= 0 || !isHost(mob) || !(mob.level() instanceof ServerLevel level)) return;
        Duels.interrupt(mob);
        Host h = ACTIVE.get(mob);
        boolean rising = h != null && h.body.phase == NmBody.Phase.GETUP;
        boolean physical = isPhysicalHit(source);
        boolean terrain = TerrainImpacts.matches(source);
        boolean vanillaFall = source.is(DamageTypes.FALL);
        boolean vehicle = source.is(DamageTypes.FLY_INTO_WALL);
        if (!physical && !rising && !terrain && !vanillaFall && !vehicle) return;
        try {
            if (h == null) h = ensure(mob, level);
            if (h == null) return;
            if (terrain) {
                h.terrain.damageApplied(h, amount);
                return;
            }
            if (vanillaFall) {
                h.terrain.vanillaFall(h, amount);
                if (!rising) return;
            }
            if (vehicle) {
                Vec3 at = h.vehicle == null ? mob.getEyePosition().add(mob.getLookAngle()) : h.vehicle.position();
                ImpactWounds.vehicle(mob, h.body, at, amount);
                if (!rising) return;
            }
            var strike = Duels.contact(source.getDirectEntity(), mob);
            MeleeContact contact = strike == null ? meleeContact(h.body, source)
                    : new MeleeContact(strike.entry(), CombatHit.from(source));
            if (rising && physical && tryRiseStep(h, source, amount)) {
                applyHit(mob, h.body, source, amount, nmHealth(mob), contact, true);
                if (!AnimationOptions.meleeContact()) Dismemberment.hit(mob, source, amount, contact.point());
                return;
            }
            boolean onFeet = rising && h.body.interruptGetUpForHit();
            boolean brace = !rising && physical && canBraceHit(h,source,amount);
            if (brace) {
                h.impacts.cancel(h.body);
                h.body.stopPartial();
                h.stopArrowReach();
                if (strike!=null) Duels.braced(strike);
                if (!h.locomotion) {
                    h.body.startWalking();
                    h.locomotion=true;
                    setStepAssist(mob,true);
                }
                h.footingUntil=h.body.ticks+35;
                h.stopAttackSwing();
                // Let the pelvis guide the feet instead of starting a combat strafe
                // while the horizontal hit velocity decays, including the extra Punch push.
                if (source.getDirectEntity() instanceof AbstractArrow)
                    h.attackBalanceUntil = Math.max(h.attackBalanceUntil, h.body.ticks + 12);
            } else h.react();
            if (source.getDirectEntity() instanceof AbstractArrow arrow && mob.getHealth() <= 0) {
                h.lethalArrow = arrowImpact(mob, h.body, arrow);
            } else if (physical) {
                applyHit(mob, h.body, source, amount, nmHealth(mob), contact, brace);
                if (!AnimationOptions.meleeContact()) {
                    Dismemberment.hit(mob, source, amount, contact.point());
                }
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

    public static boolean corpseTerrainImpact(RagdollEntity corpse, NmBody body) {
        return TerrainImpacts.corpse(corpse, body);
    }

    /** A damage source on a body: the right GTA IV reaction on the right part. */
    public static void applyHit(Entity owner, NmBody b, DamageSource source, float amount, double health) {
        applyHit(owner, b, source, amount, health, meleeContact(b, source), false);
    }

    private static void applyHit(Entity owner, NmBody b, DamageSource source, float amount, double health,
                                 MeleeContact melee, boolean brace) {
        Wounds.Entry contact = melee.point();
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        b.health = health;
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            BlastState recent = BLASTED.get(owner);
            boolean alreadyThrown = recent != null && recent.tick() == owner.level().getGameTime();
            Vec3 pos = source.getSourcePosition() != null ? source.getSourcePosition() : (direct != null ? direct.position() : null);
            ImpactWounds.blast(owner, b, alreadyThrown ? recent.center() : pos, amount);
            if (!alreadyThrown && pos != null) b.explosion(new double[]{pos.x, pos.y, pos.z}, BLAST_RADIUS, BLAST_SPEED);
        } else if (Tacz.isBullet(direct)) {
            // applied with the rest of this tick's bullets (a shotgun's pellets as one blast)
            Entity shooter = direct instanceof Projectile projectile && projectile.getOwner() != null
                    ? projectile.getOwner() : attacker;
            GUN_HITS.add(owner, direct, shooter, amount, shooter instanceof LivingEntity living ? living.getEyePosition() : null,
                    Tacz.weapon(direct).forImpact(), Tacz.headshot(direct), Tacz.contact(direct, owner));
        } else if (direct instanceof Projectile proj) {
            if (brace && proj instanceof AbstractArrow arrow)
                applyArrowImpact(owner,b,arrowImpact(owner,b,arrow),health,true);
            else projectileHit(owner, b, proj, health);
        } else if (attacker != null && attacker == direct) {
            var strike = Duels.contact(attacker,owner);
            Vec3 eye = strike != null ? strike.blade().hand()
                    : contact == null ? attacker.getEyePosition() : meleeOrigin(attacker);
            Vec3 look = attacker.getViewVector(1.0f);
            if (contact != null) {
                Vec3 direction = HostEnvironment.vector(contact.world()).subtract(eye).normalize();
                if (direction.lengthSqr() > 1e-6) look = direction;
            } else if (attacker instanceof IronGolem && isHost(owner)) {
                Vec3 chest = HostEnvironment.vector(b.chestMc());
                eye = new Vec3(attacker.getX(), chest.y - 0.32, attacker.getZ());
                look = chest.subtract(eye).normalize();
            }
            double k = PUNCH_BASE + PUNCH_PER_DAMAGE * amount;
            if (attacker instanceof Player p && p.isSprinting()) k += SPRINT_BONUS;
            CombatHit hit = melee.hit();
            boolean thrust = hit.strike() == CombatStrike.SPEAR_THRUST && CompatOptions.spearPush();
            if (owner instanceof Mob victim && contact != null && health > 0 && thrust) {
                Host host = ACTIVE.get(victim);
                if (host != null && host.body == b && startThrust(host, attacker, look, source)) {
                    // Retain the local wound and reaction. Put the extra momentum through the whole body.
                    k = Math.min(k, 65) + Math.max(0, k - 65) * .5;
                }
            }
            double[] e = {eye.x, eye.y, eye.z}, l = {look.x, look.y, look.z};
            double[] state = contact == null ? b.renderState() : null;
            var blade = BladeContact.strike(owner, b, source, amount, contact, l);
            l = blade.direction();
            BladeHit response=blade.reaction();
            if (response!=null) {
                // Spend part of the existing hit budget on the local body.
                // A heavy hit still starts the native full-body reaction.
                double[] point=Bleeding.world(b.renderState(),response.part(),HostEnvironment.xyz(response.local()));
                double strength=Math.min(14,5+amount*1.2)*response.force().length();
                if (!brace) strength=Math.min(strength,k*.25);
                b.weaponImpulse(response.part(),point,dev.ragdoll.pose.M.mul(l,strength),.82*response.force().length());
                k-=strength;
                if (brace && response.steps() && owner instanceof Mob victim) {
                    Host host=ACTIVE.get(victim);
                    if (host!=null) host.attackBalanceUntil=b.ticks+response.interruptTicks();
                }
            }
            if (brace) {
                b.lastHit=contact==null ? b.chestMc() : contact.world().clone();
                if (response==null) b.shove(b.lastHit,dev.ragdoll.pose.M.mul(l,Math.min(17,6+amount*1.5)),null);
            } else if (contact==null) b.meleeWithoutGuard(e,l,k);
            else b.meleeAtRenderPart(contact.part(),contact.world(),e,l,k);
            if (attacker instanceof LivingEntity living) {
                float knockback = knockback(owner, living, source);
                if (knockback > 0) {
                    Vec3 away = HostEnvironment.vector(b.hipsMc()).subtract(attacker.position());
                    Vec3 direction = away.horizontalDistanceSqr() > 1e-6 ? away : look;
                    applyEnchantmentPush(b, enchantmentPush(owner, direction, knockback * MELEE_KNOCKBACK_SPEED));
                }
            }
            Wounds.Entry wound = contact == null ? Wounds.entry(state, e, l, 6, b.size()) : contact;
            if (wound!=null && blade.incision()!=null) {
                LimbInjuries.hit(owner, wound.part(), amount, wound.local()[1]);
                Bleeding.blade(owner,b,wound.part(),wound.local(),amount,blade.incision());
            } else Bleeding.impact(owner, b, wound, amount, hit);
            if (contact == null) Wounds.bleedAt(owner, state, e, l, b.lastHit, 0.4, b.size(), hit);
            else Wounds.bleed(owner, contact.world(), l, 0.4, hit);
            if (blade.cut()>=0 && owner instanceof Mob mob && Dismemberment.cut(mob,blade.cut(),source,wound)) {
                if (blade.cut()>=Skeleton.R_THIGH) b.catchFall();
            }
        }
    }

    /** Delirium's room's explosion: parts within 5 m thrown at up to 15 m/s. */
    static final double BLAST_RADIUS = 5, BLAST_SPEED = 15;
    /** Bodies an explosion threw at its detonation, and the game tick: its damage then adds no second blast. */
    private record BlastState(long tick, Vec3 center) {}
    private static final Map<Entity, BlastState> BLASTED = new WeakHashMap<>();

    /**
     * An explosion goes off: every host and corpse in its reach is thrown, before (and whether or not) its damage
     * lands. The damage can't carry it: a TACZ rocket's own hit just before leaves the mob invulnerable to the
     * blast's smaller damage, so vanilla never applies it (and TACZ's blast barely knocks anything back, the push
     * TNT's throw rides on).
     */
    static void onDetonate(ServerLevel level, net.minecraft.world.level.Explosion explosion, List<Entity> affected) {
        Vec3 at = explosion.center();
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
                if (!e.ignoreExplosion(explosion)) Dismemberment.blast(e, body, at, explosion.radius());
                body.explosion(center, BLAST_RADIUS, BLAST_SPEED);
                BLASTED.put(e, new BlastState(level.getGameTime(), at));
            } catch (RuntimeException ex) {
                RagdollForge.LOG.error("Could not throw {} with an explosion", e, ex);
            }
        }
    }

    private static final int THRUST_TICKS = 5;

    private static boolean startThrust(Host h, Entity attacker, Vec3 look, DamageSource source) {
        NmBody b = h.body;
        Vec3 away = HostEnvironment.vector(b.hipsMc()).subtract(attacker.position()).multiply(1, 0, 1).normalize();
        if (away.dot(look) < .65 || !canStepBack(h)) return false;
        double approach = -HostEnvironment.vector(b.motionMc()).dot(away);
        double speed = 1.75 + Mth.clamp(.35 * approach, -.75, .6);
        if (attacker instanceof LivingEntity living && knockback(h.mob, living, source) > 0) speed *= .45;
        Vec3 push = enchantmentPush(h.mob, away, speed);
        if (push.dot(away) < .001) return false;
        h.thrustStep = push.scale(1.0 / THRUST_TICKS);
        h.thrustTicks = THRUST_TICKS;
        return true;
    }

    private static boolean canStepBack(Host h) {
        NmBody b = h.body;
        if (h.air != Air.NONE || !h.mob.isAlive() || h.mob.isInWater() || h.mob.isInLava()
                || h.mob.onClimbable() || b.phase != NmBody.Phase.ACTIVE || b.legsSevered()
                || b.fallen() || b.hasPendingBodyImpact() || GravityGun.isHeld(h.mob)) return false;
        // Vanilla knockback can briefly lift the invisible host. Check the rig's actual footing.
        double[] hips = b.hipsMc();
        double scale = b.size().body;
        double floor = b.groundHeight(hips[0], hips[2], hips[1] - 1.04 * scale, hips[1]);
        return Double.isFinite(floor) && hips[1] - floor > .42 * scale
                && b.headMc()[1] - hips[1] > .43 * scale;
    }

    private static void continueThrust(Host h, boolean vehicle) {
        if (!CompatOptions.spearPush() || vehicle || !canStepBack(h) || h.mob.horizontalCollision
                || HostEnvironment.vector(h.body.motionMc()).dot(h.thrustStep.normalize()) > 3.5) {
            h.thrustTicks = 0;
            return;
        }
        h.body.kick(HostEnvironment.xyz(h.thrustStep));
        h.thrustTicks--;
    }

    private static Vec3 enchantmentPush(Entity owner, Vec3 direction, double speed) {
        double resistance = owner instanceof LivingEntity living && living.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null
                ? living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
        return direction.multiply(1, 0, 1).normalize().scale(Math.min(speed, MAX_ENCHANTMENT_PUSH) * (1 - resistance));
    }

    private static void applyEnchantmentPush(NmBody body, Vec3 velocity) {
        if (velocity.lengthSqr() > 1e-6) body.kick(HostEnvironment.xyz(velocity));
    }

    private record ArrowImpact(AbstractArrow arrow, Wounds.Entry contact, Vec3 start, Vec3 velocity, Vec3 punch) {}

    private static ArrowImpact arrowImpact(Entity owner, NmBody body, AbstractArrow arrow) {
        Vec3 from = arrow.position();
        Vec3 velocity = arrow.getDeltaMovement();
        Wounds.Entry hit = Wounds.entry(body.renderState(), HostEnvironment.xyz(from), HostEnvironment.xyz(velocity),
                velocity.length(), body.size(), slimProjectileBody(owner));
        float knockback = punch(owner, arrow);
        Vec3 punch = knockback > 0 ? enchantmentPush(owner, velocity, knockback * ARROW_PUNCH_SPEED) : Vec3.ZERO;
        return new ArrowImpact(arrow, hit, from, velocity.scale(20), punch);
    }

    public static void finishArrowDamage(Mob mob, DamageSource source) {
        Host h = ACTIVE.get(mob);
        if (h == null || h.lethalArrow == null || h.lethalArrow.arrow() != source.getDirectEntity()) return;
        ArrowImpact impact = h.lethalArrow;
        h.lethalArrow = null;
        if (mob.isAlive()) applyArrowImpact(mob, h.body, impact, nmHealth(mob));
    }

    /** A projectile on a body: the shot reaction, impulse, and visible wound. */
    public static void projectileHit(Entity owner, NmBody body, Projectile projectile, double health) {
        if (projectile instanceof AbstractArrow arrow) {
            applyArrowImpact(owner, body, arrowImpact(owner, body, arrow), health);
        } else {
            applyProjectileImpact(owner, body, projectile.position(), projectile.getDeltaMovement().scale(20), health, false);
        }
    }

    private static void applyArrowImpact(Entity owner, NmBody body, ArrowImpact impact, double health) {
        applyArrowImpact(owner,body,impact,health,false);
    }

    private static void applyArrowImpact(Entity owner, NmBody body, ArrowImpact impact, double health, boolean brace) {
        if (impact.velocity().lengthSqr() < 1e-6) return;
        boolean stickArrow = impact.arrow().getPierceLevel() == 0;
        Wounds.Entry hit = impact.contact();
        double[] direction = HostEnvironment.xyz(impact.velocity());
        // The native shot task also lifts the pelvis on a horizontal hit. Keep grounded
        // reactions directional, with the full impulse for a heavy hit or a wounded host.
        boolean planted = body.bracingRise() || groundedArrowHit(owner, impact.arrow()) && body.phase == NmBody.Phase.ACTIVE
                && !body.fallen() && body.uprightAt(owner.getY());
        if (planted) {
            if (hit == null) {
                // An animated target can change pose when physics takes over. Retry along the flight line.
                Vec3 back = impact.start().subtract(impact.velocity().normalize().scale(3));
                hit = Wounds.entry(body.renderState(), HostEnvironment.xyz(back), direction, 12, body.size(), slimProjectileBody(owner));
            }
            body.lastHit = hit == null ? body.chestMc() : hit.world().clone();
            double speed = impact.velocity().length();
            double impulse = brace ? Math.min(13, speed * .22) : speed * ARROW_PUSH_PER_SPEED;
            body.shove(body.lastHit, HostEnvironment.xyz(impact.velocity().scale(impulse / speed)), null);
            Host host = ACTIVE.get(owner);
            if (brace && !body.bracingRise() && host != null && host.body == body) {
                double step = Math.min(2.2, impact.velocity().horizontalDistance() * .038);
                host.pendingArrowStep = enchantmentPush(owner, impact.velocity(), step);
            }
            if (hit == null) Wounds.bleed(owner, body.lastHit, direction, 1.0);
            else if (!body.bracingRise() && hit.part() != Skeleton.HEAD && health > 0 && body.severedMask() == 0) {
                if (host != null && host.body == body) host.pendingArrowWound = hit;
            }
        } else if (hit == null) {
            applyProjectileImpact(owner, body, impact.start(), impact.velocity(), health, stickArrow);
        } else {
            body.shotAtRenderPart(hit.part(), hit.world(), direction, health, impact.velocity().length() * ARROW_PUSH_PER_SPEED,
                    isHost(owner));
        }
        if (hit != null) {
            if (stickArrow) Wounds.addArrow(owner, hit);
            Bleeding.impact(owner,body,hit,4,"arrow");
            Wounds.bleed(owner, hit.world(), direction, 1.0);
        }
        applyEnchantmentPush(body, impact.punch());
    }

    private static void applyProjectileImpact(Entity owner, NmBody body, Vec3 point, Vec3 velocity, double health,
                                              boolean stickArrow) {
        if (velocity.lengthSqr() < 1e-6) return;
        Vec3 back = point.subtract(velocity.normalize().scale(3));
        double[] from = HostEnvironment.xyz(back), dir = HostEnvironment.xyz(velocity);
        double[] state = body.renderState();
        body.shot(from, dir, health, velocity.length() * ARROW_PUSH_PER_SPEED, isHost(owner));
        if (stickArrow) Wounds.addArrow(owner, state, from, dir, body.size());
        Wounds.bleedAt(owner, state, from, dir, body.lastHit, 1.0, body.size());
    }

    public static void hitCorpseWithArrow(RagdollEntity ragdoll, AbstractArrow arrow) {
        NmBody body = ragdoll.physicsBody();
        if (body == null) return;
        body.cancelGetUp();
        applyArrowImpact(ragdoll, body, arrowImpact(ragdoll, body, arrow), ragdoll.isCorpse() ? 0 : 150);
    }

    // ------------------------------------------------------------------ guns (TACZ)

    /** This tick's bullets on each body, as GTA IV's weapon reactions; before the bodies step. */
    private static void applyGunHits(ServerLevel level) {
        for (Map.Entry<Entity, GunHits.TargetHits> entry : GUN_HITS.drain(level).entrySet()) {
            Entity target = entry.getKey();
            if (target.level() != level || target.isRemoved()) continue;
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
            try (var marks = new BloodMarks.Batch(target)) {
                boolean slim = slimProjectileBody(target);
                for (GunHits.Batch batch : entry.getValue().batches()) {
                    GunImpact.apply(marks, body, batch, health, living, slim);
                }
            } catch (RuntimeException e) {
                RagdollForge.LOG.error("Could not apply gun hits to {}", target, e);
                if (h != null) release(h);
            }
        }
    }

    static HumanoidGun.Release gunRelease(Mob mob) {
        Host host = ACTIVE.get(mob);
        return host != null && host.gunRelease != null && host.gunRelease.tick() == mob.level().getGameTime()
                ? host.gunRelease : null;
    }

    static void captureGunRelease(Mob mob, HumanoidGun.Pose pose, Vec3 direction, float damage) {
        Host host = ACTIVE.get(mob);
        if (host != null && gunRelease(mob) == null && HumanoidGun.holding(mob)) {
            host.gunRelease = HumanoidGun.release(mob, pose, direction, damage);
        }
    }

    /** Debug: shove every host mob / dummy near a point. */
    public static int shoveNear(ServerLevel level, Vec3 at, Vec3 dir, double strength, Vec3 lookAt) {
        int n = CowBodyEntity.shoveNear(level, at, dir, strength, lookAt);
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
        boolean bleedOut = TerminalInjury.clear(mob);
        AbstractArrow arrow = !bleedOut && source.getDirectEntity() instanceof AbstractArrow hit ? hit : null;
        Host h = ACTIVE.get(mob);
        if (h == null) {
            // Record the death even when the resulting corpse will start out dormant.
            h = takeOver(mob, level, false);
            if (h == null) return false;
            if (!bleedOut && arrow == null && isPhysicalHit(source)) applyHit(mob, h.body, source, 4f, 0);
        }
        ArrowImpact impact = arrow == null ? null : h.lethalArrow != null && h.lethalArrow.arrow() == arrow
                ? h.lethalArrow : arrowImpact(mob, h.body, arrow);
        ACTIVE.remove(mob);
        setStepAssist(mob, false);
        GravityGun.releaseTarget(mob);
        h.impacts.cancel(h.body);
        h.body.die();
        RagdollEntity r = new RagdollEntity(RagdollForge.RAGDOLL.get(), level);
        r.captureSkinTexture(HostTypes.corpseTexture(mob));
        r.initFromBody(h.body, true);
        r.captureEquipment(host);
        if (!level.addFreshEntity(r)) {
            h.body.destroy();
            BodyIO.sendDrop(mob);
            return false;
        }
        r.commitEquipmentTransfer(host);
        CorpseEquipment.handoffDuringRelease(mob, r);
        Wounds.transfer(mob, r);
        Bleeding.transfer(mob,r);
        if (impact != null) {
            applyArrowImpact(r, h.body, impact, 0);
            h.body.carryArrowImpact(HostEnvironment.xyz(impact.velocity()));
        }
        CorpseEquipment.releaseOnDeath(r);
        GUN_HITS.transfer(mob, r, source.getDirectEntity());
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
   public static double[] bloodPose(Entity entity) {
      Host h=entity instanceof Mob mob?ACTIVE.get(mob):null;
      if(h!=null)return h.body.renderState();
      if(entity instanceof RagdollEntity corpse && corpse.physicsBody()!=null)return corpse.physicsBody().renderState();
      if (isAnimatedHost(entity)) return animatedRenderState((Mob) entity);
      if(entity instanceof Mob mob && isHost(mob))return dev.ragdoll.nm.McRig.renderState(
         dev.ragdoll.nm.McRig.bipedPose(new double[]{0,0,.75},mob.yBodyRot,mob.walkAnimation.position(),mob.walkAnimation.speed(),0),
         new double[]{mob.getX(),mob.getY(),mob.getZ()},HostTypes.size(mob));
      return null;
   }
    private static double[] animatedRenderState(Mob mob) {
        double[] origin = {mob.getX(), mob.getY(), mob.getZ()};
        return McRig.renderState(AnimationFrames.sample(mob, origin, 1), origin, HostTypes.size(mob));
    }

    public static boolean unarmedZombie(LivingEntity entity) {
        return (entity instanceof Zombie || dev.ragdoll.forge.compat.HundredYearsWar.undeadModel(entity)==net.minecraft.world.entity.EntityType.ZOMBIE)
                && entity.getMainHandItem().isEmpty() && entity.getOffhandItem().isEmpty();
    }

    private static boolean wantsPhysicalReach(Mob mob) {
        LivingEntity target = mob.getTarget();
        return unarmedZombie(mob) && target != null && target.isAlive()
                && mob.distanceToSqr(target) <= ZOMBIE_REACH_RANGE * ZOMBIE_REACH_RANGE;
    }

    private static boolean canReturnToAnimation(Host h, boolean injured, boolean contact, boolean vehicle) {
        return !injured && animatedLocomotion() && !h.impacts.active() && !TerminalInjury.active(h.mob)
            && !BladeContact.staggered(h.mob) && !BladeContact.embedded(h.mob)
            && !h.reachingForWound() && !h.body.recoveringBalance() && !wantsPhysicalReach(h.mob) && h.body.severedMask()==0
            && h.locomotion && !h.burning && !h.bracing && h.air==Air.NONE
            && h.handSupport == null && !vehicle && !contact && h.mob.hurtTime == 0 && h.mob.onGround()
            && h.attackSwingUntil == 0 && !h.body.usingStepSupport() && !h.body.navigationLanding()
            && !h.mob.isInWater() && !h.mob.onClimbable() && h.body.uprightAt(h.mob.getY()) && !h.body.fallen();
    }
    public static boolean animatedLocomotion() {
        return dev.ragdoll.forge.AnimationOptions.SERVER.isLoaded() && dev.ragdoll.forge.AnimationOptions.ENABLED.get();
    }

    public static boolean detachedContactsSupported() {
        NmSystem system = nm();
        return system != null && system.detachedContactsSupported;
    }
}
