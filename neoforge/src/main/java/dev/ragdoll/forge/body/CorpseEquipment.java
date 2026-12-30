package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Server-owned, one-slot-at-a-time transfer; no random replacement stacks or client authority. */
public final class CorpseEquipment {
    private CorpseEquipment() {}
    private static final String PENDING_HANDS = "RagdollPendingHandRelease";
    private static final String RELEASE_TICKS = "RagdollHandReleaseTicks";
    // Only populated during synchronous item insertion on the server thread. A NeoForge listener
    // may kill the owner before addFreshEntity reports whether it accepted the item.
    private static final java.util.Map<Mob, RagdollEntity> RELEASING = new java.util.IdentityHashMap<>();
    static final int RELEASE_DELAY = 3;
    private static final EquipmentSlot[] ORDER = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public static InteractionResult interact(RagdollEntity corpse, Player player, InteractionHand hand) {
        // Reserve leads for corpse tethering and ignore the second-hand fallback packet.
        if (!corpse.isCorpse() || player.isSpectator() || hand != InteractionHand.MAIN_HAND
                || player.getItemInHand(hand).is(Items.LEAD)) return InteractionResult.PASS;
        if (corpse.level().isClientSide) return InteractionResult.SUCCESS;
        if (corpse.physicsBody() == null || corpse.isRemoved() || !player.isAlive()) return InteractionResult.PASS;
        var eye = player.getEyePosition();
        var end = eye.add(player.getLookAngle().scale(player.entityInteractionRange()));
        end = corpse.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        var hit = Wounds.entry(corpse.physicsBody().renderState(), eye, end, corpse.size());
        if (hit == null) return InteractionResult.PASS;
        var slot = slot(hit.part(), corpse.mainArm());
        if (corpse.equipment(slot).isEmpty()) {
            slot = null;
            for (var candidate : ORDER) if (!corpse.equipment(candidate).isEmpty()) {slot = candidate; break;}
        }
        if (slot == null) return InteractionResult.CONSUME;
        var stack = corpse.equipment(slot).copy();
        var taken = stack.copy();
        corpse.setBloodEquipment(slot, ItemStack.EMPTY);
        var inventory = player.getInventory();
        // Explicit occupied/free slots avoid creative Inventory.add silently deleting overflow.
        while (!stack.isEmpty()) {
            int index = inventory.getSlotWithRemainingSpace(stack);
            if (index < 0) index = inventory.getFreeSlot();
            if (index < 0) break;
            int room = Math.min(stack.getMaxStackSize(), inventory.getMaxStackSize()) - inventory.getItem(index).getCount();
            if (room <= 0) break;
            inventory.add(index, stack.split(room));
        }
        if (!stack.isEmpty() && player.drop(stack, false) == null) {
            // A cancelled toss keeps the unclaimed remainder on the corpse.
            corpse.setBloodEquipment(slot, stack);
        } else if (corpse.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            PhysicsSounds.corpseLoot(sl, player, slot, taken);
        }
        return InteractionResult.CONSUME;
    }

    /** Called once after successful corpse insertion, before the host's slots are cleared. */
    public static void releaseOnDeath(RagdollEntity corpse) {
        if (corpse.level().isClientSide || !corpse.isCorpse() || corpse.physicsBody() == null
                || corpse.getPersistentData().getBoolean("RagdollHandsRolled")) return;
        corpse.getPersistentData().putBoolean("RagdollHandsRolled", true);
        double chance = dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.get();
        int hands = 0;
        if (!corpse.equipment(EquipmentSlot.MAINHAND).isEmpty() && corpse.level().random.nextDouble() < chance) hands |= 1;
        if (!corpse.equipment(EquipmentSlot.OFFHAND).isEmpty() && corpse.level().random.nextDouble() < chance) hands |= 2;
        if (hands == 0) return;
        corpse.getPersistentData().putInt(PENDING_HANDS, hands);
        corpse.getPersistentData().putInt(RELEASE_TICKS, RELEASE_DELAY);
    }

    public static boolean hasPendingRelease(RagdollEntity corpse) {
        return corpse.getPersistentData().getInt(PENDING_HANDS) != 0;
    }

    static void handoffDuringRelease(Mob owner, RagdollEntity corpse) {
        RELEASING.replace(owner, corpse);
    }

    static boolean releasing(Mob owner) {
        return RELEASING.containsKey(owner);
    }

    public static void tickHandRelease(RagdollEntity corpse, double[] before, double[] after) {
        var data = corpse.getPersistentData();
        int hands = data.getInt(PENDING_HANDS);
        if (hands == 0) return;
        int ticks = data.getInt(RELEASE_TICKS);
        if (ticks > 1) {
            data.putInt(RELEASE_TICKS, ticks - 1);
            return;
        }
        data.remove(PENDING_HANDS);
        data.remove(RELEASE_TICKS);
        if ((hands & 1) != 0) release(corpse, EquipmentSlot.MAINHAND, before, after);
        if ((hands & 2) != 0) release(corpse, EquipmentSlot.OFFHAND, before, after);
    }

