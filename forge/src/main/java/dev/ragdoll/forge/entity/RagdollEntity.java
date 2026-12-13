package dev.ragdoll.forge.entity;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyIO;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Dismemberment;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.GravityGun;
import dev.ragdoll.forge.body.Wounds;
import dev.ragdoll.forge.body.CorpseLead;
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

    private static final EntityDataAccessor<Boolean> CORPSE =
            SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.BOOLEAN);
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
    private static final EntityDataAccessor<CompoundTag> LEAD = SynchedEntityData.defineId(RagdollEntity.class, EntityDataSerializers.COMPOUND_TAG);

    public CompoundTag leadData() { return entityData.get(LEAD).copy(); }
    // Transient ownership follows this entity's lifecycle, never a static world cache.
    private final java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.entity.decoration.LeashFenceKnotEntity> leadKnots = new java.util.HashMap<>();
    public net.minecraft.world.entity.decoration.LeashFenceKnotEntity leadKnot() { return leadKnots.values().stream().findFirst().orElse(null); }
    public net.minecraft.world.entity.decoration.LeashFenceKnotEntity leadKnot(net.minecraft.core.BlockPos pos) { return leadKnots.get(pos); }
    public void setLeadKnot(net.minecraft.core.BlockPos pos, net.minecraft.world.entity.decoration.LeashFenceKnotEntity knot) {
        if (knot == null) leadKnots.remove(pos); else leadKnots.put(pos.immutable(), knot);
    }
    public void setLeadData(CompoundTag data) {
        if (!CorpseLead.valid(data)) throw new IllegalArgumentException("Invalid corpse lead");
        entityData.set(LEAD, data.copy());
    }

    @Override public net.minecraft.world.InteractionResult interactAt(net.minecraft.world.entity.player.Player player,
            Vec3 location, net.minecraft.world.InteractionHand hand) {
        var leadResult = CorpseLead.interact(this, player, hand);
        return leadResult.consumesAction() ? leadResult
                : dev.ragdoll.forge.body.CorpseEquipment.interact(this, player, hand);
    }

    @Override public net.minecraft.world.InteractionResult interact(net.minecraft.world.entity.player.Player player,
            net.minecraft.world.InteractionHand hand) {
        var leadResult = CorpseLead.interact(this, player, hand);
        return leadResult.consumesAction() ? leadResult
                : dev.ragdoll.forge.body.CorpseEquipment.interact(this, player, hand);
    }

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
    private int clientSevered;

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
        getPersistentData().putInt(Dismemberment.KEY, b.severedMask());
        dead = isDead;
        entityData.set(CORPSE, isDead);
        entityData.set(BABY, b.size().body < 1);
        lastState = b.renderState();
        double[] h = b.hipsMc();
        setPos(h[0], h[1], h[2]);
        setBoundingBox(BodyIO.bounds(lastState, size(), body.severedMask()));
    }

    public NmBody physicsBody() { return body; }

    public boolean isCorpse() { return entityData.get(CORPSE); }

    private final java.util.EnumSet<EquipmentSlot> transferredLoadout = java.util.EnumSet.noneOf(EquipmentSlot.class);

    /** Copy before vanilla loot; the caller clears host slots only after spawning succeeds. */
    public void captureEquipment(LivingEntity host) {
        getPersistentData().putUUID("RagdollSource",host.getUUID());
        entityData.set(LEFT_HANDED, host.getMainArm() == HumanoidArm.LEFT);
        entityData.set(SKELETON_SKIN, host instanceof AbstractSkeleton);
        entityData.set(PIGLIN_SKIN, HostTypes.piglinModel(host));
        for (var entry : EQUIPMENT.entrySet()) {
            EquipmentSlot slot = entry.getKey();
            ItemStack stack = host.getItemBySlot(slot);
            boolean stowed = stack.isEmpty();
            if (stowed) stack = dev.ragdoll.forge.compat.HundredYearsWar.stowedEquipment(host, slot);
            if (!stack.isEmpty() && (stowed || dev.ragdoll.forge.compat.HundredYearsWar.intrinsicEquipment(host, stack))) {
                transferredLoadout.add(slot);
                if (!EnchantmentHelper.hasVanishingCurse(stack)) {
                    entityData.set(entry.getValue(), dev.ragdoll.forge.compat.HundredYearsWar.copyEquipmentLoot(host, stack));
                }
                continue;
            }
            if (!stack.isEmpty() && !EnchantmentHelper.hasVanishingCurse(stack)) entityData.set(entry.getValue(), stack.copy());
        }
    }

    public void commitEquipmentTransfer(LivingEntity host) {
        for (EquipmentSlot slot : transferredLoadout) dev.ragdoll.forge.compat.HundredYearsWar.clearStowedEquipment(host, slot);
        transferredLoadout.clear();
    }

    public ItemStack equipment(EquipmentSlot slot) { return entityData.get(EQUIPMENT.get(slot)); }

    /** Keep a slot on the corpse until its drop actually joins the world. */
    public boolean dropRemainingEquipment() {
        if (level().isClientSide || !dead) return true;
        if (dev.ragdoll.forge.CorpseEquipmentOptions.SERVER.isLoaded()
                && dev.ragdoll.forge.CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get()
                == dev.ragdoll.forge.CorpseEquipmentOptions.ExpiredEquipment.CLEAR) {
            for (var entry : EQUIPMENT.entrySet()) entityData.set(entry.getValue(), ItemStack.EMPTY);
            return true;
        }
        boolean complete = true;
        for (var entry : EQUIPMENT.entrySet()) {
            ItemStack stack = entityData.get(entry.getValue());
            if (stack.isEmpty()) continue;
            entityData.set(entry.getValue(), ItemStack.EMPTY);
            boolean dropped = false;
            try {
                dropped = dev.ragdoll.forge.body.CorpseEquipment.dropPhysical(this, stack, position(), Vec3.ZERO);
            } finally {
                if (!dropped) entityData.set(entry.getValue(), stack);
            }
            complete &= dropped;
        }
        return complete;
    }

    public HumanoidArm mainArm() { return entityData.get(LEFT_HANDED) ? HumanoidArm.LEFT : HumanoidArm.RIGHT; }

    public boolean skeletonSkin() { return entityData.get(SKELETON_SKIN); }

    @Override
    protected void defineSynchedData() {
        entityData.define(CORPSE, false);
        entityData.define(LEFT_HANDED, false);
        entityData.define(LEAD, new CompoundTag());
        entityData.define(BABY, false);
        entityData.define(SKELETON_SKIN, false);
        entityData.define(PIGLIN_SKIN,false);
        entityData.define(SKIN_TEXTURE,"");
        for (EntityDataAccessor<ItemStack> tracked : EQUIPMENT.values()) entityData.define(tracked, ItemStack.EMPTY);
    }

   protected void readAdditionalSaveData(CompoundTag tag) {
      this.dead = tag.getBoolean("Corpse");
      CompoundTag lead = tag.getCompound("CorpseLead");
      setLeadData(CorpseLead.valid(lead) ? lead : new CompoundTag());
      entityData.set(CORPSE, dead);
      this.corpseAge = Math.max(0, tag.getInt("CorpseAge"));
      entityData.set(BABY, tag.getBoolean("BabyBody"));
      entityData.set(LEFT_HANDED, tag.getBoolean("LeftHanded"));
      entityData.set(SKELETON_SKIN, tag.getBoolean("SkeletonSkin"));
      entityData.set(PIGLIN_SKIN, tag.getBoolean("PiglinSkin"));
      String skin = tag.getString("SkinTexture");
      // Earlier soldier corpses stored the logical skin name without its built-in pack folder.
      for (String family : new String[]{"tacz", "mercenary", "bandits"}) {
          String prefix = "hundred_years_war:textures/entity/" + family + "/";
          if (skin.startsWith(prefix) && !skin.substring(prefix.length()).contains("_default/")) {
              String candidate = prefix + family + "_default/" + skin.substring(prefix.length());
              String asset = "/assets/" + candidate.replace(':', '/');
              if (getClass().getResource(asset) != null) skin = candidate;
              break;
          }
      }
      entityData.set(SKIN_TEXTURE, skin);
      getPersistentData().putInt(Dismemberment.KEY, tag.getInt("Severed"));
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
      tag.put("CorpseLead", leadData());
      tag.putInt("CorpseAge",corpseAge);
      tag.putBoolean("BabyBody", entityData.get(BABY));
      tag.putBoolean("LeftHanded",entityData.get(LEFT_HANDED));
      tag.putBoolean("SkeletonSkin",skeletonSkin());
      tag.putBoolean("PiglinSkin",piglinSkin());
      tag.putString("SkinTexture",entityData.get(SKIN_TEXTURE));
      tag.putInt("Severed", body != null ? body.severedMask() : getPersistentData().getInt(Dismemberment.KEY));
      if (getPersistentData().hasUUID("RagdollSource")) tag.putUUID("Source",getPersistentData().getUUID("RagdollSource"));
      for (var entry : EQUIPMENT.entrySet()) tag.put("Equipment_"+entry.getKey().getName(),entityData.get(entry.getValue()).save(new CompoundTag()));
      double[] state=body!=null?body.saveBodyState():pendingBodyState;
      var values=new net.minecraft.nbt.ListTag();
      if(state!=null) for(double value:state) values.add(net.minecraft.nbt.DoubleTag.valueOf(value));
      tag.put("BodyState",values);
   }
   public boolean shouldBeSaved() {
      return !isRemoved() && (body != null || pendingBodyState != null);
   }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public boolean isPickable() { return !isRemoved() && (level().isClientSide ? hasState : body != null); }
    @Override public boolean canBeHitByProjectile() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy()) CorpseLead.release(this);
        super.remove(reason);
        clearRemovedBody();
    }

    @Override
    public void onRemovedFromWorld() {
        // Stopping tracking can precede the entity manager's final disk save.
        // Preserve a resumable snapshot before releasing native resources.
        if (!level().isClientSide && getRemovalReason() != null && getRemovalReason().shouldDestroy()) CorpseLead.release(this);
        clearRemovedBody();
        super.onRemovedFromWorld();
    }

    private static final int SLEEP_TERRAIN_INTERVAL = 10;
    private int lastTerrainImpact = -6;
    private int lastImpactSoundTick = -10;
    private double prevHipsY = Double.NaN;
    private double prevHipsVy;
    private boolean wasFloating;

    public boolean markImpactSound(int cooldown) {
        if (tickCount - lastImpactSoundTick < cooldown) return false;
        lastImpactSoundTick = tickCount;
        return true;
    }

    private void clearRemovedBody() {
        leadKnots.clear();
        if (body != null && !level().isClientSide) {
            GravityGun.releaseTarget(this);
            if (getRemovalReason() == null || !getRemovalReason().shouldDestroy()) {
                pendingBodyState = body.saveBodyState();
                getPersistentData().putInt(Dismemberment.KEY, body.severedMask());
                restoreAttempted = false;
            }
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
        if (body == null && pendingBodyState == null) {
            discard();
            return;
        }
        if (level() instanceof ServerLevel level && !BodyManager.inSimulationRange(level, this)) {
            if (body != null) suspendSimulation();
            return;
        }
        if (body == null && pendingBodyState != null) {
            // Retry on the next entity load after an unavailable SDK or a failed restore.
            if (!restoreAttempted) {
                restoreAttempted = true;
                restoreSavedBody();
            }
            if (body == null) return;
        }
        if(dead && leadData().isEmpty() && !GravityGun.isHeld(this))corpseAge++;
        if (dead && corpseAge > CORPSE_LIFETIME && dropRemainingEquipment()) discard();
    }

    private void suspendSimulation() {
        pendingBodyState = body.saveBodyState();
        getPersistentData().putInt(Dismemberment.KEY, body.severedMask());
        GravityGun.releaseTarget(this);
        body.destroy();
        body = null;
        lastState = null;
        restoreAttempted = false;
        BodyIO.sendDrop(this);
    }

    public static final class CorpseStep {
        public final RagdollEntity entity;
        final boolean held;
        final boolean release;
        final double[] beforeRelease;
        final double[] hipsBefore;
        final Vec3 headBefore;
        RuntimeException error;

        CorpseStep(RagdollEntity entity, boolean held, boolean release, double[] beforeRelease,
                   double[] hipsBefore, Vec3 headBefore) {
            this.entity = entity;
            this.held = held;
            this.release = release;
            this.beforeRelease = beforeRelease;
            this.hipsBefore = hipsBefore;
            this.headBefore = headBefore;
        }

        public void stepNative() {
            try {
                entity.body.tick();
            } catch (RuntimeException e) {
                error = e;
            }
        }
    }

    /** Prepare a corpse for the parallel native step on the server thread. Returns null when asleep or inactive. */
    public CorpseStep preparePhysics(ServerLevel level) {
        if (isRemoved() || body == null) return null;
        try {
            dev.ragdoll.forge.body.Bleeding.tick(this,body);
            boolean refreshMesh = terrainTimer-- <= 0;
            BodyIO.refreshTerrain(level, body, refreshMesh);
            if (refreshMesh) terrainTimer = body.corpseSleeping() ? SLEEP_TERRAIN_INTERVAL : BodyManager.TERRAIN_INTERVAL;
            double surface = BodyIO.waterSurface(level, body.hipsMc());
            body.setWaterLevel(surface);
            BodyIO.applyWaterCurrent(level, body, surface);
            var movers = BodyManager.corpseMovers(level, this);
            boolean movingBoxNearby = movers.stream().anyMatch(box -> box[6] * box[6] + box[7] * box[7] + box[8] * box[8] > 0.01);
            CorpseLead.tick(this);
            boolean held = GravityGun.update(this, body);
            boolean release = dev.ragdoll.forge.body.CorpseEquipment.hasPendingRelease(this);
            if (body.sleepCorpse(movingBoxNearby) && !release) return null;
            double[] beforeRelease = release ? body.renderState() : null;
            double[] hipsBefore = body.hipsMc();
            body.setMovers(movers);
            var head = body.headCenterMc();
            Vec3 headBefore = new Vec3(head[0], head[1], head[2]);
            return new CorpseStep(this, held, release, beforeRelease, hipsBefore, headBefore);
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Ragdoll {} failed, removing it", getId(), e);
            discard();
            return null;
        }
    }

    /** Apply post-step MC world updates, sounds, and network sync on the server thread. */
    public void finishPhysics(ServerLevel level, CorpseStep step) {
        if (isRemoved() || body == null) return;
        try {
            if (step.error != null) throw step.error;
            if (!body.finite()) { discard(); return; }
            Vec3 before = new Vec3(step.hipsBefore[0], step.hipsBefore[1], step.hipsBefore[2]);
            BodyIO.resolveCorpseMotion(level, this, body, before, step.headBefore);
            double[] hipsAfter = body.hipsMc();
            double vyAfter = (hipsAfter[1] - step.hipsBefore[1]) * 20.0;
            boolean floatingNow = body.floating();
            if (!wasFloating && floatingNow) {
                double entrySpeed = Math.max(1.2, -prevHipsVy);
                dev.ragdoll.forge.body.PhysicsSounds.ragdollSplash(level, new Vec3(hipsAfter[0], hipsAfter[1], hipsAfter[2]), entrySpeed);
            }
            wasFloating = floatingNow;
            if (!step.held && tickCount - lastTerrainImpact >= 6 && BodyManager.corpseTerrainImpact(this, body)) {
                lastTerrainImpact = tickCount;
            }
            if (!step.held && !floatingNow && !Double.isNaN(prevHipsY)
                    && prevHipsVy < -2.2 && (vyAfter - prevHipsVy) >= 1.9 && markImpactSound(8)) {
                dev.ragdoll.forge.body.PhysicsSounds.ragdollImpact(level, this,
                        new Vec3(hipsAfter[0], hipsAfter[1], hipsAfter[2]), new Vec3(0, 1, 0),
                        Math.min(8.0, -prevHipsVy));
            }
            prevHipsY = hipsAfter[1];
            prevHipsVy = vyAfter;
            if (!dead && !step.held) {
                if (!floatingNow && body.shouldGetUp(1.0f)) body.startGetUp();
                if (body.getUpDone()) body.finishGetUpAndBalance();
            }
            lastState = body.renderState();
            setPos(hipsAfter[0], hipsAfter[1], hipsAfter[2]);
            setBoundingBox(BodyIO.bounds(lastState, size(), body.severedMask()));
            if (step.release) dev.ragdoll.forge.body.CorpseEquipment.tickHandRelease(this, step.beforeRelease, lastState);
            BodyIO.sendState(this, lastState);
        } catch (RuntimeException e) {
            RagdollForge.LOG.error("Ragdoll {} failed, removing it", getId(), e);
            discard();
        }
    }

    /** Stepped alongside the live hosts, after resolving all their pairs. */
    public void tickPhysics(ServerLevel level) {
        CorpseStep step = preparePhysics(level);
        if (step == null) return;
        step.stepNative();
        finishPhysics(level, step);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || body == null || isInvulnerableTo(source)) return false;
        if (source.getDirectEntity() instanceof AbstractArrow) return false; // handled at impact
        if (!Tacz.isBullet(source.getDirectEntity())) body.cancelGetUp();   // bullets: with this tick's others
        BodyManager.applyHit(this, body, source, amount, dead ? 0 : 180);
        if (level() instanceof ServerLevel sl && !Tacz.isBullet(source.getDirectEntity())) {
            dev.ragdoll.forge.body.PhysicsSounds.ragdollHit(sl, this, source, amount);
        }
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
        if (lastState != null) BodyIO.sendState(this, lastState, player);
    }

    // ------------------------------------------------------------------ client side

    public void receiveState(double[] state, int severed) {
        clientSevered = severed;
        System.arraycopy(state, 0, netState, 0, STATE_FLOATS);
        if (!hasState) {
            System.arraycopy(state, 0, curState, 0, STATE_FLOATS);
            System.arraycopy(state, 0, prevState, 0, STATE_FLOATS);
            hasState = true;
            setBoundingBox(BodyIO.bounds(curState, size(), clientSevered));
        }
    }

    public void clearClientState() {
        hasState = false;
    }

    private void clientTick() {
        if (!hasState) return;
        System.arraycopy(curState, 0, prevState, 0, STATE_FLOATS);
        System.arraycopy(netState, 0, curState, 0, STATE_FLOATS);
        setBoundingBox(BodyIO.bounds(curState, size(), clientSevered));
    }

    public boolean hasState() {
        return hasState;
    }

    @Override
    public BipedSize size() {
        return HostTypes.vanillaSize(HostTypes.appearanceType(this), entityData.get(BABY));
    }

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
    public net.minecraft.resources.ResourceLocation skinTexture() {String value=entityData.get(SKIN_TEXTURE);return value==null || value.isBlank()?null:net.minecraft.resources.ResourceLocation.tryParse(value);}
   public void setBloodEquipment(EquipmentSlot slot,ItemStack stack) {
      if(EQUIPMENT.containsKey(slot))this.entityData.set(EQUIPMENT.get(slot),stack);
   }

   private void restoreSavedBody() {
      double[] saved=pendingBodyState;
      if(saved==null || !(level() instanceof ServerLevel)) return;
      NmBody restored=null;
      try {
         NmSystem system=BodyManager.nm();
         if(system==null) return;
         double[] feet={getX(),getY()-0.75*size().body,getZ()};
         restored=NmBody.takeOver(system,feet,getYRot(),0,0,0,new double[3],BodyIO.collectTerrain(level(),feet),size());
          restored.restoreBodyState(getPersistentData().getInt(Dismemberment.KEY), saved);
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
}
