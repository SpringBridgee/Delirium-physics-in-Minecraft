package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.nm.McRig;
import dev.ragdoll.pose.M;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinArmPose;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import org.joml.Quaternionf;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Native-free combat pose used identically by the renderer and physical handoff. */
public final class AnimationCombat {
    private static final Map<LivingEntity, Long> SHOTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final double[] BIND_ROTATION = McRig.mcToNmRot(new double[]{0, 1, 0, 0});
    private static final double[] INVERSE_BIND_ROTATION = M.qConj(BIND_ROTATION);
    private static final int[] SHOULDERS = {McRig.L_ARM, McRig.R_ARM};
    private AnimationCombat() {}
    public static void shot(LivingEntity entity) { SHOTS.put(entity,entity.level().getGameTime()); }
    public static void remove(LivingEntity entity) { SHOTS.remove(entity); }

    static void apply(double[][] pose, LivingEntity entity, float delta, double bodyYaw, boolean swimming, double phase, boolean gunReady) {
        if (!(entity instanceof Mob mob) || !swimming && BodyManager.unarmedZombie(entity)) return;
        boolean humanoidGun = HumanoidGun.usesPose(mob);
        if (humanoidGun && swimming) {
            McRig.swimWithGun(pose, mob.getMainArm() == HumanoidArm.LEFT, phase);
            return;
        }
        if (humanoidGun || CompatOptions.gunPoses() && dev.ragdoll.forge.compat.HundredYearsWar.aimingGun(mob)) {
            var look = mob.getViewVector(delta);
            Long shot = SHOTS.get(entity);
            float age = shot == null ? -1 : mob.level().getGameTime() - shot + delta;
            double[] direction = {look.x, -look.z, look.y};
            boolean leftMain = mob.getMainArm() == HumanoidArm.LEFT;
            boolean pistol = humanoidGun && HumanoidGun.pistol(mob);
            double[][] raised = humanoidGun
                    ? McRig.humanoidGunPose(pose, direction, leftMain, pistol, HumanoidGun.elevation(mob, age, pistol, gunReady))
                    : McRig.raisedGunArms(pose, direction, leftMain);
            System.arraycopy(raised, McRig.SPINE, pose, McRig.SPINE, McRig.R_HAND - McRig.SPINE + 1);
            return;
        }
        if (!swimming && !mob.isAggressive() && mob.getTarget() == null && !ranged(mob.getUseItem())) {
            CombatMotion.Frame activity = ResidentMotion.sample(mob, delta);
            if (activity != null) {
                applyArms(pose, activity, mob.getMainArm() == HumanoidArm.LEFT);
                return;
            }
        }
        InteractionHand hand = InteractionHand.MAIN_HAND;
        if (mob.isUsingItem()) {
            hand = mob.getUsedItemHand();
        } else if (mob.swinging && mob.swingingArm != null) {
            hand = mob.swingingArm;
        } else if (!ranged(mob.getMainHandItem()) && ranged(mob.getOffhandItem())) {
            hand = InteractionHand.OFF_HAND;
        }
        ItemStack weapon = mob.isUsingItem() ? mob.getUseItem() : mob.getItemInHand(hand);
        boolean left = (mob.getMainArm() == HumanoidArm.LEFT) != (hand == InteractionHand.OFF_HAND);
        CombatMotion.Action idle=null,action=null;
        if (entity instanceof AbstractPiglin piglin && piglin.getArmPose() == PiglinArmPose.ADMIRING_ITEM) {
            idle = CombatMotion.Action.ADMIRE;
        }
        else if(ranged(weapon))idle=CombatMotion.Action.RANGED_CARRY;
        else if(mob.isAggressive())idle=CombatMotion.Action.READY;
        else if(!weapon.isEmpty())idle=CombatMotion.Action.CARRY;
        float progress=0,weight=1;
        float swing=entity.getAttackAnim(delta);
        if (!ranged(weapon) && swing > 0 && (weapon.isEmpty()
                || weapon.getItem() instanceof AxeItem || weapon.getItem() instanceof SwordItem)) {
            action=weapon.isEmpty()?CombatMotion.Action.UNARMED:
                weapon.getItem() instanceof AxeItem?CombatMotion.Action.AXE:CombatMotion.Action.SWORD;
            progress=swing;
        } else if(entity.isUsingItem() && ranged(weapon)) {
            boolean crossbow=weapon.getItem() instanceof CrossbowItem;
            action=crossbow?CombatMotion.Action.CROSSBOW_CHARGE:CombatMotion.Action.BOW;
            progress=(entity.getTicksUsingItem()+delta)/Math.max(1,crossbow?CrossbowItem.getChargeDuration(weapon, entity):20);
            weight=Mth.clamp((entity.getTicksUsingItem()+delta)/4,0,1);
        } else if(weapon.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(weapon) && mob.isAggressive())action=CombatMotion.Action.CROSSBOW_HOLD;
        Long fired=SHOTS.get(entity);
        if(fired!=null && ranged(weapon)) {
            float elapsed=entity.level().getGameTime()-fired+delta;
            if(elapsed>=0 && elapsed<CombatMotion.SHOT_TICKS) {
                action=weapon.getItem() instanceof BowItem?CombatMotion.Action.BOW_RELEASE:CombatMotion.Action.RELEASE;
                progress=elapsed/CombatMotion.SHOT_TICKS;
                weight=weapon.getItem() instanceof CrossbowItem && mob.isAggressive()?1:1-progress*progress;
            }
        }
        // A carried item alone must not replace a swimming stroke with the standing idle pose.
        if (action == null && (swimming || idle == null)) return;
        float headYaw=Mth.rotLerp(delta,entity.yHeadRotO,entity.yHeadRot);
        float aim=(float)Math.toRadians(Mth.clamp(Mth.wrapDegrees(headYaw-(float)bodyYaw),-55,55));
        float pitch=(float)Math.toRadians(Mth.clamp(Mth.lerp(delta,entity.xRotO,entity.getXRot()),-50,50));
        CombatMotion.Frame frame=action==null?null:CombatMotion.sample(action,progress,pitch,left?-aim:aim);
        CombatMotion.Frame rest=CombatMotion.sample(idle==null?CombatMotion.Action.CARRY:idle,0,0,0);
        frame=frame==null?rest:CombatMotion.blend(rest,frame,weight);
        applyArms(pose,frame,left);
    }
    private static boolean ranged(ItemStack stack) {return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem;}

