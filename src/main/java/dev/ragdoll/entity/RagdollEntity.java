package dev.ragdoll.entity;

import dev.ragdoll.RagdollMod;
import dev.ragdoll.body.BodyIO;
import dev.ragdoll.body.BodyManager;
import dev.ragdoll.mixin.PersistentProjectileAccessor;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import dev.ragdoll.pose.PoseBuffer;
import dev.ragdoll.physics.BipedSize;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.EntitySpawnS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Quaternionf;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * A Delirium body without a mob brain: a corpse (a host that died) or a test dummy (/ragdoll)
 * that stands, staggers when hit or shoved, falls, and gets back up with the get-up clip.
 */
public class RagdollEntity extends Entity implements PoseSource {
    public static final int CORPSE_LIFETIME = 20 * 60;
    public static final int STATE_FLOATS = PoseBuffer.LENGTH;

    private static final TrackedData<Boolean> LEFT_HANDED =
            DataTracker.registerData(RagdollEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final Map<EquipmentSlot, TrackedData<ItemStack>> EQUIPMENT = new EnumMap<>(EquipmentSlot.class);

    static {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            EQUIPMENT.put(slot, DataTracker.registerData(RagdollEntity.class, TrackedDataHandlerRegistry.ITEM_STACK));
        }
    }

    private static final TrackedData<Boolean> BABY = DataTracker.registerData(RagdollEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    // ---- server ----
    private NmBody body;
    private boolean dead;
    private int terrainTimer;
    private double[] lastState;

    // ---- client ----
    private PoseBuffer clientPose;

    public RagdollEntity(EntityType<? extends RagdollEntity> type, World world) {
        super(type, world);
        this.noClip = true;
    }

    /** A standing test dummy; false when Delirium isn't available. */
    public boolean initDummy(double x, double y, double z, float yaw) {
        NmSystem nm = BodyManager.nm();
        if (nm == null) return false;
        double[] feet = {x, y, z};
        NmBody dummy = NmBody.takeOver(nm, feet, yaw, 0, 0, 0, new double[]{0, 0, 0}, BodyIO.collectTerrain(getWorld(), feet));
        dummy.shove(null, new double[]{0, 0, 0}, null);   // stand: the balance task
        initFromBody(dummy, false);
        return true;
    }

    /** Takes over the body of a host that just died. */
    public void initFromBody(NmBody b, boolean isDead) {
        body = b;
        dead = isDead;
        dataTracker.set(BABY, b.size() == BipedSize.BABY);
        lastState = b.renderState();
        double[] h = b.hipsMc();
        setPosition(h[0], h[1], h[2]);
        setBoundingBox(BodyIO.bounds(lastState, size()));
    }

    public NmBody physicsBody() { return body; }

    /** Called after vanilla drops and clears the slots that produced item entities. */
    public void captureEquipment(LivingEntity host) {
        dataTracker.set(LEFT_HANDED, host.getMainArm() == Arm.LEFT);
        for (var entry : EQUIPMENT.entrySet()) {
            ItemStack stack = host.getEquippedStack(entry.getKey());
            if (!stack.isEmpty() && !EnchantmentHelper.hasVanishingCurse(stack)) {
                dataTracker.set(entry.getValue(), stack.copy());
            }
        }
    }

    public ItemStack equipment(EquipmentSlot slot) { return dataTracker.get(EQUIPMENT.get(slot)); }

    public Arm mainArm() { return dataTracker.get(LEFT_HANDED) ? Arm.LEFT : Arm.RIGHT; }

    @Override
    protected void initDataTracker() {
        dataTracker.startTracking(LEFT_HANDED, false);
        dataTracker.startTracking(BABY, false);
        for (TrackedData<ItemStack> tracked : EQUIPMENT.values()) dataTracker.startTracking(tracked, ItemStack.EMPTY);
    }
    @Override protected void readCustomDataFromNbt(NbtCompound nbt) {}
    @Override protected void writeCustomDataToNbt(NbtCompound nbt) {}
    @Override public boolean shouldSave() { return false; }
    @Override public Packet<ClientPlayPacketListener> createSpawnPacket() { return new EntitySpawnS2CPacket(this); }
    @Override public boolean canHit() { return !this.isRemoved(); }
    @Override public boolean canBeHitByProjectile() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isCollidable() { return false; }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (body != null && !getWorld().isClient) {
            body.destroy();
            body = null;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) {
            clientTick();
            return;
        }
        if (body == null || (dead && this.age > CORPSE_LIFETIME)) discard();
    }

