package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Each expiry encodes remaining injury, so recovery also advances while the host is unloaded. */
public final class LimbInjuries {
    private static final String[] KEYS = {"RagdollRightArmUntil", "RagdollLeftArmUntil",
            "RagdollRightLegUntil", "RagdollLeftLegUntil"};
    private static final int RECOVERY = 1200;
    private static final String FAILED = "RagdollFailedGrip";
    private static final TagKey<Item> TWO_HANDED = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("activeragdoll", "two_handed"));

    static void hit(Entity owner, int part, float damage) {
        hit(owner, part, damage, Double.NaN);
    }

    static void hit(Entity owner, int part, float damage, double localY) {
        if (!(owner instanceof Mob mob) || !mob.isAlive() || !AnimationOptions.LIMB_INJURIES.get()
                || part < Skeleton.R_UARM || part > Skeleton.L_SHIN || !(damage > 0)) return;
        String key = KEYS[(part - Skeleton.R_UARM) / 2];
        long now = mob.level().getGameTime();
        long expiry = mob.getPersistentData().getLong(key);
        // This can be the first hit after unloading. Expire the previous grip failure
        // before extending the arm injury, even if no update ran between the wounds.
        if (part <= Skeleton.L_LARM && expiry <= now) {
            int bit = 1 << ((part - Skeleton.R_UARM) / 2);
            int failed = mob.getPersistentData().getInt(FAILED);
            if ((failed & bit) != 0) mob.getPersistentData().putInt(FAILED, failed & ~bit);
        }
        long previous = Math.max(now, expiry);
        long added = Math.round(RECOVERY * damage / Math.max(1, mob.getMaxHealth() * .35));
        // The distal three model pixels of the forearm cover the wrist and hand.
        // Fail the grip for the actual wound duration, without inflating damage or severity.
        if (HumanoidGun.handHit(part, localY) && HumanoidGun.holding(mob)) {
            int bit = part == Skeleton.R_LARM ? 1 : 2;
            mob.getPersistentData().putInt(FAILED, mob.getPersistentData().getInt(FAILED) | bit);
            added = Math.max(added, 1);
        }
        mob.getPersistentData().putLong(key, Math.min(now + RECOVERY, previous + added));
    }

    static boolean active(Mob mob) {
        if (!AnimationOptions.LIMB_INJURIES.get()) return false;
        long now = mob.level().getGameTime();
        for (String key : KEYS) if (mob.getPersistentData().getLong(key) > now) return true;
        return false;
    }

    private static boolean unusable(Mob mob, boolean left) {
        int severed = mob.getPersistentData().getInt(Dismemberment.KEY);
        if ((severed & (left ? 0x30 : 0x0c)) != 0) return true;
        long remaining = mob.getPersistentData().getLong(KEYS[left ? 1 : 0]) - mob.level().getGameTime();
        return AnimationOptions.LIMB_INJURIES.get() && remaining > 0
                && (remaining >= RECOVERY * .95 || (mob.getPersistentData().getInt(FAILED) & (left ? 2 : 1)) != 0);
    }

    static boolean needsBothHands(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem || stack.is(TWO_HANDED);
    }

    private static boolean needsBothHands(Mob mob, ItemStack stack) {
        // All standard TaCZ guns share one item id in the two_handed tag, including pistols.
        if (ItemPhysics.isTaczGun(stack) && HostTypes.eligible(mob)) return !"pistol".equals(Tacz.itemGunType(stack));
        return needsBothHands(stack);
    }

    public static boolean blocksHandUse(Mob mob, InteractionHand hand) {
        if (mob.level().isClientSide || !BodyManager.isHost(mob)) return false;
        boolean left = (hand == InteractionHand.MAIN_HAND) == (mob.getMainArm() == HumanoidArm.LEFT);
        ItemStack stack = mob.getItemInHand(hand);
        return unusable(mob, left) || unusable(mob, !left) && needsBothHands(mob, stack);
    }

    public static boolean blocksMelee(Mob mob) {
        if (mob.level().isClientSide || !BodyManager.isHost(mob)) return false;
        // Empty-handed strikes can use the remaining healthy arm.
        if (mob.getMainHandItem().isEmpty()) return unusable(mob, false) && unusable(mob, true);
        return blocksHandUse(mob, InteractionHand.MAIN_HAND);
    }

    public static boolean blocksPickup(Mob mob, ItemStack stack) {
        if (mob.level().isClientSide || !BodyManager.isHost(mob)) return false;
        boolean mainLeft = mob.getMainArm() == HumanoidArm.LEFT;
        boolean mainFailed = unusable(mob, mainLeft);
        boolean offFailed = unusable(mob, !mainLeft);
        if (!mainFailed && !offFailed) return false;
        EquipmentSlot slot = mob.getEquipmentSlotForItem(stack);
        if (slot.getType() != EquipmentSlot.Type.HAND) return false;
        return mainFailed || needsBothHands(mob, stack)
                || slot == EquipmentSlot.OFFHAND || !mob.getMainHandItem().isEmpty();
    }

    public static boolean blocksTaczRearm(Mob mob) {
        return !mob.level().isClientSide && mob.getMainHandItem().isEmpty() && BodyManager.isHost(mob)
                && (mob.getPersistentData().getBoolean("RagdollCorpseCreated")
                    || mob.getPersistentData().getBoolean("RagdollDroppedDefaultWeapon") || unusable(mob, false) || unusable(mob, true));
    }

    static boolean update(Mob mob, NmBody body) {
        if (CorpseEquipment.releasing(mob)) return active(mob);
        long now = mob.level().getGameTime();
        boolean enabled = AnimationOptions.LIMB_INJURIES.get();
        var data = mob.getPersistentData();
        boolean active = false;
        for (int i = 0; i < KEYS.length; i++) {
            long expiry = data.getLong(KEYS[i]);
            long remaining = expiry - now;
            double severity = enabled ? Math.min(1, Math.max(0, remaining) / (double) RECOVERY) : 0;
            body.setLimbInjury(i, severity);
            active |= severity > 0;
            if (expiry != 0 && remaining <= 0) data.remove(KEYS[i]);
            if (i >= 2) continue;
            int bit = 1 << i;
            int failed = data.getInt(FAILED);
            if (severity >= .95 && (failed & bit) == 0) data.putInt(FAILED, failed | bit);
            // Disabling the feature suspends the wound. Its original expiry still
            // applies if the player enables it again before the wrist heals.
            else if (remaining <= 0 && (failed & bit) != 0) data.putInt(FAILED, failed & ~bit);
        }
        // No equipment or compatibility lookups for intact hands, including leg-only injuries.
        if (!unusable(mob, false) && !unusable(mob, true)) return active;

        // Capture before releasing either hand. The injured support arm can be
        // processed first, especially when the shooter is left-handed.
        HumanoidGun.Release release = null;
        if (HumanoidGun.holding(mob) && blocksHandUse(mob, InteractionHand.MAIN_HAND)) {
            release = BodyManager.gunRelease(mob);
            if (release == null) {
                var held = HumanoidGun.held(mob, body.renderState(), false, body.showingHumanoidGun());
                if (held != null) release = HumanoidGun.release(mob, held, Vec3.ZERO, 0);
            }
        }
        for (int i = 0; i < 2; i++) {
            boolean left = i == 1;
            var hand = left == (mob.getMainArm() == HumanoidArm.LEFT) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack held = mob.getItemInHand(hand);
            if (held.isEmpty()) held = HundredYearsWar.stowedEquipment(mob,
                    hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
            if (held.isEmpty() || (!unusable(mob, left) && !(unusable(mob, !left) && needsBothHands(mob, held)))) continue;
            CorpseEquipment.releaseMobHand(mob, body, hand, left, hand == InteractionHand.MAIN_HAND ? release : null);
            if (!mob.isAlive()) return active;
        }
        boolean left = mob.getMainArm() == HumanoidArm.LEFT;
        if (unusable(mob, left) && !unusable(mob, !left) && mob.getMainHandItem().isEmpty()
                && HundredYearsWar.stowedEquipment(mob, EquipmentSlot.MAINHAND).isEmpty()) {
            switchMainArm(mob, left);
        }
        return active;
    }

    /** The soldier can keep a second record of its shield even while the hand is visible. */
    private static void switchMainArm(Mob mob, boolean left) {
        ItemStack remaining = mob.getOffhandItem();
        ItemStack stored = HundredYearsWar.stowedEquipment(mob, EquipmentSlot.OFFHAND).copy();
        boolean moveStored = !stored.isEmpty() && (remaining.isEmpty() || HundredYearsWar.intrinsicEquipment(mob, remaining));
        try {
            if (moveStored) {
                HundredYearsWar.clearStowedEquipment(mob, EquipmentSlot.OFFHAND);
                HundredYearsWar.setStowedEquipment(mob, EquipmentSlot.MAINHAND, stored);
            }
            mob.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            mob.setLeftHanded(!left);
            mob.setItemInHand(InteractionHand.MAIN_HAND, remaining);
        } catch (RuntimeException error) {
            mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            mob.setLeftHanded(left);
            mob.setItemInHand(InteractionHand.OFF_HAND, remaining);
            if (moveStored) {
                HundredYearsWar.clearStowedEquipment(mob, EquipmentSlot.MAINHAND);
                HundredYearsWar.setStowedEquipment(mob, EquipmentSlot.OFFHAND, stored);
            }
            throw error;
        }
    }
}
