package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.pose.M;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import java.util.*;

/** Native-free combat pose used identically by the renderer and physical handoff. */
public final class AnimationCombat {
    private static final Map<LivingEntity,Long> SHOTS=Collections.synchronizedMap(new WeakHashMap<>());
    private AnimationCombat() {}
    public static void shot(LivingEntity entity) { SHOTS.put(entity,entity.level().getGameTime()); }
    public static void clear() { SHOTS.clear(); }

    public static void apply(double[][] pose,LivingEntity entity,float delta,double bodyYaw) {
        if(!(entity instanceof Mob mob))return;
        if (BodyManager.unarmedZombie(entity)) return;
        ItemStack weapon=entity.isUsingItem()?entity.getUseItem():entity.getMainHandItem();
        boolean left=entity.getMainArm()==HumanoidArm.LEFT;
        if(entity.isUsingItem() && entity.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND)left=!left;
        if(!entity.isUsingItem() && !ranged(weapon) && ranged(entity.getOffhandItem()) && !entity.swinging) {
            weapon=entity.getOffhandItem();left=!left;
        }
        boolean zombie=entity.getType()==EntityType.ZOMBIE && weapon.isEmpty() && entity.getOffhandItem().isEmpty();
        CombatMotion.Action idle=null,action=null;
        if(entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin
                && piglin.getArmPose()==net.minecraft.world.entity.monster.piglin.PiglinArmPose.ADMIRING_ITEM)idle=CombatMotion.Action.ADMIRE;
        else if(ranged(weapon))idle=CombatMotion.Action.RANGED_CARRY;
        else if(mob.isAggressive())idle=zombie?CombatMotion.Action.ZOMBIE_READY:CombatMotion.Action.READY;
        else if(!weapon.isEmpty())idle=CombatMotion.Action.CARRY;
        float progress=0,weight=1;
        float swing=entity.getAttackAnim(delta);
        if(!ranged(weapon) && swing>0) {
            action=zombie?CombatMotion.Action.ZOMBIE_UNARMED:weapon.isEmpty()?CombatMotion.Action.UNARMED:
                weapon.getItem() instanceof AxeItem?CombatMotion.Action.AXE:CombatMotion.Action.SWORD;
            progress=swing;
        } else if(entity.isUsingItem() && ranged(weapon)) {
            boolean crossbow=weapon.getItem() instanceof CrossbowItem;
            action=crossbow?CombatMotion.Action.CROSSBOW_CHARGE:CombatMotion.Action.BOW;
            progress=(entity.getTicksUsingItem()+delta)/Math.max(1,crossbow?CrossbowItem.getChargeDuration(weapon):20);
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
        if(action==null && idle==null)return;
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
        double[] bindRotation=McRig.mcToNmRot(new double[]{0,1,0,0});
        for(int shoulder:new int[]{McRig.L_ARM,McRig.R_ARM}) {
            boolean left=shoulder==McRig.L_ARM;
            CombatMotion.Arm arm=left==leftMain?frame.main():frame.support();
            float mirror=left?-1:1;
            Quaternionf upper=new Quaternionf().rotationZYX(arm.roll()*mirror,-arm.yaw()*mirror,-arm.pitch());
            Quaternionf lower=new Quaternionf(upper).rotateX(-arm.elbow());
            double[] uq=boneRotation(chest,bindRotation,upper),lq=boneRotation(chest,bindRotation,lower);
            int fore=shoulder+1,hand=shoulder+2;
            double[] socket=Arrays.copyOf(pose[shoulder],3);
            double[] elbow=M.add(socket,M.rot(uq,M.sub(McRig.BIND[fore],McRig.BIND[shoulder])));
            double[] wrist=M.add(elbow,M.rot(lq,M.sub(McRig.BIND[hand],McRig.BIND[fore])));
            pose[shoulder]=frame(socket,uq);pose[fore]=frame(elbow,lq);pose[hand]=frame(wrist,lq);
        }
    }
    private static double[] boneRotation(double[] chest,double[] bind,Quaternionf q) {
        return M.qMul(chest,M.qMul(M.qMul(bind,McRig.mcToNmRot(new double[]{q.x,q.y,q.z,q.w})),M.qConj(bind)));
    }
    private static double[] frame(double[] p,double[] q) {return new double[]{p[0],p[1],p[2],q[0],q[1],q[2],q[3]};}
}
