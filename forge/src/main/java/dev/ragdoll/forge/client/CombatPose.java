package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.CombatMotion;

import dev.ragdoll.entity.PoseSource;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shared combat layer for every supported living humanoid. Never applied to corpses. */
public final class CombatPose {
   private static final Map<LivingEntity, Long> SHOTS = new WeakHashMap<>();
   private static final Map<LivingEntity, MotionState> MOTIONS = new WeakHashMap<>();
   private static final class MotionState {
      float lastSwing, meleeStart=-1000, frameTime;
      CombatMotion.Action melee;
      CombatMotion.Frame frame;
   }
   private CombatPose() {}
   public static void shot(LivingEntity entity) { SHOTS.put(entity,entity.level().getGameTime()); dev.ragdoll.forge.body.AnimationCombat.shot(entity); }
   public static void clear() { SHOTS.clear(); MOTIONS.clear(); dev.ragdoll.forge.body.AnimationCombat.clear(); }
   public static PoseSource apply(PoseSource physics,ClientBodies.Pose tracked,LivingEntity entity,float partialTick) {
      if (dev.ragdoll.forge.body.BodyManager.unarmedZombie(entity)) {
         MOTIONS.remove(entity); SHOTS.remove(entity); return physics;
      }
      if(tracked==null ? !dev.ragdoll.forge.body.BodyManager.animatedLocomotion() : !tracked.combatAllowed) {
         MOTIONS.remove(entity);return physics;
      }
      int severed=ClientBodies.severed(entity.getId());
      if((severed&0x3c0)!=0 || (severed&0x3c)==0x3c)return physics;
      if (!(entity instanceof Mob mob)) return physics;
      double[] position=new double[3]; Quaternionf chest=new Quaternionf();
      physics.lerpPart(0,partialTick,position,chest);
      if (!entity.isAlive() || entity.hurtTime>0 || !entity.onGround() || entity.isInWater() || entity.onClimbable() || new Vector3f(0,1,0).rotate(chest).y<0.6f) {
         SHOTS.remove(entity); MOTIONS.remove(entity); return physics;
      }
      ItemStack weapon=entity.isUsingItem()?entity.getUseItem():entity.getMainHandItem();
      boolean left=entity.getMainArm()==HumanoidArm.LEFT;
      if (entity.isUsingItem() && entity.getUsedItemHand()==net.minecraft.world.InteractionHand.OFF_HAND) left=!left;
      if (!entity.isUsingItem() && !(weapon.getItem() instanceof BowItem) && !(weapon.getItem() instanceof CrossbowItem)
         && (entity.getOffhandItem().getItem() instanceof BowItem || entity.getOffhandItem().getItem() instanceof CrossbowItem)
         && !entity.swinging) {
         weapon=entity.getOffhandItem(); left=!left;
      }
      CombatMotion.Action action=null; float progress=0,weight=1;
      float now=entity.tickCount+partialTick;
      MotionState state=MOTIONS.computeIfAbsent(entity,key->new MotionState());
      float swing=entity.getAttackAnim(partialTick);
      boolean ranged=weapon.getItem() instanceof BowItem || weapon.getItem() instanceof CrossbowItem;
      if (!ranged && swing>0 && (state.lastSwing<=0 || swing<state.lastSwing-0.5f)) {
         state.melee=weapon.isEmpty()?CombatMotion.Action.UNARMED:weapon.getItem() instanceof AxeItem?CombatMotion.Action.AXE:CombatMotion.Action.SWORD;
         if (state.melee==CombatMotion.Action.UNARMED && entity.getType()==net.minecraft.world.entity.EntityType.ZOMBIE
            && entity.getOffhandItem().isEmpty()) state.melee=CombatMotion.Action.ZOMBIE_UNARMED;
         // Visual recovery can outlive vanilla's short swing; repeated attacks restart it.
         state.meleeStart=now;
      }
      state.lastSwing=swing;
      if (ranged) state.melee=null;
      if (state.melee!=null && now-state.meleeStart<CombatMotion.meleeTicks(state.melee)) {
         action=state.melee;
         progress=Math.max(0,(now-state.meleeStart)/CombatMotion.meleeTicks(action));
      } else if (weapon.getItem() instanceof CrossbowItem && entity.isUsingItem()) {
         action=CombatMotion.Action.CROSSBOW_CHARGE;
         progress=(entity.getTicksUsingItem()+partialTick)/Math.max(1,CrossbowItem.getChargeDuration(weapon));
         weight=Math.min(1,(entity.getTicksUsingItem()+partialTick)/4);
      } else if (weapon.getItem() instanceof BowItem && entity.isUsingItem()) {
         action=CombatMotion.Action.BOW; progress=(entity.getTicksUsingItem()+partialTick)/20;
         weight=Math.min(1,(entity.getTicksUsingItem()+partialTick)/4);
      } else if (weapon.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(weapon) && mob.isAggressive()) {
         action=CombatMotion.Action.CROSSBOW_HOLD;
      }
      Long fired=tracked==null ? SHOTS.get(entity) : tracked.shotAge < 0 ? null : entity.level().getGameTime()-tracked.shotAge;
      if (fired!=null) {
         float elapsed=entity.level().getGameTime()-fired+partialTick;
         if (elapsed>=0 && elapsed<CombatMotion.SHOT_TICKS && ranged) {
            action=weapon.getItem() instanceof BowItem?CombatMotion.Action.BOW_RELEASE:CombatMotion.Action.RELEASE;
            progress=elapsed/CombatMotion.SHOT_TICKS;
            weight=weapon.getItem() instanceof CrossbowItem && mob.isAggressive()?1:1-progress*progress;
         } else if (elapsed>=CombatMotion.SHOT_TICKS) SHOTS.remove(entity);
      }
      CombatMotion.Action idleAction=null;
      if (entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin
         && piglin.getArmPose()==net.minecraft.world.entity.monster.piglin.PiglinArmPose.ADMIRING_ITEM) idleAction=CombatMotion.Action.ADMIRE;
      else if (weapon.getItem() instanceof CrossbowItem || weapon.getItem() instanceof BowItem) idleAction=CombatMotion.Action.RANGED_CARRY;
      else if (mob.isAggressive()) idleAction=entity.getType()==net.minecraft.world.entity.EntityType.ZOMBIE
         && entity.getMainHandItem().isEmpty() && entity.getOffhandItem().isEmpty()
         ?CombatMotion.Action.ZOMBIE_READY:CombatMotion.Action.READY;
      else if (!weapon.isEmpty()) idleAction=CombatMotion.Action.CARRY;
      if (action==null && idleAction==null) { MOTIONS.remove(entity); return physics; }
      physics.lerpPart(1,partialTick,position,chest);
      Vector3f forward=new Vector3f(0,0,-1).rotate(chest);
      float bodyYaw=(float)Math.toDegrees(Math.atan2(-forward.x,forward.z));
      float aimYaw=(float)Math.toRadians(net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(entity.yHeadRot-bodyYaw),-55,55));
      float pitch=(float)Math.toRadians(net.minecraft.util.Mth.clamp(entity.getXRot(),-50,50));
      CombatMotion.Frame frame=action==null?null:CombatMotion.sample(action,progress,pitch,left?-aimYaw:aimYaw);
      if (idleAction!=null) {
         CombatMotion.Frame idle=CombatMotion.sample(idleAction,0,0,0);
         frame=frame==null?idle:CombatMotion.blend(idle,frame,weight);
         weight=1;
      }
      if (state.frame!=null && now>=state.frameTime && now-state.frameTime<4) {
         // Raising/lowering the weapon is deliberate; keep the actual slash responsive.
         float transitionTicks=action==null?2.0f:0.6f;
         float alpha=1-(float)Math.exp(-(now-state.frameTime)/transitionTicks);
         // blend() uses smoothstep: invert it so damping is independent of render FPS.
         float lo=0,hi=1;
         for(int i=0;i<16;i++) { float m=(lo+hi)*0.5f; if(m*m*(3-2*m)<alpha) lo=m; else hi=m; }
         frame=CombatMotion.blend(state.frame,frame,(lo+hi)*0.5f);
      }
      state.frame=frame; state.frameTime=now;
      PoseSource animated=attach(physics,frame,left,weight);
      return severed==0?animated:PoseSource.sized((part,delta,p,q)->{
         if((severed&(1<<part))!=0) physics.lerpPart(part,delta,p,q);else animated.lerpPart(part,delta,p,q);
      }, physics.size());
   }

   static PoseSource attach(PoseSource physics,CombatMotion.Frame frame,boolean leftMain,float weight) {
      if (weight<=0) return physics;
      float blend=Math.min(1,weight);
      float scale=(float)physics.size().body;
      return PoseSource.sized((part,delta,p,q) -> {
         if (part<2 || part>5) { physics.lerpPart(part,delta,p,q); return; }
         boolean left=part>=4,lower=part==3||part==5;
         int upperPart=left?4:2;
         double[] upperPosition=new double[3]; Quaternionf originalUpper=new Quaternionf();
         physics.lerpPart(upperPart,delta,upperPosition,originalUpper);
         physics.lerpPart(1,delta,p,q);
         Quaternionf chest=new Quaternionf(q);
         CombatMotion.Arm arm=left==leftMain?frame.main():frame.support();
         float mirror=left?-1:1;
         Quaternionf targetUpper=new Quaternionf(chest).mul(new Quaternionf().rotationZYX(arm.roll()*mirror,-arm.yaw()*mirror,-arm.pitch()));
         Quaternionf upper=new Quaternionf(originalUpper).slerp(targetUpper,blend);
         Vector3f socket=new Vector3f(left?-5f/16:5f/16,-2f/16,0).mul(scale);
         Vector3f originalSocket=new Vector3f(socket).rotate(originalUpper);
         Vector3f targetSocket=new Vector3f(socket).rotate(chest);
         double[] anchor=new double[3];
         float[] os={originalSocket.x,originalSocket.y,originalSocket.z}, ts={targetSocket.x,targetSocket.y,targetSocket.z};
         for(int axis=0;axis<3;axis++) anchor[axis]=upperPosition[axis]+os[axis]+(p[axis]+ts[axis]-upperPosition[axis]-os[axis])*blend;
         Vector3f pivot=new Vector3f(socket);
         q.set(upper);
         if (lower) {
            pivot.set(left?-6f/16:6f/16,-6f/16,0).mul(scale);
            Vector3f segment=new Vector3f(pivot).sub(socket).rotate(upper);
            anchor[0]+=segment.x; anchor[1]+=segment.y; anchor[2]+=segment.z;
            double[] ignored=new double[3];
            physics.lerpPart(part,delta,ignored,q);
            q.slerp(new Quaternionf(targetUpper).rotateX(-arm.elbow()),blend);
         }
         Vector3f rotated=new Vector3f(pivot).rotate(q);
         p[0]=anchor[0]-rotated.x; p[1]=anchor[1]-rotated.y; p[2]=anchor[2]-rotated.z;
      }, physics.size());
   }
}
