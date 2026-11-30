package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.mixin.ArrowAccessor;
import dev.ragdoll.nm.BodyContacts;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import dev.ragdoll.pose.M;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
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
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.StartTracking;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLPaths;

public final class BodyManager {
   public static final double PUNCH_BASE = 35.0;
   public static final double PUNCH_PER_DAMAGE = 6.0;
   public static final double SPRINT_BONUS = 40.0;
   public static final double ARROW_PUSH_PER_SPEED = 0.8;
   public static final double BUMP_IMPULSE = 30.0;
   public static final double BUMP_MIN_SPEED = 2.5;
   public static final int BUMP_COOLDOWN = 50;
   public static final int TERRAIN_INTERVAL = 5;
   private static final int RECOVERY_STILL_TICKS = 35;
   private static final int LEDGE_REACH_TICKS = 10;
   private static final int LEDGE_HANG_TICKS = 22;
   private static final int ATTACK_SWING_TICKS = 6;
   private static final int ATTACK_BALANCE_TICKS = 15;
   private static final double CORPSE_LAUNCH_VERTICAL = 0.48;
   private static final double CORPSE_LAUNCH_HORIZONTAL = 0.28;
   private static final int HEALTHY_GETUP_WAIT_TICKS = 32;
   private static final int WOUNDED_GETUP_WAIT_TICKS = 56;
   private static final double BULLET_LOOKOUT = 48.0;
   private static final Map<Mob, BodyManager.Host> ACTIVE = new IdentityHashMap<>();
   private static final Map<Mob, RagdollEntity> GOLEM_CORPSES = new WeakHashMap<>();
   private static final Map<Entity, Integer> LAST_BUMP = new WeakHashMap<>();
   private static final Map<Mob, Integer> WALK_RETRY = new WeakHashMap<>();
   private static final Map<Player, Vec3> LAST_POS = new WeakHashMap<>();
   private static final Map<Player, Vec3> PLAYER_VEL = new WeakHashMap<>();
   private static final Map<Player, Integer> LAST_PLAYER_RECOIL = new WeakHashMap<>();
   private static final Map<Projectile, Integer> NOTICED_PROJECTILES = new WeakHashMap<>();
   private static boolean nearMissUnavailable;

   private BodyManager() {
   }

   public static Path configDir() {
      return FMLPaths.CONFIGDIR.get().resolve("activeragdoll");
   }

   public static NmSystem nm() {
      if (NmSystem.failure() != null) {
         return null;
      } else {
         try {
            return NmSystem.get(configDir());
         } catch (LinkageError | RuntimeException var1) {
            RagdollForge.LOG.error("Delirium Physics could not start - ragdolls are off. Check config/activeragdoll", var1);
            return null;
         }
      }
   }

   /**
    * TACZ initially tests its upright vanilla hitbox. While physics drives an entity, accept that hit only when
    * the bullet's current segment also crosses the rendered physical body; body processing handles rejected hits.
    */
   private static boolean hitsDrawnBody(Entity hurt, Entity bullet) {
      double[] state;
      BodyManager.Host host = hurt instanceof Mob mob ? ACTIVE.get(mob) : null;
      if (host != null && !host.locomotion) {
         state = host.body.renderState();
      } else if (hurt instanceof RagdollEntity ragdoll && ragdoll.physicsBody() != null) {
         state = ragdoll.physicsBody().renderState();
      } else {
         return true;
      }
      Vec3 from = bullet.position();
      Vec3 velocity = bullet.getDeltaMovement();
      double length = velocity.length();
      if (length < 1.0E-3) return true;
      return Wounds.entry(state, new double[]{from.x, from.y, from.z},
         new double[]{velocity.x, velocity.y, velocity.z}, length + 0.5) != null;
   }

   public static void register(IEventBus bus) {
      Tacz.setHitFilter(BodyManager::hitsDrawnBody);
      bus.addListener((EntityLeaveLevelEvent event) -> {
         if (!event.getLevel().isClientSide()) {
            if (event.getEntity() instanceof Mob m) {
               GOLEM_CORPSES.remove(m);
               BodyManager.Host h = ACTIVE.remove(m);
               if (h != null) {
                  h.body.destroy();
               }
            }
         }
      });
      bus.addListener((LevelTickEvent event) -> {
         if (event.phase == Phase.END && event.level instanceof ServerLevel level) {
            tickWorld(level);
         }
      });
      bus.addListener((StartTracking event) -> {
         Entity entity = event.getTarget();
         if (event.getEntity() instanceof ServerPlayer player) {
            if (Wounds.has(entity)) {
               Wounds.send(entity, player);
            }

            if (entity instanceof Mob mob && isHost(mob) && mob.isAlive()) {
               try {
                  BodyManager.Host h = ensure(mob, player.serverLevel(), true);
                  if (h != null) {
                     BodyIO.sendState(mob.getId(), h.body.renderState(), player);
                  }
               } catch (RuntimeException var5) {
                  RagdollForge.LOG.error("Could not start physical rendering for {}", mob, var5);
               }
            }
         }
      });
   }

   public static boolean isHost(Entity e) {
      return HostTypes.eligible(e);
   }

   public static boolean blocksVehicleMount(Entity rider, Entity vehicle) {
      if (rider instanceof Mob mob && isHost(mob) && !rider.level().isClientSide && HostEnvironment.isVehicle(vehicle) && nm() != null) {
         BodyManager.Host h = ACTIVE.get(mob);
         HostEnvironment.Vehicle box = HostEnvironment.vehicle(vehicle);
         return box.approaching(mob.getBoundingBox()) || h != null && h.vehicle == vehicle;
      } else {
         return false;
      }
   }

   public static boolean pauseAi(Mob mob) {
      if (mob.level().isClientSide) {
         return false;
      } else {
         BodyManager.Host h = ACTIVE.get(mob);
         if (h != null && !h.locomotion) {
            stopMovementInput(mob);
            return true;
         } else {
            return false;
         }
      }
   }

   public static boolean walkingOnStairs(Mob mob) {
      BodyManager.Host h = ACTIVE.get(mob);
      return h != null && h.body.usingStepSupport();
   }

   public static boolean walkInsteadOfJump(Mob mob, double x, double y, double z) {
      BodyManager.Host h = ACTIVE.get(mob);
      if (h != null && h.locomotion && mob.level() instanceof ServerLevel level && !mob.isInWater() && !mob.isInLava() && !mob.onClimbable()) {
         HostEnvironment.Step step = HostEnvironment.stepAhead(level, mob, x, z);
         return step == HostEnvironment.Step.UP
            || step != HostEnvironment.Step.BLOCKED && y - mob.getY() <= HostEnvironment.lowStepHeight(mob) && HostEnvironment.onStairTread(level, mob);
      } else {
         return false;
      }
   }

   private static void stopMovementInput(Mob mob) {
      mob.setJumping(false);
      mob.setZza(0.0F);
      mob.setXxa(0.0F);
      mob.setYya(0.0F);
   }

   private static double nmHealth(LivingEntity e) {
      return 200.0 * Math.max(0.0F, e.getHealth()) / Math.max(1.0F, e.getMaxHealth());
   }

   static BodyManager.Host ensure(Mob mob, ServerLevel level) {
      return ensure(mob, level, false);
   }