    private static void release(RagdollEntity corpse, EquipmentSlot slot, double[] before, double[] after) {
        boolean left = (slot == EquipmentSlot.MAINHAND) == (corpse.mainArm() == HumanoidArm.LEFT);
        int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
        ItemStack held = corpse.equipment(slot);
        if (held.isEmpty()) return;
        double scale = corpse.size().part(part);
        Vec3 at = grip(after, part, left, scale);
        Vec3 velocity = at.subtract(grip(before, part, left, scale));
        Quaternionf qBefore = heldOrientation(before, part, left, held);
        Quaternionf qAfter = heldOrientation(after, part, left, held);
        Vector3f spin = angularVelocity(qBefore, qAfter, 0.05f);
        corpse.setBloodEquipment(slot, ItemStack.EMPTY);
        boolean transferred = false;
        try {
            transferred = dropPhysical(corpse, held, at, releaseVelocity(velocity), left, (float) scale, qAfter, spin);
        } finally {
            if (!transferred) corpse.setBloodEquipment(slot, held);
        }
    }

    static void releaseMobHand(Mob mob, NmBody body, InteractionHand hand, boolean left, HumanoidGun.Release release) {
        if (releasing(mob)) return;
        EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        ItemStack visible = mob.getItemInHand(hand);
        ItemStack held = visible.isEmpty() ? HundredYearsWar.stowedEquipment(mob, slot) : visible;
        if (held.isEmpty()) return;
        boolean intrinsic = visible.isEmpty() || HundredYearsWar.intrinsicEquipment(mob, held);
        ItemStack stowed = intrinsic ? HundredYearsWar.stowedEquipment(mob, slot).copy() : ItemStack.EMPTY;
        ItemStack loot = intrinsic ? HundredYearsWar.copyEquipmentLoot(mob, held) : held;
        if (mob.isUsingItem() && mob.getUsedItemHand() == hand) mob.stopUsingItem();
        // Detach both ownership records before spawn callbacks can re-enter injury or death handling.
        boolean droppedDefault = mob.getPersistentData().getBoolean("RagdollDroppedDefaultWeapon");
        if (intrinsic) {
            HundredYearsWar.clearStowedEquipment(mob, slot);
            if (slot == EquipmentSlot.MAINHAND) mob.getPersistentData().putBoolean("RagdollDroppedDefaultWeapon", true);
        }
        mob.setItemInHand(hand, ItemStack.EMPTY);
        int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
        boolean transferred = false;
        RELEASING.put(mob, null);
        try {
            Vec3 at;
            Quaternionf orientation;
            Vec3 velocity = HostEnvironment.vector(body.motionMc()).scale(.05);
            if (release != null) {
                at = release.grip();
                orientation = release.orientation();
                velocity = velocity.add(release.impulse());
            } else {
                double[] pose = body.renderState();
                at = grip(pose, part, left, body.size().part(part));
                orientation = heldOrientation(pose, part, left, held);
            }
            transferred = dropPhysical(mob, loot, at, releaseVelocity(velocity), left, (float) body.size().part(part),
                    orientation, release == null ? new Vector3f() : release.spin());
        } finally {
            RagdollEntity corpse = RELEASING.remove(mob);
            if (!transferred && corpse != null) {
                // The dead owner has already handed over its other slots and will soon be removed.
                if (!EnchantmentHelper.has(held, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) corpse.setBloodEquipment(slot, loot.copy());
            } else if (!transferred) {
                if (intrinsic) {
                    HundredYearsWar.setStowedEquipment(mob, slot, stowed);
                    mob.getPersistentData().putBoolean("RagdollDroppedDefaultWeapon", droppedDefault);
                }
                mob.setItemInHand(hand, visible);
            }
        }
    }

    static Quaternionf heldOrientation(double[] pose, int part, Quaternionf itemRot, Quaternionf canonical) {
        int o = part * 7;
        Quaternionf qPart = new Quaternionf((float) pose[o + 3], (float) pose[o + 4], (float) pose[o + 5], (float) pose[o + 6]);
        // Matches EquipmentRenderer.placePart + placeHeldItem rotation chain.
        Quaternionf hand = new Quaternionf(qPart)
                .rotateZ((float) Math.PI)
                .rotateX((float) (-Math.PI / 2))
                .rotateY((float) Math.PI);
        return hand.mul(itemRot).mul(new Quaternionf(canonical).conjugate()).normalize();
    }

    static Quaternionf heldOrientation(double[] pose, int part, boolean left, ItemStack stack) {
        int o = part * 7;
        Quaternionf qPart = new Quaternionf((float) pose[o + 3], (float) pose[o + 4], (float) pose[o + 5], (float) pose[o + 6]);
        Quaternionf hand = new Quaternionf(qPart)
                .rotateZ((float) Math.PI)
                .rotateX((float) (-Math.PI / 2))
                .rotateY((float) Math.PI);
        if (ItemPhysics.isTaczGun(stack)) {
            return hand.rotateX((float) (-Math.PI / 2)).normalize();
        }
        int sign = left ? -1 : 1;
        Quaternionf itemRot = new Quaternionf();
        if (stack.getItem() instanceof SwordItem || stack.getItem() instanceof TieredItem
                || stack.getItem() instanceof FishingRodItem) {
            itemRot.rotationXYZ(0, -90 * Mth.DEG_TO_RAD, 55 * Mth.DEG_TO_RAD);
        } else if (stack.getItem() instanceof BowItem) {
            itemRot.rotationXYZ(-80 * Mth.DEG_TO_RAD, (left ? 280 : 260) * Mth.DEG_TO_RAD, -40 * Mth.DEG_TO_RAD);
        } else if (stack.getItem() instanceof CrossbowItem) {
            itemRot.rotationXYZ(-90 * Mth.DEG_TO_RAD, 0, (left ? -30 : -60) * Mth.DEG_TO_RAD);
        } else if (stack.getItem() instanceof ShieldItem) {
            itemRot.rotationXYZ(0, sign * 90 * Mth.DEG_TO_RAD, 0);
        } else if (stack.getItem() instanceof TridentItem) {
            itemRot.rotationXYZ(0, sign * 60 * Mth.DEG_TO_RAD, 0);
        } else if (stack.getItem() instanceof BlockItem) {
            itemRot.rotationXYZ(75 * Mth.DEG_TO_RAD, sign * 45 * Mth.DEG_TO_RAD, 0);
        }
        return heldOrientation(pose, part, itemRot, canonicalOrientation(stack));
    }

    public static Quaternionf canonicalOrientation(ItemStack stack) {
        if (ItemPhysics.isTaczGun(stack)) {
            return new Quaternionf().rotationX((float) (Math.PI / 2));
        }
        if (stack.getItem() instanceof SwordItem || stack.getItem() instanceof TieredItem
                || stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem
                || stack.getItem() instanceof FishingRodItem) {
            return new Quaternionf().rotationZ((float) (Math.PI / 4));
        }
        return new Quaternionf();
    }

    static Vector3f angularVelocity(Quaternionf before, Quaternionf after, float dt) {
        if (dt <= 1e-5f) return new Vector3f();
        Quaternionf dq = new Quaternionf(after).mul(new Quaternionf(before).conjugate()).normalize();
        if (dq.w < 0) dq.set(-dq.x, -dq.y, -dq.z, -dq.w);
        AxisAngle4f aa = new AxisAngle4f().set(dq);
        float speed = Math.min(12.0f, aa.angle / dt);
        return speed < 1e-4f ? new Vector3f() : new Vector3f(aa.x * speed, aa.y * speed, aa.z * speed);
    }

    static Vec3 grip(double[] pose, int part, boolean left, double scale) {
        return HostEnvironment.vector(Bleeding.world(pose, part,
                new double[]{(left ? -6 : 6) * scale / 16, -12 * scale / 16, -2 * scale / 16}));
    }

    public static boolean dropPhysical(net.minecraft.world.entity.Entity owner, ItemStack held, Vec3 at, Vec3 velocity) {
        return dropPhysical(owner, held, at, velocity, false, 1, null, null);
    }

    private static boolean dropPhysical(net.minecraft.world.entity.Entity owner, ItemStack held, Vec3 at, Vec3 velocity,
                                        boolean left, float scale, Quaternionf orientation, Vector3f spin) {
        var stack = held.copy();
        var drop = dev.ragdoll.forge.RagdollForge.DROPPED_WEAPON.get().create(owner.level());
        if (drop == null) return false;
        drop.setPos(at.x, at.y, at.z);
        drop.setItem(stack);
        drop.setHandPresentation(left, scale);
        drop.setInitialOrientation(orientation);
        var state = ItemPhysics.state(drop);
        if (state != null && orientation != null) state.initializePose(orientation, spin);
        drop.lifespan = Math.min(stack.getEntityLifespan(owner.level()), RagdollEntity.CORPSE_LIFETIME);
        drop.setDeltaMovement(velocity);
        drop.setDefaultPickUpDelay();
        return owner.level().addFreshEntity(drop);
    }

    /** Measured grip displacement is already in blocks per tick. Drop outliers from pose changes. */
    static Vec3 releaseVelocity(Vec3 gripVelocity) {
        double speed = gripVelocity.length();
        if (!Double.isFinite(speed) || speed < .008) return Vec3.ZERO;
        return gripVelocity.scale(Math.min(1, 1.5 / speed));
    }

    static EquipmentSlot slot(int part, HumanoidArm mainArm) {
        if (part == Skeleton.HEAD) return EquipmentSlot.HEAD;
        if (part == Skeleton.R_LARM || part == Skeleton.L_LARM) {
            boolean right = part == Skeleton.R_LARM;
            return right == (mainArm == HumanoidArm.RIGHT) ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        }
        if (part == Skeleton.R_THIGH || part == Skeleton.L_THIGH) return EquipmentSlot.LEGS;
        if (part == Skeleton.R_SHIN || part == Skeleton.L_SHIN) return EquipmentSlot.FEET;
        return EquipmentSlot.CHEST;
    }
}