    public static void applyArms(double[][] pose,CombatMotion.Frame frame,boolean leftMain) {
        double[] chest=Arrays.copyOfRange(pose[McRig.SPINE2],3,7);
        for(int shoulder:SHOULDERS) {
            boolean left=shoulder==McRig.L_ARM;
            CombatMotion.Arm arm=left==leftMain?frame.main():frame.support();
            float mirror=left?-1:1;
            Quaternionf upper=new Quaternionf().rotationZYX(arm.roll()*mirror,-arm.yaw()*mirror,-arm.pitch());
            Quaternionf lower=new Quaternionf(upper).rotateX(-arm.elbow());
            double[] uq=boneRotation(chest,upper),lq=boneRotation(chest,lower);
            int fore=shoulder+1,hand=shoulder+2;
            double[] socket=Arrays.copyOf(pose[shoulder],3);
            double[] elbow=M.add(socket,M.rot(uq,M.sub(McRig.BIND[fore],McRig.BIND[shoulder])));
            double[] wrist=M.add(elbow,M.rot(lq,M.sub(McRig.BIND[hand],McRig.BIND[fore])));
            pose[shoulder]=frame(socket,uq);pose[fore]=frame(elbow,lq);pose[hand]=frame(wrist,lq);
        }
    }
    private static double[] boneRotation(double[] chest,Quaternionf q) {
        return M.qMul(chest, M.qMul(M.qMul(BIND_ROTATION, McRig.mcToNmRot(new double[]{q.x,q.y,q.z,q.w})),
                INVERSE_BIND_ROTATION));
    }
    private static double[] frame(double[] p,double[] q) {return new double[]{p[0],p[1],p[2],q[0],q[1],q[2],q[3]};}
}