    /** Stepped alongside the live hosts, after resolving all their pairs. */
    public void tickPhysics(ServerWorld world) {
        if (isRemoved() || body == null) return;
        try {
            handleArrows();
            boolean refreshMesh = terrainTimer-- <= 0;
            BodyIO.refreshTerrain(getWorld(), body, refreshMesh);
            if (refreshMesh) terrainTimer = BodyManager.TERRAIN_INTERVAL;
            body.setMovers(BodyManager.playerBoxes(world, getBoundingBox().expand(1.5)));
            body.tick();
            if (!body.finite()) { discard(); return; }
            if (!dead) {
                if (body.shouldGetUp(1.0f)) body.startGetUp();
                if (body.getUpDone()) body.finishGetUpAndBalance();
            }
            lastState = body.renderState();
            double[] h = body.hipsMc();
            setPosition(h[0], h[1], h[2]);
            setBoundingBox(BodyIO.bounds(lastState, size()));
            BodyIO.sendState(getId(), lastState, PlayerLookup.tracking(this));
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Ragdoll {} failed, removing it", getId(), e);
            discard();
        }
    }

    private void handleArrows() {
        Box area = getBoundingBox().expand(4.0);
        for (PersistentProjectileEntity arrow : getWorld().getEntitiesByClass(PersistentProjectileEntity.class, area, Entity::isAlive)) {
            if (((PersistentProjectileAccessor) arrow).activeragdoll$isInGround()) continue;
            Vec3d v = arrow.getVelocity();
            if (v.lengthSquared() < 0.01) continue;
            // the arrow's path this tick against the drawn body boxes
            if (dev.ragdoll.body.Wounds.entry(lastState, new double[]{arrow.getX(), arrow.getY(), arrow.getZ()},
                    new double[]{v.x, v.y, v.z}, v.length() + 0.3, size()) == null) continue;
            body.cancelGetUp();
            BodyManager.projectileHit(this, body, arrow, dead ? 0 : 150);
            getWorld().playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.ENTITY_ARROW_HIT, SoundCategory.NEUTRAL, 1.0f, 1.1f);
            arrow.discard();
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (getWorld().isClient || body == null || isInvulnerableTo(source)) return false;
        if (source.getSource() instanceof PersistentProjectileEntity) return false; // handleArrows
        body.cancelGetUp();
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
    public void setVelocity(Vec3d velocity) {
        super.setVelocity(Vec3d.ZERO);
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        if (lastState != null) BodyIO.sendState(getId(), lastState, List.of(player));
    }

    // ------------------------------------------------------------------ client side

    public void receiveState(double[] state) {
        if (clientPose == null) {
            clientPose = new PoseBuffer(state);
            updateClientBounds();
        } else clientPose.receive(state);
    }

    private void clientTick() {
        if (clientPose == null) return;
        clientPose.advance();
        updateClientBounds();
    }

    private void updateClientBounds() {
        setBoundingBox(BodyIO.bounds(clientPose.current(), size()));
    }

    public boolean hasState() {
        return clientPose != null;
    }

    @Override
    public BipedSize size() { return dataTracker.get(BABY) ? BipedSize.BABY : BipedSize.ADULT; }

    @Override
    public void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut) {
        clientPose.lerpPart(part, tickDelta, tOut, qOut);
    }

    @Override
    public boolean shouldRender(double distance) {
        return distance < 64 * 64 * getRenderDistanceMultiplier();
    }
}
