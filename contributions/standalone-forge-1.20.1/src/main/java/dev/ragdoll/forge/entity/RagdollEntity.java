package dev.ragdoll.forge.entity;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyIO;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Wounds;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.mixin.ArrowAccessor;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import java.util.EnumMap;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Quaternionf;

public class RagdollEntity extends Entity implements PoseSource {
   public static final int CORPSE_LIFETIME = 1200;
   public static final int STATE_FLOATS = 70;
   private static final EntityDataAccessor<Boolean> LEFT_HANDED = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> SKELETON_SKIN = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> PIGLIN_SKIN = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<String> SKIN_TEXTURE = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.STRING);
   private static final Map<EquipmentSlot, EntityDataAccessor<ItemStack>> EQUIPMENT = new EnumMap<>(EquipmentSlot.class);
   private NmBody body;
   private boolean dead;
   private int terrainTimer;
   private double[] lastState;
   private final double[] netState = new double[70];
   private final double[] curState = new double[70];
   private final double[] prevState = new double[70];
   private boolean hasState;

   public RagdollEntity(EntityType<? extends RagdollEntity> type, Level level) {
      super(type, level);
      this.noPhysics = true;
   }

   public boolean initDummy(double x, double y, double z, float yaw) {
      NmSystem nm = BodyManager.nm();
      if (nm == null) {
         return false;
      } else {
         double[] feet = new double[]{x, y, z};
         NmBody dummy = NmBody.takeOver(nm, feet, yaw, 0.0, 0.0, 0.0, new double[]{0.0, 0.0, 0.0}, BodyIO.collectTerrain(this.level(), feet));
         dummy.shove(null, new double[]{0.0, 0.0, 0.0}, null);
         this.initFromBody(dummy, false);
         return true;
      }
   }

   public void initFromBody(NmBody b, boolean isDead) {
      this.body = b;
      this.dead = isDead;
      this.lastState = b.renderState();
      double[] h = b.hipsMc();
      this.setPos(h[0], h[1], h[2]);
      this.setBoundingBox(BodyIO.bounds(this.lastState));
   }

   public NmBody physicsBody() {
      return this.body;
   }

   public boolean isCorpse() {
      return this.dead;
   }

   public void captureEquipment(LivingEntity host) {
      this.entityData.set(LEFT_HANDED, host.getMainArm() == HumanoidArm.LEFT);
      this.entityData.set(SKELETON_SKIN, host instanceof AbstractSkeleton);
      this.entityData.set(PIGLIN_SKIN, host instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin);

      for (Entry<EquipmentSlot, EntityDataAccessor<ItemStack>> entry : EQUIPMENT.entrySet()) {
         ItemStack stack = host.getItemBySlot(entry.getKey());
         if (!stack.isEmpty() && !EnchantmentHelper.hasVanishingCurse(stack)) {
            this.entityData.set(entry.getValue(), stack.copy());
         }
      }
   }

   public void captureSkinTexture(ResourceLocation texture) {
      this.entityData.set(SKIN_TEXTURE, texture == null ? "" : texture.toString());
   }

   public ResourceLocation skinTexture() {
      String texture = this.entityData.get(SKIN_TEXTURE);
      return texture.isEmpty() ? null : ResourceLocation.tryParse(texture);
   }

   public boolean piglinSkin() { return this.entityData.get(PIGLIN_SKIN); }

   public boolean skeletonSkin() {
      return this.entityData.get(SKELETON_SKIN);
   }

   public ItemStack equipment(EquipmentSlot slot) {
      return (ItemStack)this.entityData.get(EQUIPMENT.get(slot));
   }

   public HumanoidArm mainArm() {
      return this.entityData.get(LEFT_HANDED) ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
   }

   protected void defineSynchedData() {
      this.entityData.define(LEFT_HANDED, false);
      this.entityData.define(SKELETON_SKIN, false);
      this.entityData.define(PIGLIN_SKIN, false);
      this.entityData.define(SKIN_TEXTURE, "");

      for (EntityDataAccessor<ItemStack> tracked : EQUIPMENT.values()) {
         this.entityData.define(tracked, ItemStack.EMPTY);
      }
   }

   protected void readAdditionalSaveData(CompoundTag tag) {
   }

   protected void addAdditionalSaveData(CompoundTag tag) {
   }

   public boolean shouldBeSaved() {
      return false;
   }

   public Packet<ClientGamePacketListener> getAddEntityPacket() {
      return NetworkHooks.getEntitySpawningPacket(this);
   }

   public boolean isPickable() {
      return !this.isRemoved();
   }

   public boolean canBeHitByProjectile() {
      return false;
   }

   public boolean isPushable() {
      return false;
   }

   public boolean canBeCollidedWith() {
      return false;
   }

   public void remove(RemovalReason reason) {
      super.remove(reason);
      if (this.body != null && !this.level().isClientSide) {
         this.body.destroy();
         this.body = null;
      }
   }

   public void tick() {
      super.tick();
      if (this.level().isClientSide) {
         this.clientTick();
      } else {
         if (this.body == null || this.dead && this.tickCount > 1200) {
            this.discard();
         }
      }
   }

   public void tickPhysics(ServerLevel level) {
      if (!this.isRemoved() && this.body != null) {
         try {
            this.handleArrows();
            BodyManager.catchBullets(level, this, this.lastState);
            boolean refreshMesh = this.terrainTimer-- <= 0;
            BodyIO.refreshTerrain(level, this.body, refreshMesh);
            if (refreshMesh) {
               this.terrainTimer = 5;
            }

            this.body.setMovers(BodyManager.playerBoxes(level, this.getBoundingBox().inflate(1.5)));
            this.body.tick();
            if (!this.body.finite()) {
               this.discard();
               return;
            }

            if (!this.dead) {
               if (this.body.shouldGetUp(1.0F)) {
                  this.body.startGetUp();
               }

               if (this.body.getUpDone()) {
                  this.body.finishGetUpAndBalance();
               }
            }

            this.lastState = this.body.renderState();
            double[] h = this.body.hipsMc();
            this.setPos(h[0], h[1], h[2]);
            this.setBoundingBox(BodyIO.bounds(this.lastState));
            BodyIO.sendState(this, this.lastState);
         } catch (RuntimeException var4) {
            RagdollForge.LOG.error("Ragdoll {} failed, removing it", this.getId(), var4);
            this.discard();
         }
      }
   }

   private void handleArrows() {
      AABB area = this.getBoundingBox().inflate(4.0);

      for (AbstractArrow arrow : this.level().getEntitiesOfClass(AbstractArrow.class, area, Entity::isAlive)) {
         if (!((ArrowAccessor)arrow).activeragdoll$isInGround()) {
            Vec3 v = arrow.getDeltaMovement();
            if (!(v.lengthSqr() < 0.01)
               && Wounds.entry(
                     this.lastState,
                     new double[]{arrow.getX(), arrow.getY(), arrow.getZ()},
                     new double[]{v.x, v.y, v.z},
                     v.length() + 0.3
                  )
                  != null) {
               this.body.cancelGetUp();
               BodyManager.projectileHit(this, this.body, arrow, this.dead ? 0.0 : 150.0);
               this.level().playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 1.0F, 1.1F);
               arrow.discard();
            }
         }
      }
   }

   public boolean hurt(DamageSource source, float amount) {
      if (this.level().isClientSide || this.body == null || this.isInvulnerableTo(source)) {
         return false;
      } else if (source.getDirectEntity() instanceof AbstractArrow) {
         return false;
      } else {
         if (!Tacz.isBullet(source.getDirectEntity())) {
            this.body.cancelGetUp();
         }

         BodyManager.applyHit(this, this.body, source, amount, this.dead ? 0.0 : 180.0);
         return true;
      }
   }

   public boolean shove(double[] impulse, double[] lookAt) {
      if (this.body != null && this.body.phase != NmBody.Phase.GETUP) {
         this.body.shove(null, impulse, lookAt);
         return true;
      } else {
         return false;
      }
   }

   public void setDeltaMovement(Vec3 velocity) {
      super.setDeltaMovement(Vec3.ZERO);
   }

   public void startSeenByPlayer(ServerPlayer player) {
      super.startSeenByPlayer(player);
      if (this.lastState != null) {
         BodyIO.sendState(this.getId(), this.lastState, player);
      }
   }

   public void receiveState(double[] state) {
      System.arraycopy(state, 0, this.netState, 0, 70);
      if (!this.hasState) {
         System.arraycopy(state, 0, this.curState, 0, 70);
         System.arraycopy(state, 0, this.prevState, 0, 70);
         this.hasState = true;
         this.setBoundingBox(BodyIO.bounds(this.curState));
      }
   }

   private void clientTick() {
      if (this.hasState) {
         System.arraycopy(this.curState, 0, this.prevState, 0, 70);
         System.arraycopy(this.netState, 0, this.curState, 0, 70);
         this.setBoundingBox(BodyIO.bounds(this.curState));
      }
   }

   public boolean hasState() {
      return this.hasState;
   }

   @Override
   public void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut) {
      int o = part * 7;

      for (int i = 0; i < 3; i++) {
         tOut[i] = this.prevState[o + i] + (this.curState[o + i] - this.prevState[o + i]) * tickDelta;
      }

      Quaternionf a = new Quaternionf((float)this.prevState[o + 3], (float)this.prevState[o + 4], (float)this.prevState[o + 5], (float)this.prevState[o + 6]);
      Quaternionf b = new Quaternionf((float)this.curState[o + 3], (float)this.curState[o + 4], (float)this.curState[o + 5], (float)this.curState[o + 6]);
      a.slerp(b, tickDelta, qOut);
   }

   public boolean shouldRenderAtSqrDistance(double distance) {
      return distance < 4096.0 * getViewScale();
   }

   static {
      for (EquipmentSlot slot : EquipmentSlot.values()) {
         EQUIPMENT.put(slot, SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.ITEM_STACK));
      }
   }
}
