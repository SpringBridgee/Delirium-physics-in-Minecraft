package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.CombatMotion;
import dev.ragdoll.forge.body.CombatMotion.Action;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Blends combat clips into the drawn arms of an active, grounded host. */
public final class CombatPose implements PoseSource {
    private static final float CLIP_WEIGHT = 0.65f;
    private final PoseSource physics;
    final Action action;
    private final double[][] positions = new double[4][3];
    private final Quaternionf[] rotations = new Quaternionf[4];

    public static PoseSource apply(PoseSource physics, ClientBodies.Pose tracked, LivingEntity entity, float tickDelta) {
        if (!(entity instanceof Mob mob) || BodyManager.unarmedZombie(entity) || ClientBodies.severed(entity.getId()) != 0
                || (tracked == null ? !dev.ragdoll.forge.body.BodyManager.animatedLocomotion() : !tracked.combatAllowed)
                || !entity.isAlive() || entity.hurtTime > 0) {
            return physics;
        }

        // Both the streamed pose and AnimationFrames already contain the solved gun arms.
        if (CompatOptions.gunPoses() && (dev.ragdoll.forge.body.HumanoidGun.holding(mob)
                || tracked != null && dev.ragdoll.forge.compat.HundredYearsWar.aimingGun(mob))) return physics;

        int shotTicks=tracked==null?-1:tracked.shotAge;
        int swingStart=tracked==null?(entity.swinging?entity.tickCount-entity.swingTime:-1):tracked.swingStarted;
        InteractionHand hand = entity.isUsingItem() ? entity.getUsedItemHand() : InteractionHand.MAIN_HAND;
        ItemStack weapon = entity.getItemInHand(hand);
        if (!entity.isUsingItem() && !entity.swinging && !isRanged(weapon) && isRanged(entity.getOffhandItem())) {
            hand = InteractionHand.OFF_HAND;
            weapon = entity.getOffhandItem();
        }

        InteractionHand carryHand = !isRanged(entity.getMainHandItem()) && isRanged(entity.getOffhandItem())
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Action carry = carryAction(mob, entity.getItemInHand(carryHand));
        Action action;
        float progress;
        float weight;
        float shotAge = shotTicks + tickDelta;
        if (CompatOptions.gunPoses() && dev.ragdoll.forge.compat.HundredYearsWar.aimingGun(mob)) {
            hand = InteractionHand.MAIN_HAND;
            action = Action.CROSSBOW_HOLD;
            progress = weight = 1;
        } else if (isRanged(weapon) && shotTicks >= 0 && shotAge < CombatMotion.SHOT_TICKS) {
            action = weapon.getItem() instanceof BowItem ? Action.BOW_RELEASE : Action.RELEASE;
            progress = shotAge / CombatMotion.SHOT_TICKS;
            weight = Mth.clamp((CombatMotion.SHOT_TICKS - shotAge) / 4, 0, 1);
        } else if (isRanged(weapon) && entity.isUsingItem()) {
            boolean bow = weapon.getItem() instanceof BowItem;
            action = bow ? Action.BOW : Action.CROSSBOW_CHARGE;
            float using = entity.getTicksUsingItem() + tickDelta;
            progress = using / (bow ? 20 : Math.max(1, CrossbowItem.getChargeDuration(weapon, entity)));
            weight = Mth.clamp(using / 3, 0, 1);
        } else if (weapon.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(weapon) && mob.isAggressive()) {
            action = Action.CROSSBOW_HOLD;
            progress = weight = 1;
        } else {
            hand = entity.swingingArm == InteractionHand.OFF_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            action = meleeAction(entity, entity.getItemInHand(hand));
            float age = entity.tickCount - swingStart + tickDelta;
            float duration = action == null ? 0 : CombatMotion.meleeTicks(action);
            if (action != null && swingStart >= 0 && age >= 0 && age < duration) {
                progress = age / duration;
                weight = Mth.clamp(Math.min(age, duration - age) / 2, 0, 1);
            } else {
                hand = carryHand;
                action = carry;
                if (action == null) return physics;
                progress = 0;
                weight = 1;
            }
        }

        boolean blendCarry = carry != null && hand == carryHand && action != carry;
        if (weight <= 0 && !blendCarry) return physics;
        boolean leftMain = (entity.getMainArm() == HumanoidArm.LEFT) == (hand == InteractionHand.MAIN_HAND);
        double[] chestPosition = new double[3];
        Quaternionf chestRotation = new Quaternionf();
        physics.lerpPart(Skeleton.BODY, tickDelta, chestPosition, chestRotation);
        if (chestRotation.transformPositiveY(new Vector3f()).y < 0.65f) return physics;

        Vector3f forward = new Vector3f(0, 0, -1).rotate(chestRotation);
        float bodyYaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        float headYaw = Mth.rotLerp(tickDelta, entity.yHeadRotO, entity.yHeadRot);
        float aimYaw = Mth.wrapDegrees(headYaw - bodyYaw);
        float yaw = (float) Math.toRadians(Mth.clamp(aimYaw, -55, 55) * (leftMain ? -1 : 1));
        float pitch = (float) Math.toRadians(Mth.clamp(entity.getViewXRot(tickDelta), -50, 50));
        CombatMotion.Frame frame = CombatMotion.sample(action, progress, pitch, yaw);
        if (blendCarry) frame = CombatMotion.blend(CombatMotion.sample(carry, 0, pitch, yaw), frame, weight);
        return new CombatPose(physics, frame, leftMain, (blendCarry ? 1 : weight) * CLIP_WEIGHT,
                tickDelta, chestPosition, chestRotation, action);
    }

