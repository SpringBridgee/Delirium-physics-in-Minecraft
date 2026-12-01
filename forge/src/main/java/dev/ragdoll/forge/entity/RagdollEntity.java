package dev.ragdoll.forge.entity;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyIO;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Wounds;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import org.joml.Quaternionf;

import java.util.EnumMap;
import java.util.Map;

/**
 * A Delirium body without a mob brain: a corpse (a host that died) or a test dummy (/ragdoll)
 * that stands, staggers when hit or shoved, falls, and gets back up with the get-up clip.
 */
public class RagdollEntity extends Entity implements PoseSource {
    public static final int CORPSE_LIFETIME = 20 * 60;
    public static final int STATE_FLOATS = Skeleton.PARTS * 7;

    private static final EntityDataAccessor<Boolean> LEFT_HANDED =
            SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
    /** Drawn with the skeleton's skin and thin limbs (the host was a skeleton). */
    private static final EntityDataAccessor<Boolean> SKELETON_SKIN =
            SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> PIGLIN_SKIN = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> SKIN_TEXTURE = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.STRING);
    private static final Map<EquipmentSlot, EntityDataAccessor<ItemStack>> EQUIPMENT = new EnumMap<>(EquipmentSlot.class);

    static {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            EQUIPMENT.put(slot, SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.ITEM_STACK));
        }
    }

    private static final EntityDataAccessor<Boolean> BABY = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);

    // ---- server ----
    private NmBody body;
    private double[] pendingBodyState;
    private boolean restoreAttempted;
    private int corpseAge;
    private boolean dead;
    private int terrainTimer;
    private double[] lastState;

    // ---- client ----
    private final double[] netState = new double[STATE_FLOATS];
    private final double[] curState = new double[STATE_FLOATS];
    private final double[] prevState = new double[STATE_FLOATS];
    private boolean hasState;

    public RagdollEntity(EntityType<? extends RagdollEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** A standing test dummy; false when Delirium isn't available. */
    public boolean initDummy(double x, double y, double z, float yaw) {
        NmSystem nm = BodyManager.nm();
        if (nm == null) return false;
        double[] feet = {x, y, z};
        NmBody dummy = NmBody.takeOver(nm, feet, yaw, 0, 0, 0, new double[]{0, 0, 0}, BodyIO.collectTerrain(level(), feet));
        dummy.shove(null, new double[]{0, 0, 0}, null);   // stand: the balance task
        initFromBody(dummy, false);
        return true;
    }

    /** Takes over the body of a host that just died. */
    public void initFromBody(NmBody b, boolean isDead) {
        body = b;
        getPersistentData().putInt("ActiveRagdollSevered",b.severedMask());
        dead = isDead;
        entityData.set(BABY, b.size() == BipedSize.BABY);
        lastState = b.renderState();
        double[] h = b.hipsMc();
        setPos(h[0], h[1], h[2]);
        setBoundingBox(BodyIO.bounds(lastState, size()));
    }

    public NmBody physicsBody() { return body; }

    public boolean isCorpse() { return dead; }

    /** Called after vanilla drops and clears the slots that produced item entities. */
    public void captureEquipment(LivingEntity host) {
        getPersistentData().putUUID("RagdollSource",host.getUUID());
        entityData.set(LEFT_HANDED, host.getMainArm() == HumanoidArm.LEFT);
        entityData.set(SKELETON_SKIN, host instanceof AbstractSkeleton);
        entityData.set(PIGLIN_SKIN,host instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin);
        for (var entry : EQUIPMENT.entrySet()) {
            ItemStack stack = host.getItemBySlot(entry.getKey());
            if (!stack.isEmpty() && !EnchantmentHelper.hasVanishingCurse(stack)) {
                entityData.set(entry.getValue(), stack.copy());
            }
        }
    }

    public ItemStack equipment(EquipmentSlot slot) { return entityData.get(EQUIPMENT.get(slot)); }

    public HumanoidArm mainArm() { return entityData.get(LEFT_HANDED) ? HumanoidArm.LEFT : HumanoidArm.RIGHT; }

    public boolean skeletonSkin() { return entityData.get(SKELETON_SKIN); }

    @Override
    protected void defineSynchedData() {
        entityData.define(LEFT_HANDED, false);
        entityData.define(BABY, false);
        entityData.define(SKELETON_SKIN, false);
        entityData.define(PIGLIN_SKIN,false);
        entityData.define(SKIN_TEXTURE,"");
        for (EntityDataAccessor<ItemStack> tracked : EQUIPMENT.values()) entityData.define(tracked, ItemStack.EMPTY);
    }

   protected void readAdditionalSaveData(CompoundTag tag) {
      this.dead = tag.getBoolean("Corpse");
      this.corpseAge = Math.max(0, tag.getInt("CorpseAge"));
      entityData.set(BABY, tag.getBoolean("BabyBody"));
      entityData.set(LEFT_HANDED, tag.getBoolean("LeftHanded"));
      entityData.set(SKELETON_SKIN, tag.getBoolean("SkeletonSkin"));
      entityData.set(PIGLIN_SKIN, tag.getBoolean("PiglinSkin"));
      entityData.set(SKIN_TEXTURE, tag.getString("SkinTexture"));
      getPersistentData().putInt("ActiveRagdollSevered", tag.getInt("Severed"));
      if (tag.hasUUID("Source")) getPersistentData().putUUID("RagdollSource", tag.getUUID("Source"));
      for (var entry : EQUIPMENT.entrySet())
         entityData.set(entry.getValue(), ItemStack.of(tag.getCompound("Equipment_" + entry.getKey().getName())));
      var values = tag.getList("BodyState", net.minecraft.nbt.Tag.TAG_DOUBLE);
      pendingBodyState = values.isEmpty() ? null : new double[values.size()];
      restoreAttempted = false;
      for (int i=0;i<values.size();i++) pendingBodyState[i]=values.getDouble(i);
   }
   protected void addAdditionalSaveData(CompoundTag tag) {
      tag.putInt("BodyStateVersion", 1);
      tag.putBoolean("Corpse",dead);
      tag.putInt("CorpseAge",corpseAge);
      tag.putBoolean("BabyBody",size()==dev.ragdoll.physics.BipedSize.BABY);
      tag.putBoolean("LeftHanded",entityData.get(LEFT_HANDED));
      tag.putBoolean("SkeletonSkin",skeletonSkin());
      tag.putBoolean("PiglinSkin",piglinSkin());
      tag.putString("SkinTexture",entityData.get(SKIN_TEXTURE));
      tag.putInt("Severed",body!=null?body.severedMask():getPersistentData().getInt("ActiveRagdollSevered"));
      if (getPersistentData().hasUUID("RagdollSource")) tag.putUUID("Source",getPersistentData().getUUID("RagdollSource"));
      for (var entry : EQUIPMENT.entrySet()) tag.put("Equipment_"+entry.getKey().getName(),entityData.get(entry.getValue()).save(new CompoundTag()));
      double[] state=body!=null?body.saveBodyState():pendingBodyState;
      var values=new net.minecraft.nbt.ListTag();
      if(state!=null) for(double value:state) values.add(net.minecraft.nbt.DoubleTag.valueOf(value));
      tag.put("BodyState",values);
   }
   public boolean shouldBeSaved() {
      return dead && !isRemoved() && (body!=null || pendingBodyState!=null);
   }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public boolean isPickable() { return !this.isRemoved(); }
    @Override public boolean canBeHitByProjectile() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (body != null && !level().isClientSide) {
            body.destroy();
            body = null;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        if (body == null && pendingBodyState != null) {
            if (!restoreAttempted) {
                restoreAttempted = true;
                restoreSavedBody();
            }
            if (body == null) return;
        }
        if(dead)corpseAge++;
        if (body == null || (dead && corpseAge > CORPSE_LIFETIME)) discard();
    }

    /** Stepped alongside the live hosts, after resolving all their pairs. */
    public void tickPhysics(ServerLevel level) {
        if (isRemoved() || body == null) return;
        try {
            dev.ragdoll.forge.body.Bleeding.tick(this,body);
            boolean refreshMesh = terrainTimer-- <= 0;
            BodyIO.refreshTerrain(level, body, refreshMesh);
            if (refreshMesh) terrainTimer = BodyManager.TERRAIN_INTERVAL;
            body.setMovers(BodyManager.playerBoxes(level, getBoundingBox().inflate(1.5)));
            body.tick();
            if (!body.finite()) { discard(); return; }
            if (!dead) {
                if (body.shouldGetUp(1.0f)) body.startGetUp();
                if (body.getUpDone()) body.finishGetUpAndBalance();
            }
            lastState = body.renderState();
            double[] h = body.hipsMc();
            setPos(h[0], h[1], h[2]);
            setBoundingBox(BodyIO.bounds(lastState, size()));
            BodyIO.sendState(this, lastState);
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Ragdoll {} failed, removing it", getId(), e);
            discard();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || body == null || isInvulnerableTo(source)) return false;
        if (source.getDirectEntity() instanceof AbstractArrow) return false; // handled at impact
        if (!Tacz.isBullet(source.getDirectEntity())) body.cancelGetUp();   // bullets: with this tick's others
        BodyManager.applyHit(this, body, source, amount, dead ? 0 : 180);
        return true;
    }

    /** Debug shove; returns true if applied. */
    public boolean shove(double[] impulse, double[] lookAt) {
        if (body == null || body.phase == NmBody.Phase.GETUP) return false;
        body.shove(null, impulse, lookAt);
        return true;
    }

    @Override
    public void setDeltaMovement(Vec3 velocity) {
        super.setDeltaMovement(Vec3.ZERO);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (lastState != null) BodyIO.sendState(getId(), lastState, player);
    }

    // ------------------------------------------------------------------ client side

    public void receiveState(double[] state) {
        System.arraycopy(state, 0, netState, 0, STATE_FLOATS);
        if (!hasState) {
            System.arraycopy(state, 0, curState, 0, STATE_FLOATS);
            System.arraycopy(state, 0, prevState, 0, STATE_FLOATS);
            hasState = true;
            setBoundingBox(BodyIO.bounds(curState, size()));
        }
    }

    private void clientTick() {
        if (!hasState) return;
        System.arraycopy(curState, 0, prevState, 0, STATE_FLOATS);
        System.arraycopy(netState, 0, curState, 0, STATE_FLOATS);
        setBoundingBox(BodyIO.bounds(curState, size()));
    }

    public boolean hasState() {
        return hasState;
    }

    @Override
    public BipedSize size() { return entityData.get(BABY) ? BipedSize.BABY : BipedSize.ADULT; }

    @Override
    public void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut) {
        int o = part * 7;
        for (int i = 0; i < 3; i++) tOut[i] = prevState[o + i] + (curState[o + i] - prevState[o + i]) * tickDelta;
        Quaternionf a = new Quaternionf((float) prevState[o + 3], (float) prevState[o + 4], (float) prevState[o + 5], (float) prevState[o + 6]);
        Quaternionf b = new Quaternionf((float) curState[o + 3], (float) curState[o + 4], (float) curState[o + 5], (float) curState[o + 6]);
        a.slerp(b, tickDelta, qOut);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 64 * 64 * getViewScale();
    }
    public boolean piglinSkin() { return entityData.get(PIGLIN_SKIN); }
    public void captureSkinTexture(net.minecraft.resources.ResourceLocation texture) { entityData.set(SKIN_TEXTURE,texture==null?"":texture.toString()); }
    public net.minecraft.resources.ResourceLocation skinTexture() { String skin=entityData.get(SKIN_TEXTURE); return skin.isBlank()?null:net.minecraft.resources.ResourceLocation.tryParse(skin); }
   private void restoreSavedBody() {
      double[] saved=pendingBodyState;
      if(saved==null || !(level() instanceof ServerLevel)) return;
      NmBody restored=null;
      try {
         NmSystem system=BodyManager.nm();
         if(system==null) return;
         double[] feet={getX(),getY()-0.75*size().body,getZ()};
         restored=NmBody.takeOver(system,feet,getYRot(),0,0,0,new double[3],BodyIO.collectTerrain(level(),feet),size());
         restored.restoreBodyState(getPersistentData().getInt("ActiveRagdollSevered"),saved);
         if(dead) restored.die();
         initFromBody(restored,dead);
         pendingBodyState = null;
      } catch(RuntimeException | LinkageError ex) {
         if(restored!=null) restored.destroy();
         body = null;
         lastState = null;
         RagdollForge.LOG.error("Could not restore saved ragdoll {}",getUUID(),ex);
      }
   }
   public void setBloodEquipment(EquipmentSlot slot,ItemStack stack) {
      if(EQUIPMENT.containsKey(slot))this.entityData.set(EQUIPMENT.get(slot),stack);
   }
}