   private static BodyManager.Host ensure(Mob mob, ServerLevel level, boolean locomotion) {
      BodyManager.Host h = ACTIVE.get(mob);
      if (h != null) {
         return h;
      } else {
         NmSystem nm = nm();
         if (nm == null) {
            return null;
         } else {
            double[] feet = new double[]{mob.getX(), mob.getY(), mob.getZ()};
            Vec3 v = mob.getDeltaMovement();
            double armPitch = locomotion ? 0.0 : HostTypes.profile(mob).hitArmPitch();
            double vy = mob.onGround() ? 0.0 : v.y;
            NmBody body = NmBody.takeOver(
               nm,
               feet,
               mob.yBodyRot,
               mob.walkAnimation.position(),
               locomotion ? 0.0 : mob.walkAnimation.speed(),
               armPitch,
               new double[]{v.x * 20.0, vy * 20.0, v.z * 20.0},
               BodyIO.collectTerrain(level, feet)
            );
            body.health = nmHealth(mob);
            body.setStrength(1.0 + 0.6 * mob.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
            h = new BodyManager.Host(mob, body);
            h.locomotion = locomotion;
            if (locomotion) {
               body.startWalking();
            }

            h.terrainTimer = 5;
            ACTIVE.put(mob, h);
            return h;
         }
      }
   }

   public static Vec3 velocity(Player p) {
      return PLAYER_VEL.getOrDefault(p, Vec3.ZERO);
   }

   private static void trackPlayers(ServerLevel level) {
      for (ServerPlayer p : level.players()) {
         Vec3 now = p.position();
         Vec3 last = LAST_POS.put(p, now);
         Vec3 d = last == null ? Vec3.ZERO : now.subtract(last);
         PLAYER_VEL.put(p, d.lengthSqr() > 4.0 ? Vec3.ZERO : d);
      }
   }

   public static List<double[]> playerBoxes(ServerLevel level, AABB area) {
      List<double[]> out = new ArrayList<>();

      for (ServerPlayer p : level.players()) {
         if (!p.isSpectator() && p.getBoundingBox().intersects(area)) {
            AABB b = p.getBoundingBox();
            // Client movement can report a much larger velocity than a body can resist.
            Vec3 v = velocity(p).scale(20.0);
            double horizontalSpeed = Math.hypot(v.x, v.z);
            if (horizontalSpeed > 1.5) {
               v = new Vec3(v.x * 1.5 / horizontalSpeed, v.y, v.z * 1.5 / horizontalSpeed);
            }
            Vec3 c = b.getCenter();
            out.add(
               new double[]{c.x, c.y, c.z, b.getXsize() * 0.4, b.getYsize() / 2.0, b.getZsize() * 0.4, v.x, v.y, v.z}
            );
         }
      }

      return out;
   }

   private static void tickWorld(ServerLevel level) {
      if (nm() != null) {
         trackPlayers(level);
         applyGunHits(level);
         discoverHosts(level);
         bumps(level);
         noticeNearMisses(level);
         List<BodyManager.Host> hosts = new ArrayList<>();
         List<NmBody> bodies = new ArrayList<>();

         for (BodyManager.Host h : List.copyOf(ACTIVE.values())) {
            Mob mob = h.mob;
            if (mob.level() == level && ACTIVE.get(mob) == h) {
               if (mob.isAlive() && isHost(mob) && level.isPositionEntityTicking(mob.blockPosition()) && !(mob.position().distanceToSqr(h.lastFeet) > 36.0)) {
                  hosts.add(h);
                  bodies.add(h.body);
               } else {
                  release(h);
               }
            }
         }

         List<? extends RagdollEntity> ragdolls = level.getEntities(
            EntityTypeTest.forClass(RagdollEntity.class), r -> r.isAlive() && r.physicsBody() != null && level.isPositionEntityTicking(r.blockPosition())
         );

         for (RagdollEntity ragdoll : ragdolls) {
            bodies.add(ragdoll.physicsBody());
         }

         try {
            BodyContacts.resolve(bodies);
         } catch (RuntimeException var9) {
            RagdollForge.LOG.error("Could not resolve ragdoll contacts", var9);
         }

         for (BodyManager.Host hx : hosts) {
            Mob mob = hx.mob;
            if (ACTIVE.get(mob) == hx) {
               try {
                  if (!tickHost(level, hx)) {
                     release(hx);
                  }
               } catch (RuntimeException var8) {
                  RagdollForge.LOG.error("Ragdoll of {} failed", mob, var8);
                  release(hx);
               }
            }
         }

         for (RagdollEntity ragdoll : ragdolls) {
            ragdoll.tickPhysics(level);
         }
      }
   }

   public static boolean handlesBodyPush(Entity first, Entity second) {
      if (first.level().isClientSide) {
         return false;
      } else {
         BodyManager.Host left = first instanceof Mob a ? ACTIVE.get(a) : null;
         BodyManager.Host right = second instanceof Mob b ? ACTIVE.get(b) : null;
         if (left != null && right != null) {
            return first.isAlive() && second.isAlive() && left.body.acceptsBodyContacts() && right.body.acceptsBodyContacts();
         } else {
            BodyManager.Host host = left != null ? left : right;
            return host != null
               && host.mob.isAlive()
               && host.body.acceptsBodyContacts()
               && (left != null ? second : first) instanceof ServerPlayer player
               && !player.isSpectator();
         }
      }
   }

   private static void discoverHosts(ServerLevel level) {
      var supported=HostTypes.types();
      Map<EntityType<?>,List<Mob>> candidates=new IdentityHashMap<>();
      for(Mob mob:level.getEntities(EntityTypeTest.forClass(Mob.class),
         ex->supported.contains(ex.getType()) && ex.isAlive() && !ACTIVE.containsKey(ex) && isHost(ex) && level.isPositionEntityTicking(ex.blockPosition()))) {
         candidates.computeIfAbsent(mob.getType(),key->new ArrayList<>()).add(mob);
      }
      // Discover all supported types in one world traversal, retaining type processing order.
      for (EntityType<? extends Mob> type : supported) {
         for (Mob mob : candidates.getOrDefault(type,List.of())) {
            try {
               HostTypes.Profile profile = HostTypes.profile(mob);
               HostEnvironment.Vehicle threat = HostEnvironment.threat(level, mob);
               boolean hazard = mob.isOnFire() || longFall(level, mob, mob.getDeltaMovement().y) || threat != null;
               if (!hazard) {
                  if (profile.autoWalkingTakeover() && mob.tickCount >= WALK_RETRY.getOrDefault(mob, 0) && HostEnvironment.walking(mob)) {
                     ensure(mob, level, true);
                  }
               } else {
                  BodyManager.Host h = ensure(mob, level);
                  if (h != null && threat != null) {
                     h.vehicle = threat.entity();
                  }
               }
            } catch (RuntimeException var5) {
               RagdollForge.LOG.error("Could not take over {}", mob, var5);
               WALK_RETRY.put(mob, mob.tickCount + 60);
            }
         }
      }
   }

   public static void beforeFallMove(Mob mob, double downwardSpeed) {
      if (mob.level() instanceof ServerLevel level && mob.isAlive() && isHost(mob)) {
         BodyManager.Host h = ACTIVE.get(mob);
         if (h == null || h.body.phase == NmBody.Phase.ACTIVE && (h.air == BodyManager.Air.NONE || h.air == BodyManager.Air.HIGH_FALL)) {
            if (h != null && h.air != BodyManager.Air.NONE || longFall(level, mob, downwardSpeed)) {
               try {
                  if (h == null) {
                     h = ensure(mob, level);
                  }

                  if (h == null) {
                     return;
                  }

                  if (h.air == BodyManager.Air.NONE) {
                     beginFall(h);
                  }

                  tryLedge(level, h, downwardSpeed);
               } catch (RuntimeException var6) {
                  RagdollForge.LOG.error("Could not start a fall reaction for {}", mob, var6);
                  if (h != null) {
                     release(h);
                  }
               }
            }
         }
      }
   }

   private static boolean longFall(ServerLevel level, Mob mob, double verticalSpeed) {
      if (!(verticalSpeed > -0.16) && !mob.onGround() && !mob.isInWater() && !mob.isInLava() && !mob.onClimbable()) {
         double remaining = 1.5 - mob.fallDistance;
         return remaining <= 0.0 || HostEnvironment.floorDistance(level, mob, mob.getBoundingBox(), remaining) >= remaining;
      } else {
         return false;
      }
   }

   private static void beginFall(BodyManager.Host h) {
      h.react();
      h.air(BodyManager.Air.HIGH_FALL);
      h.body.startHighFall();
   }

   private static boolean tryLedge(ServerLevel level, BodyManager.Host h, double downwardSpeed) {
      Mob mob = h.mob;
      if (!h.triedGrab && !h.burning && !(downwardSpeed > -0.15) && !mob.onGround() && !mob.isInWater() && !mob.isInLava() && !mob.onClimbable()) {
         NmBody b = h.body;
         Vec3 shoulders = HostEnvironment.vector(b.shoulderMc(true)).lerp(HostEnvironment.vector(b.shoulderMc(false)), 0.5);
         Vec3 projected = shoulders.add(0.0, Math.max(-0.33, downwardSpeed * 1.4), 0.0);
         HostEnvironment.Ledge ledge = HostEnvironment.ledge(level, mob, projected);
         if (ledge == null) {
            return false;
         } else {
            h.react();
            h.launchHipHeight = Double.NaN;
            h.ledge = ledge;
            h.triedGrab = true;
            h.air(BodyManager.Air.REACHING);
            b.turnForLedge(HostEnvironment.xyz(ledge.outward()));
            b.approachLedge(HostEnvironment.xyz(ledge.centre()), HostEnvironment.xyz(ledge.outward()));
            b.grab(HostEnvironment.xyz(ledge.left()), HostEnvironment.xyz(ledge.right()), HostEnvironment.xyz(ledge.outward()), 1.2F);
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean tickHost(ServerLevel level, BodyManager.Host h) {
      Mob mob = h.mob;
      NmBody b = h.body;
      Vec3 vanillaFeet = mob.position();
      Vec3 movement = vanillaFeet.subtract(h.lastFeet);
      boolean refreshMesh = --h.terrainTimer <= 0 || h.air != BodyManager.Air.NONE || h.guided && !mob.onGround();
      BodyIO.refreshTerrain(level, b, refreshMesh);
      if (refreshMesh) {
         h.terrainTimer = 5;
      }

      if (!h.locomotion || h.walking || movement.lengthSqr() > 4.0E-4) {
         catchArrows(level, h);
      }

      if (ACTIVE.get(mob) != h) {
         return false;
      } else {
         if (Tacz.loaded() && !h.locomotion) {
            catchBullets(level, h);
         }

         if (ACTIVE.get(mob) != h) {
            return false;
         } else {
            b.updateLivingHealth(nmHealth(mob));
            if (h.riseFeet != null && !HostEnvironment.canStandAt(level, mob, h.riseFeet)) {
               h.react();
            }

            if (b.phase == NmBody.Phase.ACTIVE) {
               updateFire(h);
               updateFall(level, h);
            }

            HostEnvironment.Vehicle vehicle = updateVehicle(level, h);
            double[] previousPose = b.renderState();
            AABB bodyBounds = BodyIO.bounds(previousPose);
            List<double[]> players = playerBoxes(level, bodyBounds.inflate(1.5));
            if (HostEnvironment.movingPlayerContact(players, bodyBounds)) {
               h.playerContactUntil = mob.tickCount + 5;
            }

            boolean bodyContact = b.hasPendingBodyContact() || mob.tickCount < h.playerContactUntil;
            boolean combat = mob.swinging || mob.isUsingItem() || h.combatPostureUntil>b.ticks;
            b.setCombatPosture(combat && h.locomotion && mob.isAlive() && mob.hurtTime==0 && mob.onGround()
               && !mob.isInWater() && !mob.onClimbable() && !bodyContact && !h.burning && !h.bracing
               && h.air==BodyManager.Air.NONE && !b.fallen() && !b.usingStepSupport() && !b.navigationLanding()
               && h.handSupport==null && b.phase==NmBody.Phase.ACTIVE);
            if (h.attackSwingUntil != 0 && (b.ticks >= h.attackSwingUntil || h.air != BodyManager.Air.NONE)) {
               h.stopAttackSwing();
            }

            boolean attackBalance = h.attackBalanceUntil > b.ticks && mob.onGround() && h.air == BodyManager.Air.NONE;
            updateHandSupport(level, h, bodyContact);
            boolean lowStep = h.locomotion && !bodyContact && walkingLowStep(level, h, movement);
            boolean followBalance = bodyContact || attackBalance && !lowStep;
            if (!lowStep && b.finishStepSupport()) {
               h.lowStepUntil = 0;
               if (bodyContact) {
                  b.startWalking();
               } else {
                  b.resumeFromStairs(HostEnvironment.v3(movement));
               }
            }

            Vec3 walkingDirection = Vec3.ZERO;
            if (lowStep) {
               guideLowStep(level, h, vanillaFeet, movement);
            } else if (h.locomotion) {
               if (followBalance && mob.onGround() && !h.airborneGuidance && !b.navigationLanding()) {
                  if (h.walking) {
                     b.stopWalking();
                  }

                  h.walking = false;
               } else {
                  walkingDirection = prepareLocomotion(h, movement);
               }
            }

            boolean landing = b.navigationLanding();
            if (landing) {
               b.guideNavigationLanding(HostEnvironment.xyz(vanillaFeet), mob.yBodyRot);
            }

            boolean idle = h.locomotion
               && !h.walking
               && !lowStep
               && !landing
               && !followBalance
               && h.attackSwingUntil == 0
               && h.handSupport == null
               && !h.burning
               && !h.bracing
               && h.air == BodyManager.Air.NONE
               && mob.onGround()
               && movement.lengthSqr() < 1.0E-6
               && vehicle == null;
            if (idle && players.isEmpty() && b.idleArmsReady() && b.settledStanding()) {
               return true;
            } else {
               b.setHostMovers(players, vehicle == null ? null : vehicle.mover(), vehicle != null && vehicle.playerDriven());
               b.tick(idle);
               if (!b.finite()) {
                  throw new IllegalStateException("non-finite physics pose");
               } else {
                  if (vehicle != null && b.phase == NmBody.Phase.ACTIVE) {
                     int agility = mob.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.2 ? 2 : 3;
                     double damage = b.vehicleImpact(agility);
                     if (damage > 0.0) {
                        h.react();
                        h.bracing = false;
                        h.vehicleHitTick = b.ticks;
                        mob.hurt(level.damageSources().flyIntoWall(), (float)(damage * mob.getMaxHealth() / 200.0));
                        if (ACTIVE.get(mob) != h) {
                           return false;
                        }
                     }
                  }

                  if (h.followingLaunch()) {
                     b.followLaunchHeight(vanillaFeet.y + h.launchHipHeight, mob.getDeltaMovement().y * 20.0);
                  }

                  Vec3 hips = HostEnvironment.vector(b.hipsMc());
                  if (h.locomotion && !lowStep && !landing && !h.airborneGuidance && mob.onGround() && (b.fallen() || b.headMc()[1] - hips.y < 0.4)) {
                     h.react();
                  }

                  if (h.locomotion) {
                     if (!landing && !lowStep) {
                        moveWithLocomotion(level, h, vanillaFeet, movement, hips, walkingDirection, followBalance);
                     }
                  } else {
                     mob.getNavigation().stop();
                     double y = h.riseFeet != null ? h.riseFeet.y : mob.getY();
                     double vy = h.riseFeet != null ? -0.08 : mob.getDeltaMovement().y;
                     if (h.air == BodyManager.Air.REACHING && b.grabbed()) {
                        h.air(BodyManager.Air.HANGING);
                        mob.fallDistance = 0.0F;
                     }

                     Vec3 feet = new Vec3(hips.x, y, hips.z);
                     if (h.ledge != null && h.air != BodyManager.Air.NONE) {
                        feet = h.ledge.keepOutside(feet, mob.getBbWidth() / 2.0F + 0.02);
                     }

                     if (h.air == BodyManager.Air.HANGING) {
                        feet = new Vec3(feet.x, hips.y - 0.75, feet.z);
                        mob.fallDistance = 0.0F;
                        vy = b.verticalSpeed() / 20.0;
                     } else if (h.air != BodyManager.Air.NONE && !mob.onGround() && !h.followingLaunch()) {
                        vy = Math.min(-0.08, b.verticalSpeed() / 20.0);
                     }

                     mob.setDeltaMovement(0.0, vy, 0.0);
                     mob.setPos(feet.x, feet.y, feet.z);
                     if (h.riseFeet != null) {
                        mob.setOnGround(true);
                     }
                  }

                  updateRecovery(level, h, hips);
                  h.lastFeet = mob.position();
                  BodyIO.sendState(mob, b.renderState());
                  return true;
               }
            }
         }
      }
   }

   private static void updateRecovery(ServerLevel level, BodyManager.Host h, Vec3 hips) {
      NmBody b = h.body;
      Mob mob = h.mob;
      if (b.phase == NmBody.Phase.GETUP) {
         if (b.getUpDone()) {
            Vec3 feet = h.riseFeet;
            float yaw = b.getUpMcYaw();
            b.finishGetUpAndBalance();
            mob.setPos(feet.x, feet.y, feet.z);
            mob.setYRot(yaw);
            mob.setYBodyRot(yaw);
            // Let vanilla LookControl retain the independent target gaze.
            mob.setDeltaMovement(0.0, -0.08, 0.0);
            mob.setOnGround(true);
            h.riseFeet = null;
            h.reactionTick = b.ticks;
         }
      } else if (!h.locomotion && !h.burning && h.air == BodyManager.Air.NONE && !h.bracing && h.handSupport == null) {
         Vec3 feet = HostEnvironment.standingSpot(level, mob, hips);
         if (feet == null) {
            h.stableTicks = 0;
            h.downSince = -1;
         } else {
            int recovering = b.ticks - h.reactionTick;
            boolean upright = b.uprightAt(feet.y);
            boolean lyingStill = !upright && b.movingSlowly(0.75);
            if (upright) {
               h.downSince = -1;
            } else if (lyingStill && h.downSince < 0) {
               h.downSince = b.ticks;
            }

            boolean ready = upright && b.balancing() && (b.settledStanding() || !b.taskRunning() && b.movingSlowly(1.0));
            h.stableTicks = ready ? h.stableTicks + 1 : 0;
            if (recovering >= 8 && h.stableTicks >= 4) {
               mob.setPos(feet.x, feet.y, feet.z);
               mob.setOnGround(true);
               h.locomotion = true;
            } else if (lyingStill && b.ticks - h.downSince >= getUpWaitTicks(b.healthRatio())) {
               h.riseFeet = feet;
               h.downSince = -1;
               LivingEntity target = mob.getTarget();
               Vec3 toward = target != null && target.isAlive() ? target.position().subtract(feet) : Vec3.ZERO;
               float facing = toward.horizontalDistanceSqr() < 0.25 ? Float.NaN : (float)Math.toDegrees(Math.atan2(-toward.x, toward.z));
               b.startGetUp(HostEnvironment.xyz(feet), facing);
            } else if (upright && recovering >= 35 && !b.taskRunning() && !b.balancing() && b.movingSlowly(0.75)) {
               b.resumeWalking();
            }
         }
      } else {
         h.downSince = -1;
      }
   }

   private static int getUpWaitTicks(double healthRatio) {
      return (int)Math.round(Mth.lerp(healthRatio, 56.0, 32.0));
   }

   private static boolean walkingLowStep(ServerLevel level, BodyManager.Host h, Vec3 movement) {
      Mob mob = h.mob;
      if (!h.airborneGuidance
         && !h.body.navigationLanding()
         && !(mob.getDeltaMovement().y > 0.1)
         && !mob.isInWater()
         && !mob.isInLava()
         && !mob.onClimbable()
         && !mob.getNavigation().isDone()) {
         double maxStep = HostEnvironment.lowStepHeight(mob);
         if (movement.y > 0.02) {
            return movement.y <= maxStep && HostEnvironment.canStandAt(level, mob, mob.position());
         } else if (movement.y < -0.02) {
            double remaining = maxStep - mob.fallDistance;
            return mob.onGround()
               ? movement.y >= -maxStep
               : remaining > 0.0 && HostEnvironment.floorDistance(level, mob, mob.getBoundingBox(), remaining) < remaining;
         } else if (!mob.onGround()
            || mob.tickCount >= h.lowStepUntil
               && (!h.body.usingStepSupport() || !(movement.horizontalDistanceSqr() > 1.0E-4) || h.body.stairFeetPlanted(HostEnvironment.v3(mob.position())))) {
            MoveControl move = mob.getMoveControl();
            HostEnvironment.Step step = HostEnvironment.stepAhead(level, mob, move.getWantedX(), move.getWantedZ());
            return step == HostEnvironment.Step.UP || step == HostEnvironment.Step.DOWN;
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private static void guideLowStep(ServerLevel level, BodyManager.Host h, Vec3 feet, Vec3 movement) {
      Mob mob = h.mob;
      if (Math.abs(movement.y) > 0.02) {
         h.lowStepUntil = mob.tickCount + 5;
      }

      Vec3 forward = movement.multiply(1.0, 0.0, 1.0);
      Vec3 direction = forward.lengthSqr() > 4.0E-4 ? forward.normalize() : mob.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
      h.body
         .stepSupport(
            HostEnvironment.v3(feet), HostEnvironment.v3(direction), forward.horizontalDistance(), mob.yBodyRot, (x, z) -> HostEnvironment.treadHeight(level, mob, x, z)
         );
      h.walking = true;
      h.guided = false;
      h.slowWalkTicks = 0;
   }

   private static Vec3 prepareLocomotion(BodyManager.Host h, Vec3 movement) {
      NmBody b = h.body;
      if (!h.mob.onGround()) {
         b.cancelNavigationLanding();
         h.airborneGuidance = true;
      } else if (h.airborneGuidance) {
         h.airborneGuidance = false;
         b.startNavigationLanding();
         h.guidedHipHeight = 0.75;
      }

      var target=h.mob.getTarget();
      boolean ranged=h.mob.getMainHandItem().getItem() instanceof net.minecraft.world.item.BowItem
         || h.mob.getMainHandItem().getItem() instanceof net.minecraft.world.item.CrossbowItem
         || h.mob.getOffhandItem().getItem() instanceof net.minecraft.world.item.BowItem
         || h.mob.getOffhandItem().getItem() instanceof net.minecraft.world.item.CrossbowItem;
      if(ranged && target!=null && target.isAlive() && !h.airborneGuidance && !b.navigationLanding()
         && b.ticks>=h.walkResumeAt && h.mob.onGround() && !h.mob.isInWater() && !h.mob.onClimbable()) {
         Vec3 travel=movement.multiply(1,0,1);
         if(travel.lengthSqr()<1e-5) travel=h.mob.getDeltaMovement().multiply(1,0,1);
         Vec3 facing=target.position().subtract(h.mob.position()).multiply(1,0,1);
         if(travel.lengthSqr()>1e-5 && facing.lengthSqr()>1e-5) {
            Vec3 direction=travel.normalize();facing=facing.normalize();
            alignBodyYaw(h.mob,facing);
            if(!h.walking) b.resumeWalking();
            h.walking=true;h.guided=false;
            b.walk(direction.x,direction.z,Mth.clamp(travel.length()*20,0.2,3.2),facing.x,facing.z);
            return direction;
         }
      }

      if (!h.airborneGuidance && !b.navigationLanding() && b.ticks >= h.walkResumeAt && HostEnvironment.walking(h.mob)) {
         Vec3 direction = h.mob.getNavigation().getPath().getNextEntityPos(h.mob).subtract(h.lastFeet).multiply(1.0, 0.0, 1.0).normalize();
         if (direction.horizontalDistanceSqr() > 0.5) {
            alignBodyYaw(h.mob, direction);
            if (!h.walking) {
               b.resumeWalking();
            }

            h.walking = true;
            h.guided = false;
            b.walk(direction.x, direction.z, Mth.clamp(movement.horizontalDistance() * 20.0, 0.75, 3.2));
            return direction;
         }
      }

      beginGuidance(h);
      return Vec3.ZERO;
   }

   /** Keeps vanilla navigation yaw and the physical walking heading on the same forward vector. */
   private static void alignBodyYaw(Mob mob, Vec3 direction) {
      float target = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
      float current = mob.yBodyRot;
      float delta = Mth.wrapDegrees(target - current);
      float step = Mth.clamp(delta, -12.0F, 12.0F);
      float yaw = current + step;
      mob.setYBodyRot(yaw);
      mob.setYRot(yaw);
      // Let vanilla LookControl retain the independent target gaze.
   }

   private static void beginGuidance(BodyManager.Host h) {
      if (!h.guided) {
         if (h.walking) {
            h.body.stopWalking();
         }

         h.slowWalkTicks = 0;
         h.walking = false;
         h.guided = true;
         h.guidedHipHeight = Mth.clamp(h.body.hipsMc()[1] - h.lastFeet.y, 0.65, 0.79);
      }
   }

   private static void moveWithLocomotion(
      ServerLevel level, BodyManager.Host h, Vec3 feet, Vec3 movement, Vec3 hips, Vec3 walkingDirection, boolean followBalance
   ) {
      Vec3 next = new Vec3(hips.x, feet.y, hips.z);
      if (followBalance && h.mob.onGround()) {
         h.slowWalkTicks = 0;
         Vec3 root = HostEnvironment.safeWalk(level, h.mob, next) ? next : h.lastFeet;
         h.mob.setPos(root.x, feet.y, root.z);
      } else {
         if (h.walking) {
            double progress = next.subtract(h.lastFeet).dot(walkingDirection);
            // A 180-degree turn takes longer than the old 12-tick stall timeout.
            // Keep the physical controller active instead of switching to translated navigation mid-turn.
            h.slowWalkTicks = h.body.navigationTurning() ? 0 : progress < 0.02 ? h.slowWalkTicks + 1 : 0;
            if (!h.body.fallen() && h.slowWalkTicks <= 12 && HostEnvironment.safeWalk(level, h.mob, next)) {
               h.mob.setPos(next.x, next.y, next.z);
               return;
            }

            beginGuidance(h);
            h.walkResumeAt = h.body.ticks + 10;
         }

         if (h.mob.onGround() && movement.horizontalDistanceSqr() < 1.0E-6 && next.subtract(feet).horizontalDistanceSqr() < 0.25 && HostEnvironment.safeWalk(level, h.mob, next)) {
            h.mob.setPos(next.x, feet.y, next.z);
         } else {
            Vec3 target = feet.add(0.0, h.guidedHipHeight, 0.0);
            if (hips.distanceToSqr(target) > 4.0E-4 || movement.lengthSqr() > 4.0E-4) {
               Vec3 motion = movement.scale(20.0);
               if (h.mob.onGround()) {
                  motion = motion.multiply(1.0, 0.0, 1.0);
               }

               if (h.mob.onGround() && motion.horizontalDistanceSqr() > 0.01 && !h.body.fallen()) {
                  boolean ranged=h.mob.getMainHandItem().getItem() instanceof net.minecraft.world.item.BowItem
                     || h.mob.getMainHandItem().getItem() instanceof net.minecraft.world.item.CrossbowItem
                     || h.mob.getOffhandItem().getItem() instanceof net.minecraft.world.item.BowItem
                     || h.mob.getOffhandItem().getItem() instanceof net.minecraft.world.item.CrossbowItem;
                  Vec3 facing=ranged && h.mob.getTarget()!=null && h.mob.getTarget().isAlive()
                     ?h.mob.getTarget().position().subtract(h.mob.position()):motion;
                  if(facing.horizontalDistanceSqr()>1e-5)
                     h.body.turnToYaw((float)Math.toDegrees(Math.atan2(-facing.x, facing.z)));
               }
               h.body.followNavigation(HostEnvironment.xyz(target), HostEnvironment.xyz(motion));
            }
         }
      }
   }

   private static void updateFire(BodyManager.Host h) {
      boolean onFire = h.mob.isOnFire();
      if (onFire && !h.burning) {
         h.react();
      }

      if (onFire || h.burning) {
         h.body.setBurning(onFire);
      }

      h.burning = onFire;
   }

   private static void updateFall(ServerLevel level, BodyManager.Host h) {
      Mob mob = h.mob;
      NmBody b = h.body;
      int elapsed = b.ticks - h.airTick;
      if (h.air == BodyManager.Air.LAUNCHED) {
         if (mob.getDeltaMovement().y > 0.0 && !mob.isInWater() && !mob.onClimbable()) {
            return;
         }

         h.air(BodyManager.Air.HIGH_FALL);
         if (!mob.onGround()) {
            b.startHighFall();
         }
      }

      if (h.air != BodyManager.Air.HANGING || elapsed >= 22 || !h.ledge.remains(level, mob) || elapsed >= 8 && !b.holdingLedge()) {
         if (h.air == BodyManager.Air.NONE || !mob.onGround() && !mob.isInWater() && !mob.onClimbable()) {
            if (h.air == BodyManager.Air.NONE && longFall(level, mob, mob.getDeltaMovement().y)) {
               beginFall(h);
            }

            if (h.air != BodyManager.Air.HIGH_FALL || !tryLedge(level, h, mob.getDeltaMovement().y)) {
               if (h.air == BodyManager.Air.REACHING && elapsed < 10 && h.ledge.remains(level, mob)) {
                  if (elapsed > 0) {
                     b.turnForLedge(HostEnvironment.xyz(h.ledge.outward()));
                     b.approachLedge(HostEnvironment.xyz(h.ledge.centre()), HostEnvironment.xyz(h.ledge.outward()));
                  }
               } else {
                  if (h.air == BodyManager.Air.HANGING || h.air == BodyManager.Air.REACHING) {
                     h.releaseLedge();
                     h.air(BodyManager.Air.HIGH_FALL);
                     b.startHighFall();
                  }

                  if (h.air == BodyManager.Air.HIGH_FALL) {
                     Vec3 feet = HostEnvironment.vector(b.hipsMc()).add(0.0, -0.7, 0.0);
                     double depth = Mth.clamp(-b.verticalSpeed() * 0.1, 0.45, 5.0);
                     if (HostEnvironment.nearLanding(level, mob, feet, depth)) {
                        b.catchFall();
                        h.air(BodyManager.Air.CATCH_FALL);
                     }
                  }
               }
            }
         } else {
            h.releaseLedge();
            if (h.air != BodyManager.Air.CATCH_FALL) {
               b.catchFall();
            }

            h.triedGrab = false;
            h.launchHipHeight = Double.NaN;
            h.air(BodyManager.Air.NONE);
         }
      } else {
         b.supportHangingWeight(h.ledge.centre().y);
      }
   }

   private static void updateHandSupport(ServerLevel level, BodyManager.Host h, boolean bodyContact) {
      NmBody b = h.body;
      Mob mob = h.mob;
      if (h.air != BodyManager.Air.NONE || h.burning || h.bracing || h.attackSwingUntil != 0 || b.phase != NmBody.Phase.ACTIVE || !mob.onGround()) {
         h.releaseHandSupport();
      } else if (h.handSupport != null) {
         if (b.ticks >= h.handSupportUntil || !h.handSupport.remains(level, mob)) {
            h.releaseHandSupport();
         }
      } else {
         boolean staggering = !h.locomotion && b.ticks - h.reactionTick <= 18;
         if ((staggering || bodyContact) && b.ticks >= h.handSupportReadyAt) {
            HostEnvironment.HandSupport support = HostEnvironment.handSupport(level, mob, b);
            if (support == null) {
               return;
            }

            b.braceHand(HostEnvironment.xyz(support.point()), HostEnvironment.xyz(support.normal()), support.left());
            h.handSupport = support;
            h.handSupportUntil = b.ticks + 10;
            h.handSupportReadyAt = b.ticks + 22;
         }
      }
   }

   private static HostEnvironment.Vehicle updateVehicle(ServerLevel level, BodyManager.Host h) {
      AABB box = h.mob.getBoundingBox();
      HostEnvironment.Vehicle vehicle;
      if (h.vehicle != null && h.vehicle.isAlive() && h.vehicle.level() == level && h.vehicle.getBoundingBox().intersects(box.inflate(4.0))) {
         vehicle = HostEnvironment.vehicle(h.vehicle);
      } else {
         vehicle = HostEnvironment.threat(level, h.mob);
         h.vehicle = vehicle == null ? null : vehicle.entity();
      }

      boolean approaching = vehicle != null
         && vehicle.approaching(box)
         && h.body.phase == NmBody.Phase.ACTIVE
         && h.air == BodyManager.Air.NONE
         && !h.burning
         && h.body.ticks - h.vehicleHitTick >= 20;
      if (approaching) {
         if (!h.bracing) {
            h.react();
            h.bracing = true;
            h.body.startBrace();
         }

         h.body
            .controlBrace(
               HostEnvironment.xyz(vehicle.center()),
               HostEnvironment.xyz(vehicle.velocity().multiply(1.0, 0.0, 1.0).normalize()),
               HostEnvironment.xyz(box.getCenter())
            );
         h.braceTick = h.body.ticks;
      } else if (h.bracing && h.body.ticks - h.braceTick > 5) {
         h.body.stopBrace();
         h.bracing = false;
      }

      return vehicle;
   }

   private static void release(BodyManager.Host h) {
      if (ACTIVE.remove(h.mob, h)) {
         BodyIO.sendDrop(h.mob);
         h.body.destroy();
      }
   }

   private static void bumps(ServerLevel level) {
      for (ServerPlayer p : level.players()) {
         if (!p.isSpectator()) {
            Vec3 pv = velocity(p);
            double speed = Math.hypot(pv.x, pv.z) * 20.0;
            if (!(speed < 2.5)) {
               for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(0.5, 0.0, 0.5), BodyManager::isHost)) {
                  Vec3 to = mob.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
                  if (!(to.length() > 1.0)
                     && !(to.length() < 0.001)
                     && !(to.normalize().dot(new Vec3(pv.x, 0.0, pv.z).normalize()) < 0.5)) {
                     if (ACTIVE.containsKey(mob)) {
                        if (to.length() < 0.7) {
                           recoilPlayer(p, pv);
                        }
                        continue;
                     }
                     Integer last = LAST_BUMP.get(mob);
                     if (last == null || mob.tickCount - last >= 50) {
                        LAST_BUMP.put(mob, mob.tickCount);
                        BodyManager.Host h = ensure(mob, level);
                        if (h != null && h.body.phase == NmBody.Phase.ACTIVE) {
                           h.react();
                           double k = 30.0 * Math.min(2.0, speed / 4.3);
                           Vec3 dir = new Vec3(pv.x, 0.0, pv.z).normalize().scale(k);
                           h.body.shove(null, new double[]{dir.x, dir.y, dir.z}, new double[]{p.getX(), p.getEyeY(), p.getZ()});
                        }
                     }
                  }
               }
               for (RagdollEntity ragdoll : level.getEntitiesOfClass(RagdollEntity.class, p.getBoundingBox().inflate(0.25), r -> r.physicsBody() != null)) {
                  Vec3 to = ragdoll.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
                  if (to.lengthSqr() > 0.001 && to.lengthSqr() < 0.7 * 0.7 && to.normalize().dot(pv.normalize()) > 0.5) {
                     recoilPlayer(p, pv);
                     break;
                  }
               }
            }
         }
      }
   }

   private static void recoilPlayer(ServerPlayer player, Vec3 velocity) {
      int lastRecoil = LAST_PLAYER_RECOIL.getOrDefault(player, -20);
      if (player.tickCount - lastRecoil >= 12) {
         LAST_PLAYER_RECOIL.put(player, player.tickCount);
         Vec3 recoil = new Vec3(-velocity.x, 0.0, -velocity.z).normalize().scale(0.13);
         player.push(recoil.x, 0.05, recoil.z);
         player.hurtMarked = true;
      }
   }

   private static void noticeNearMisses(ServerLevel level) {
      if (nearMissUnavailable) {
         return;
      }
      for (BodyManager.Host h : ACTIVE.values()) {
         if (h.mob.level() != level || !h.mob.isAlive() || h.body.fallen()) {
            continue;
         }
         AABB vicinity = h.mob.getBoundingBox().inflate(1.5);
         for (Projectile projectile : level.getEntitiesOfClass(Projectile.class, vicinity)) {
            if (NOTICED_PROJECTILES.containsKey(projectile)) {
               continue;
            }
            Vec3 motion = projectile.getDeltaMovement();
            if (motion.lengthSqr() < 0.01 || h.mob.distanceToSqr(projectile) < 0.5) {
               continue;
            }
            Vec3 toChest = HostEnvironment.vector(h.body.chestMc()).subtract(projectile.position());
            if (motion.dot(toChest) <= 0.0) {
               continue;
            }
            try {
               if (h.body.nearMiss(HostEnvironment.xyz(projectile.position()), HostEnvironment.xyz(motion))) {
                  NOTICED_PROJECTILES.put(projectile, projectile.tickCount);
                  h.react();
               }
            } catch (UnsatisfiedLinkError missingSdkEntry) {
               // Older private SDK builds may lack the near-miss extension.
               nearMissUnavailable = true;
               return;
            }
         }
      }
   }

   public static void meleeAttack(Mob attacker, Entity target) {
      if (attacker.isAlive() && isHost(attacker) && attacker.level() instanceof ServerLevel level) {
         BodyManager.Host var10 = ACTIVE.get(attacker);

         try {
            if (var10 == null) {
               var10 = ensure(attacker, level, true);
            }

            if (var10 == null) {
               return;
            }

            NmBody b = var10.body;
            if (!var10.locomotion
               || var10.air != BodyManager.Air.NONE
               || b.phase != NmBody.Phase.ACTIVE
               || b.navigationLanding()
               || b.fallen()
               || var10.burning
               || attacker.isInWater()
               || attacker.onClimbable()) {
               return;
            }

            Vec3 point = target.getBoundingBox().getCenter().add(0.0, target.getBbHeight() * 0.14, 0.0);
            Vec3 toward = point.subtract(HostEnvironment.vector(b.hipsMc())).multiply(1.0, 0.0, 1.0).normalize();
            if (toward.horizontalDistanceSqr() < 0.5) {
               return;
            }

            var10.releaseHandSupport();
            boolean lunge = attacker.onGround() && !b.usingStepSupport()
               && !(attacker instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin);
            if (lunge) {
               b.resumeWalking();
               b.stopWalking();
               var10.walking = false;
               var10.guided = false;
               var10.attackBalanceUntil = b.ticks + 15;
            }

            boolean left = attacker.getMainArm() == HumanoidArm.LEFT && !attacker.getMainHandItem().isEmpty();
            b.attackSwing(HostEnvironment.xyz(point), HostEnvironment.xyz(toward), lunge, left);
            var10.attackSwingUntil = b.ticks + 6;
            var10.combatPostureUntil=b.ticks+(attacker.getMainHandItem().getItem() instanceof net.minecraft.world.item.AxeItem?14:12);
         } catch (RuntimeException var9) {
            RagdollForge.LOG.error("Could not animate the physical attack for {}", attacker, var9);
            if (var10 != null) {
               release(var10);
            }
         }
      }
   }

   public static void golemLaunch(Entity target) {
      if (target instanceof Mob mob && target.level() instanceof ServerLevel && isHost(mob)) {
         Vec3 speed = mob.getDeltaMovement();
         RagdollEntity corpse = GOLEM_CORPSES.remove(mob);
         if (!(speed.y <= 0.04)) {
            BodyManager.Host h = ACTIVE.get(mob);

            try {
               if (corpse != null) {
                  if (!corpse.isRemoved() && corpse.physicsBody() != null) {
                     Vec3 throwSpeed = speed.multiply(0.28, 0.48, 0.28).scale(20.0);
                     corpse.physicsBody().launch(HostEnvironment.xyz(throwSpeed));
                  }

                  return;
               }

               if (h == null || !mob.isAlive()) {
                  return;
               }

               h.react();
               h.triedGrab = false;
               h.air(BodyManager.Air.LAUNCHED);
               h.launchHipHeight = Mth.clamp(h.body.hipsMc()[1] - mob.getY(), 0.18, 0.82);
               h.body.launch(HostEnvironment.xyz(speed.scale(20.0)));
            } catch (RuntimeException var6) {
               RagdollForge.LOG.error("Could not launch the physics body for {}", mob, var6);
               if (h != null) {
                  release(h);
               }
            }
         }
      }
   }

   public static void damageApplied(Mob mob, DamageSource source, float amount) {
      if (!(amount <= 0.0F) && isHost(mob) && mob.level() instanceof ServerLevel level) {
         BodyManager.Host h = ACTIVE.get(mob);
         boolean rising = h != null && h.body.phase == NmBody.Phase.GETUP;
         boolean physical = isPhysicalHit(source);
         if (physical || rising) {
            try {
               if (h == null) {
                  h = ensure(mob, level);
               }

               if (h == null) {
                  return;
               }

               h.react();
               if (physical) {
                  applyHit(mob, h.body, source, amount, nmHealth(mob));
               } else {
                  Vec3 direction = source.getSourcePosition() == null
                     ? mob.getLookAngle().multiply(-1.0, 0.0, -1.0)
                     : mob.position().subtract(source.getSourcePosition()).multiply(1.0, 0.0, 1.0).normalize();
                  Vec3 impulse = direction.scale(18.0F + 3.0F * amount);
                  h.body.shove(null, HostEnvironment.xyz(impulse), null);
                  h.body.catchFall();
               }
            } catch (RuntimeException var9) {
               RagdollForge.LOG.error("Could not apply a physical hit to {}", mob, var9);
               if (h != null) {
                  release(h);
               }
            }
         }
      }
   }

   static boolean isPhysicalHit(DamageSource s) {
      return s.is(DamageTypeTags.IS_EXPLOSION) || s.getDirectEntity() instanceof Projectile || s.getEntity() != null && s.getEntity() == s.getDirectEntity();
   }

   public static void applyHit(Entity owner, NmBody b, DamageSource source, float amount, double health) {
      Entity direct = source.getDirectEntity();
      Entity attacker = source.getEntity();
      b.health = health;
      if (source.is(DamageTypeTags.IS_EXPLOSION)) {
         Vec3 pos = source.getSourcePosition() != null ? source.getSourcePosition() : (direct != null ? direct.position() : null);
         if (pos != null) {
            b.explosion(new double[]{pos.x, pos.y, pos.z}, 5.0, 15.0);
         }
      } else if (Tacz.isBullet(direct)) {
         GunHits.add(owner, direct, amount, attacker instanceof LivingEntity l ? l.getEyePosition() : null);
      } else if (direct instanceof Projectile proj) {
         projectileHit(owner, b, proj, health);
      } else if (attacker != null && attacker == direct) {
         Vec3 eye = attacker.getEyePosition();
         Vec3 look = attacker.getViewVector(1.0F);
         if (attacker instanceof IronGolem && isHost(owner)) {
            Vec3 chest = HostEnvironment.vector(b.chestMc());
            eye = new Vec3(attacker.getX(), chest.y - 0.32, attacker.getZ());
            look = chest.subtract(eye).normalize();
         }

         double k = 35.0 + 6.0 * amount;
         if (attacker instanceof Player p && p.isSprinting()) {
            k += 40.0;
         }
         k *= HostTypes.meleeImpulseScale(owner);

         double[] e = new double[]{eye.x, eye.y, eye.z};
         double[] l = new double[]{look.x, look.y, look.z};
         double[] state = b.renderState();
         b.melee(e, l, k);
         if (owner.level() instanceof ServerLevel sw) {
            Wounds.bleedAt(sw, state, e, l, b.lastHit, 0.4);
         }
      }
   }

   public static void projectileHit(Entity owner, NmBody b, Projectile proj, double health) {
      Vec3 v = proj.getDeltaMovement().scale(20.0);
      if (!(v.lengthSqr() < 1.0E-6)) {
         Vec3 back = proj.position().subtract(v.normalize().scale(3.0));
         double[] from = new double[]{back.x, back.y, back.z};
         double[] dir = new double[]{v.x, v.y, v.z};
         double[] state = b.renderState();
         b.shot(from, dir, health, v.length() * 0.8, isHost(owner));
         if (proj instanceof AbstractArrow arrow && arrow.getPierceLevel() == 0) {
            Wounds.addArrow(owner, state, from, dir);
         }

         if (owner.level() instanceof ServerLevel sw) {
            Wounds.bleedAt(sw, state, from, dir, b.lastHit, 1.0);
         }
      }
   }

   private static void applyGunHits(ServerLevel level) {
      Iterator var1 = GunHits.drain().entrySet().iterator();

      while (true) {
         Entity target;
         GunHits.Batch batch;
         NmBody body;
         double health;
         boolean living;
         BodyManager.Host h;
         while (true) {
            if (!var1.hasNext()) {
               return;
            }

            Entry<Entity, GunHits.Batch> entry = (Entry<Entity, GunHits.Batch>)var1.next();
            target = entry.getKey();
            batch = entry.getValue();
            if (target.level() == level && !target.isRemoved() && !batch.pellets.isEmpty()) {
               h = target instanceof Mob m ? ACTIVE.get(m) : null;
               if (h != null) {
                  if (h.mob.isAlive()) {
                     h.react();
                     body = h.body;
                     health = nmHealth(h.mob);
                     living = true;
                     break;
                  }
               } else if (target instanceof RagdollEntity r && r.physicsBody() != null) {
                  body = r.physicsBody();
                  body.cancelGetUp();
                  health = r.isCorpse() ? 0.0 : 150.0;
                  living = false;
                  break;
               }
            }
         }

         try {
            applyGunBatch(level, body, batch, health, living);
         } catch (RuntimeException var12) {
            RagdollForge.LOG.error("Could not apply gun hits to {}", target, var12);
            if (h != null) {
               release(h);
            }
         }
      }
   }

   private static void applyGunBatch(ServerLevel level, NmBody body, GunHits.Batch batch, double health, boolean living) {
      Tacz.Profile gun = batch.profile;
      double[] state = body.renderState();
      List<double[]> rays = new ArrayList<>();

      for (GunHits.Pellet p : batch.pellets) {
         double[] dir = p.dir();
         if (p.headshot() && body.phase != NmBody.Phase.DEAD && !body.fallen()) {
            dir = M.norm(M.sub(body.headMc(), p.from()));
         }

         rays.add(new double[]{p.from()[0], p.from()[1], p.from()[2], dir[0], dir[1], dir[2]});
      }

      if (gun.shotgun() && rays.size() > 1) {
         double force = Mth.clamp(20 + 6 * rays.size(), 40, 90);
         body.gunShotgun(rays, health, 0.0, gun.set(), force, living);
      } else {
         for (int i = 0; i < rays.size(); i++) {
            double[] r = rays.get(i);
            body.gunShot(
               new double[]{r[0], r[1], r[2]},
               new double[]{r[3], r[4], r[5]},
               health,
               gun.pushFor(batch.pellets.get(i).damage()),
               gun.set(),
               gun.force(),
               living
            );
         }
      }

      double strength = gun.shotgun() ? 0.35 : 0.8;

      for (double[] r : rays) {
         Wounds.bleedAt(level, state, new double[]{r[0], r[1], r[2]}, new double[]{r[3], r[4], r[5]}, body.lastHit, strength);
      }
   }

   private static void catchBullets(ServerLevel level, BodyManager.Host h) {
      double[] state = h.body.renderState();
      AABB body = BodyIO.bounds(state);

      for (Projectile bullet : level.getEntitiesOfClass(Projectile.class, body.inflate(48.0), ex -> ex.isAlive() && Tacz.isBullet(ex))) {
         Entity owner = bullet.getOwner();
         if (owner != h.mob && !GunHits.has(h.mob, bullet)) {
            Vec3 from = bullet.position();
            Vec3 v = bullet.getDeltaMovement();
            double len = v.length();
            if (!(len < 0.1)) {
               Wounds.Entry e = Wounds.entry(
                  state, new double[]{from.x, from.y, from.z}, new double[]{v.x, v.y, v.z}, len + 0.3
               );
               if (e != null) {
                  Vec3 at = new Vec3(e.world()[0], e.world()[1], e.world()[2]);
                  if (!h.mob.getBoundingBox().inflate(0.3).clip(from, from.add(v)).isPresent() && !blocked(level, bullet, from, at)) {
                     float damage = Tacz.damage(bullet, at, 4.0F);
                     h.mob.invulnerableTime = 0;
                     h.mob.hurt(level.damageSources().thrown(bullet, owner), damage);
                     bullet.discard();
                     if (!h.mob.isAlive() || ACTIVE.get(h.mob) != h) {
                        return;
                     }
                  }
               }
            }
         }
      }
   }

   public static void catchBullets(ServerLevel level, RagdollEntity ragdoll, double[] state) {
      if (Tacz.loaded() && state != null) {
         AABB body = BodyIO.bounds(state);

         for (Projectile bullet : level.getEntitiesOfClass(Projectile.class, body.inflate(48.0), ex -> ex.isAlive() && Tacz.isBullet(ex))) {
            if (!GunHits.has(ragdoll, bullet)) {
               Vec3 from = bullet.position();
               Vec3 v = bullet.getDeltaMovement();
               double len = v.length();
               if (!(len < 0.1)) {
                  Wounds.Entry e = Wounds.entry(
                     state, new double[]{from.x, from.y, from.z}, new double[]{v.x, v.y, v.z}, len + 0.3
                  );
                  if (e != null) {
                     Vec3 at = new Vec3(e.world()[0], e.world()[1], e.world()[2]);
                     if (!blocked(level, bullet, from, at)) {
                        GunHits.add(ragdoll, bullet, Tacz.damage(bullet, at, 4.0F), null);
                        bullet.discard();
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean blocked(ServerLevel level, Entity bullet, Vec3 from, Vec3 to) {
      return level.clip(new ClipContext(from, to, Block.COLLIDER, Fluid.NONE, bullet)).getType() == Type.BLOCK;
   }

   private static void catchArrows(ServerLevel level, BodyManager.Host h) {
      double[] state = h.body.renderState();
      AABB area = BodyIO.bounds(state).inflate(4.0);

      for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, area, Entity::isAlive)) {
         if (!((ArrowAccessor)arrow).activeragdoll$isInGround() && arrow.getOwner() != h.mob) {
            Vec3 v = arrow.getDeltaMovement();
            double len = v.length();
            if (!(len < 0.1)) {
               Wounds.Entry e = Wounds.entry(
                  state, new double[]{arrow.getX(), arrow.getY(), arrow.getZ()}, new double[]{v.x, v.y, v.z}, len + 0.3
               );
               if (e != null && !h.mob.getBoundingBox().inflate(0.3).clip(arrow.position(), arrow.position().add(v)).isPresent()) {
                  float dmg = (float)Math.ceil(Mth.clamp(len * arrow.getBaseDamage(), 0.0, 2.147483647E9));
                  h.mob.hurt(level.damageSources().arrow(arrow, arrow.getOwner()), dmg);
                  level.playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 1.0F, 1.1F);
                  arrow.discard();
                  if (!h.mob.isAlive()) {
                     return;
                  }
               }
            }
         }
      }
   }

   public static int shoveNear(ServerLevel level, Vec3 at, Vec3 dir, double strength, Vec3 lookAt) {
      int n = 0;
      double[] imp = new double[]{dir.x * strength, dir.y * strength, dir.z * strength};
      double[] look = new double[]{lookAt.x, lookAt.y, lookAt.z};

      for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(6.0), BodyManager::isHost)) {
         BodyManager.Host h = ensure(mob, level);
         if (h != null && h.body.phase == NmBody.Phase.ACTIVE) {
            h.react();
            h.body.shove(null, imp, look);
            n++;
         }
      }

      for (RagdollEntity r : level.getEntities(EntityTypeTest.forClass(RagdollEntity.class), e -> e.position().distanceToSqr(at) < 36.0)) {
         if (r.shove(imp, look)) {
            n++;
         }
      }

      return n;
   }

   public static boolean onDeath(LivingEntity host, DamageSource source, ServerLevel level) {
      if (host instanceof Mob mob) {
         BodyManager.Host h = ACTIVE.remove(mob);
         if (h == null) {
            h = ensure(mob, level);
            if (h == null) {
               return false;
            }

            ACTIVE.remove(mob);
            if (isPhysicalHit(source)) {
               applyHit(mob, h.body, source, 4.0F, 0.0);
            }
         }

         h.body.finishStepSupport();
         h.body.die();
         RagdollEntity r = new RagdollEntity((EntityType<? extends RagdollEntity>)RagdollForge.RAGDOLL.get(), level);
         r.initFromBody(h.body, true);
         r.captureEquipment(host);
         r.captureSkinTexture(HostTypes.corpseTexture(mob));
         if (!level.addFreshEntity(r)) {
            h.body.destroy();
            BodyIO.sendDrop(mob);
            return false;
         } else {
            Wounds.transfer(mob, r);
            GunHits.transfer(mob, r);
            if (source.getDirectEntity() instanceof IronGolem) {
               GOLEM_CORPSES.put(mob, r);
            }

            return true;
         }
      } else {
         return false;
      }
   }

   public static List<BodyManager.Host> active() {
      return List.copyOf(ACTIVE.values());
   }

   public static boolean hasBody(Mob mob) {
      return ACTIVE.containsKey(mob);
   }

   private static enum Air {
      NONE,
      LAUNCHED,
      HIGH_FALL,
      REACHING,
      HANGING,
      CATCH_FALL;
   }

   static final class Host {
      final Mob mob;
      final NmBody body;
      int terrainTimer;
      int reactionTick;
      int stableTicks;
      int slowWalkTicks;
      int airTick;
      int braceTick;
      int combatPostureUntil;
      int vehicleHitTick = -20;
      int walkResumeAt;
      int downSince = -1;
      int playerContactUntil;
      int lowStepUntil;
      int handSupportUntil;
      int handSupportReadyAt;
      int attackSwingUntil;
      int attackBalanceUntil;
      boolean locomotion;
      boolean walking;
      boolean guided;
      boolean airborneGuidance;
      boolean burning;
      boolean bracing;
      boolean triedGrab;
      double guidedHipHeight;
      double launchHipHeight = Double.NaN;
      Vec3 lastFeet;
      Vec3 riseFeet;
      BodyManager.Air air = BodyManager.Air.NONE;
      HostEnvironment.Ledge ledge;
      HostEnvironment.HandSupport handSupport;
      Entity vehicle;

      Host(Mob mob, NmBody body) {
         this.mob = mob;
         this.body = body;
         this.lastFeet = mob.position();
      }

      void releaseHandSupport() {
         if (this.handSupport != null) {
            this.body.releaseGrab();
            this.handSupport = null;
         }
      }

      void releaseLedge() {
         if (this.ledge != null) {
            this.body.releaseGrab();
            this.ledge = null;
         }
      }

      void stopAttackSwing() {
         if (this.attackSwingUntil != 0) {
            this.body.stopAttackSwing();
            this.attackSwingUntil = 0;
         }
      }

      void react() {
         this.combatPostureUntil=0;
         this.body.setCombatPosture(false);
         this.stopAttackSwing();
         this.attackBalanceUntil = 0;
         this.releaseHandSupport();
         if (this.ledge != null) {
            this.releaseLedge();
            this.air(BodyManager.Air.HIGH_FALL);
         }

         this.body.finishStepSupport();
         this.lowStepUntil = 0;
         this.body.cancelNavigationLanding();
         this.body.cancelGetUp();
         this.riseFeet = null;
         this.stableTicks = 0;
         this.downSince = -1;
         this.mob.getNavigation().stop();
         BodyManager.stopMovementInput(this.mob);
         if (this.walking) {
            this.body.stopWalking();
            this.walking = false;
         }

         this.locomotion = false;
         this.guided = false;
         this.airborneGuidance = false;
         this.reactionTick = this.body.ticks;
      }

      boolean followingLaunch() {
         return Double.isFinite(this.launchHipHeight);
      }

      void air(BodyManager.Air next) {
         this.air = next;
         this.airTick = this.body.ticks;
      }
   }
}