    static PoseSource attach(PoseSource physics, CombatMotion.Frame frame, boolean left, float weight) {
        double[] p=new double[3];Quaternionf q=new Quaternionf();physics.lerpPart(Skeleton.BODY,0,p,q);
        return new CombatPose(physics,frame,left,weight,0,p,q,null);
    }

    private static Action carryAction(Mob mob, ItemStack stack) {
        if (isRanged(stack)) return Action.RANGED_CARRY;
        if (mob.isAggressive()) {
            return mob instanceof Zombie && mob.getMainHandItem().isEmpty() && mob.getOffhandItem().isEmpty()
                    ? Action.ZOMBIE_READY : Action.READY;
        }
        return stack.isEmpty() ? null : Action.CARRY;
    }

    boolean ranged() {
        return action != null && switch (action) {
            case BOW, CROSSBOW_CHARGE, CROSSBOW_HOLD, BOW_RELEASE, RELEASE, RANGED_CARRY -> true;
            default -> false;
        };
    }

    private static boolean isRanged(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem;
    }

    private static Action meleeAction(LivingEntity entity, ItemStack stack) {
        if (stack.isEmpty()) return entity instanceof Zombie ? Action.ZOMBIE_UNARMED : Action.UNARMED;
        if (stack.getItem() instanceof AxeItem) return Action.AXE;
        if (stack.getItem() instanceof net.minecraft.world.item.TridentItem
                && dev.ragdoll.forge.AnimationOptions.meleeContact()) return Action.SWORD;
        return stack.getItem() instanceof SwordItem ? Action.SWORD : null;
    }

    CombatPose(PoseSource physics, CombatMotion.Frame frame, boolean leftMain, float weight, float tickDelta,
                       double[] chestPosition, Quaternionf chestRotation, Action action) {
        this.action = action;
        this.physics = physics;
        placeArm(Skeleton.R_UARM, leftMain ? frame.support() : frame.main(), 1, weight, tickDelta, chestPosition, chestRotation);
        placeArm(Skeleton.L_UARM, leftMain ? frame.main() : frame.support(), -1, weight, tickDelta, chestPosition, chestRotation);
    }

    private void placeArm(int upperPart, CombatMotion.Arm arm, int mirror, float weight, float delta,
                          double[] chestPosition, Quaternionf chestRotation) {
        int lowerPart = upperPart + 1;
        int upperIndex = upperPart - Skeleton.R_UARM;
        double[] upperPosition = positions[upperIndex];
        double[] lowerPosition = positions[upperIndex + 1];
        Quaternionf upper = new Quaternionf();
        Quaternionf lower = new Quaternionf();
        physics.lerpPart(upperPart, delta, upperPosition, upper);
        physics.lerpPart(lowerPart, delta, lowerPosition, lower);

        Vector3f shoulder = joint(upperPart);
        Vector3f elbow = joint(lowerPart);
        Vector3f oldShoulderOffset = new Vector3f(shoulder).rotate(upper);
        Vector3f chestShoulderOffset = new Vector3f(shoulder).rotate(chestRotation);
        Quaternionf target = new Quaternionf(chestRotation)
                .rotateZYX(arm.roll() * mirror, -arm.yaw() * mirror, -arm.pitch());
        upper.slerp(target, weight);
        lower.slerp(target.rotateX(-arm.elbow()), weight);

        Vector3f upperShoulder = shoulder.rotate(upper);
        upperPosition[0] = Mth.lerp(weight, upperPosition[0] + oldShoulderOffset.x, chestPosition[0] + chestShoulderOffset.x) - upperShoulder.x;
        upperPosition[1] = Mth.lerp(weight, upperPosition[1] + oldShoulderOffset.y, chestPosition[1] + chestShoulderOffset.y) - upperShoulder.y;
        upperPosition[2] = Mth.lerp(weight, upperPosition[2] + oldShoulderOffset.z, chestPosition[2] + chestShoulderOffset.z) - upperShoulder.z;
        Vector3f upperElbow = new Vector3f(elbow).rotate(upper);
        Vector3f lowerElbow = elbow.rotate(lower);
        lowerPosition[0] = upperPosition[0] + upperElbow.x - lowerElbow.x;
        lowerPosition[1] = upperPosition[1] + upperElbow.y - lowerElbow.y;
        lowerPosition[2] = upperPosition[2] + upperElbow.z - lowerElbow.z;
        rotations[upperIndex] = upper;
        rotations[upperIndex + 1] = lower;
    }

    private Vector3f joint(int part) {
        double[] pivot = Skeleton.JOINT_CENTER[part];
        float unit = (float) (size().body / 16);
        return new Vector3f((float) -pivot[0] * unit, (float) -pivot[1] * unit, (float) pivot[2] * unit);
    }

    @Override public BipedSize size() { return physics.size(); }

    @Override
    public void lerpPart(int part, float tickDelta, double[] position, Quaternionf rotation) {
        if (part < Skeleton.R_UARM || part > Skeleton.L_LARM) {
            physics.lerpPart(part, tickDelta, position, rotation);
            return;
        }
        int arm = part - Skeleton.R_UARM;
        System.arraycopy(positions[arm], 0, position, 0, 3);
        rotation.set(rotations[arm]);
    }
}
