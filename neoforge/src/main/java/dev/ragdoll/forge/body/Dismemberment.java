package dev.ragdoll.forge.body;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.forge.DismembermentOptions.Trigger;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid="activeragdoll")
public final class Dismemberment {
   public static final String KEY="ActiveRagdollSevered";
   private static final int[] LIMBS = {Skeleton.R_UARM, Skeleton.L_UARM, Skeleton.R_THIGH, Skeleton.L_THIGH};
   static final double EXTREME_IMPACT_SPEED = 27;
   private static final java.util.Map<NmBody, Integer> LAST_IMPACT_CUT = new java.util.WeakHashMap<>();
   private Dismemberment() {}
   static void save(Mob mob,dev.ragdoll.nm.NmBody body) {
      if(body.severedMask()==0)return;
      var values=new net.minecraft.nbt.ListTag();
      for(double value:body.saveDetachedState()) values.add(net.minecraft.nbt.DoubleTag.valueOf(value));
      mob.getPersistentData().put(KEY+"Pose",values);
   }
   static void restore(Mob mob,dev.ragdoll.nm.NmBody body) {
      var values=mob.getPersistentData().getList(KEY+"Pose",net.minecraft.nbt.Tag.TAG_DOUBLE);
      double[] saved=new double[values.size()];for(int i=0;i<saved.length;i++)saved[i]=values.getDouble(i);
      body.restoreDetachedState(mob.getPersistentData().getInt(KEY),saved);
   }
   /** Classic melee uses the confirmed hit part when experimental blade contact is off. */
   static void hit(Mob mob,DamageSource source,float damage,Wounds.Entry contact) {
      if(!DismembermentOptions.enabled(Trigger.BLADE) || damage<6
         || !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
              || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))
         || !(source.getDirectEntity() instanceof LivingEntity attacker)
         || !(attacker.getMainHandItem().getItem() instanceof SwordItem || attacker.getMainHandItem().getItem() instanceof AxeItem)) return;
      if (contact != null && contact.part() != Skeleton.BODY) {
         cut(mob, contact.part() == Skeleton.HEAD ? Skeleton.HEAD : contact.part() & ~1, source);
      }
   }

   public static boolean cut(Mob mob,int part) { return cut(mob,part,null); }

   static boolean cut(Mob mob,int part,DamageSource ongoingHit) {
      return cut(mob,part,ongoingHit,null);
   }

   static boolean cut(Mob mob,int part,DamageSource ongoingHit,Wounds.Entry incision) {
      if(!DismembermentOptions.enabled(Trigger.BLADE) || !BodyManager.detachedContactsSupported()
         || !HostTypes.eligible(mob) || mob.isRemoved() || ongoingHit == null && !mob.isAlive()
         || !(mob.level() instanceof ServerLevel level)) return false;
      var host=BodyManager.ensure(mob,level);if(host==null)return false;
      if(part!=0 && part!=2 && part!=4 && part!=6 && part!=8 || (host.body.severedMask()&(1<<part))!=0) return false;
      host.react();
      if(!(part==0?host.body.severHead():host.body.severLimb(part)))return false;

      recordCut(mob, host.body, part,incision);
      if(part==0) {
         mob.setHealth(0);
         // During hurt(), vanilla will run death with the original attacker/source.
         // The admin command has no enclosing hurt call and must finish death here.
         if(ongoingHit==null) mob.die(level.damageSources().genericKill());
      }
      return true;
   }

   /** Select one exposed limb near the detonation, using the rendered joint positions. */
   static void blast(Entity owner, NmBody body, Vec3 center, float radius) {
      if (!DismembermentOptions.enabled(Trigger.EXPLOSION) || !BodyManager.detachedContactsSupported()
          || !Float.isFinite(radius) || radius <= 0) return;
      if (owner instanceof LivingEntity living && living.isInvulnerable()) return;
      double reach = Math.min(2.5, radius * 0.55);
      double best = reach * reach;
      int selected = -1;
      double[] state = body.renderState();
      for (int limb : LIMBS) {
         if ((body.severedMask() & (1 << limb)) != 0) continue;
         double scale = body.size().part(limb) / 16;
         double[] pivot = Skeleton.JOINT_CENTER[limb];
         double[] position = Bleeding.world(state, limb,
                 new double[]{-pivot[0] * scale, -pivot[1] * scale, pivot[2] * scale});
         Vec3 joint = new Vec3(position[0], position[1], position[2]);
         double distance = center.distanceToSqr(joint);
         if (distance < best && owner.level().clip(new ClipContext(center, joint,
                 ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS) {
            best = distance;
            selected = limb;
         }
      }
      if (selected >= 0 && body.severLimb(selected)) recordCut(owner, body, selected);
   }

   static void impact(Entity owner, NmBody body, int contactPart, Vec3 point, double speed) {
      if (speed < EXTREME_IMPACT_SPEED || !DismembermentOptions.enabled(Trigger.IMPACT)
          || !BodyManager.detachedContactsSupported() || body.ticks - LAST_IMPACT_CUT.getOrDefault(body, -8) < 8) return;
      int limb = contactPart >= Skeleton.R_UARM ? contactPart & ~1 : -1;
      if (limb >= 0 && (body.severedMask() & (1 << limb)) != 0) return;
      if (limb < 0) {
         double[] pose = body.renderState();
         double best = Double.POSITIVE_INFINITY;
         for (int candidate : LIMBS) {
            if ((body.severedMask() & (1 << candidate)) != 0) continue;
            int offset = candidate * 7;
            double distance = point.distanceToSqr(pose[offset], pose[offset + 1], pose[offset + 2]);
            if (distance < best) {
               best = distance;
               limb = candidate;
            }
         }
      }
      if (limb >= 0 && body.severLimb(limb)) {
         LAST_IMPACT_CUT.put(body, body.ticks);
         recordCut(owner, body, limb);
      }
   }

   private static void recordCut(Entity owner, NmBody body, int part) {
      recordCut(owner,body,part,null);
   }

   private static void recordCut(Entity owner,NmBody body,int part,Wounds.Entry incision) {
      owner.getPersistentData().putInt(KEY, body.severedMask());
      if (owner instanceof Mob mob) {
         BladeContact.clear(mob);
         Duels.interrupt(mob);
         applyToMob(mob, body, part);
         save(mob, body);
      }
      Bleeding.sever(owner,body,part,incision);
      if (owner.level() instanceof ServerLevel sl) PhysicsSounds.dismember(sl, owner.position());
      BodyIO.sendState(owner, body.renderState());
   }

   private static void applyToMob(Mob mob, NmBody body, int part) {
      mob.stopUsingItem();mob.getNavigation().stop();
      if (part == Skeleton.R_UARM || part == Skeleton.L_UARM) LimbInjuries.update(mob, body);
   }
   @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
      event.getDispatcher().register(Commands.literal("ragdollsever").requires(s->s.hasPermission(2))
         .then(Commands.argument("target",EntityArgument.entity()).then(Commands.argument("limb",StringArgumentType.word())
         .suggests((context,builder)->net.minecraft.commands.SharedSuggestionProvider.suggest(new String[]{"head","right_arm","left_arm","right_leg","left_leg"},builder))
         .executes(context->{int part=switch(StringArgumentType.getString(context,"limb")){case "head"->0;case "right_arm"->2;case "left_arm"->4;case "right_leg"->6;case "left_leg"->8;default->-1;};
            return part>=0 && EntityArgument.getEntity(context,"target") instanceof Mob mob && cut(mob,part)?1:0;}))));
   }
}
