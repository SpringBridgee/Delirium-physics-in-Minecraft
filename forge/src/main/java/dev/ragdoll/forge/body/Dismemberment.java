package dev.ragdoll.forge.body;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.forge.DismembermentOptions.Mode;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid="activeragdoll")
public final class Dismemberment {
   public static final String KEY="ActiveRagdollSevered";
   private static final int[] LIMBS = {Skeleton.R_UARM, Skeleton.L_UARM, Skeleton.R_THIGH, Skeleton.L_THIGH};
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
   static void hit(Mob mob,DamageSource source,float damage,Wounds.Entry contact) {
      if(DismembermentOptions.mode() != Mode.ON || damage<6
         || !(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
              || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))
         || !(source.getDirectEntity() instanceof LivingEntity attacker)
         || !(attacker.getMainHandItem().getItem() instanceof SwordItem || attacker.getMainHandItem().getItem() instanceof AxeItem)) return;
      if (contact != null && contact.part() != Skeleton.BODY) {
         cut(mob, contact.part() == Skeleton.HEAD ? Skeleton.HEAD : contact.part() & ~1, source);
      }
   }
   public static boolean cut(Mob mob,int part) { return cut(mob,part,null); }

   private static boolean cut(Mob mob,int part,DamageSource ongoingHit) {
      if(DismembermentOptions.mode() != Mode.ON || !BodyManager.detachedContactsSupported()
         || !HostTypes.eligible(mob) || mob.isRemoved() || ongoingHit == null && !mob.isAlive()
         || !(mob.level() instanceof ServerLevel level)) return false;
      var host=BodyManager.ensure(mob,level);if(host==null)return false;
      if(part!=0 && part!=2 && part!=4 && part!=6 && part!=8 || (host.body.severedMask()&(1<<part))!=0) return false;
      host.react();
      if(!(part==0?host.body.severHead():host.body.severLimb(part)))return false;

      recordCut(mob, host.body, part);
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
      if (DismembermentOptions.mode() == Mode.OFF || !BodyManager.detachedContactsSupported()
          || !Float.isFinite(radius) || radius <= 0 || owner.ignoreExplosion()) return;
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

   private static void recordCut(Entity owner, NmBody body, int part) {
      owner.getPersistentData().putInt(KEY, body.severedMask());
      if (owner instanceof Mob mob) {
         applyToMob(mob, body, part);
         save(mob, body);
      }
      Bleeding.sever(owner, body, part);
      BodyIO.sendState(owner, body.renderState());
   }

   private static void applyToMob(Mob mob, NmBody body, int part) {
      mob.stopUsingItem();mob.getNavigation().stop();
      if(part==2 || part==4) {
         boolean left=part==4;
         EquipmentSlot slot=(mob.getMainArm()==HumanoidArm.LEFT)==left?EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND;
         var item=mob.getItemBySlot(slot);
         if(!item.isEmpty()){mob.spawnAtLocation(item.copy());mob.setItemSlot(slot,net.minecraft.world.item.ItemStack.EMPTY);}
         // Bow/crossbow need both arms; drop them even when the string hand was lost.
         for(EquipmentSlot hand:new EquipmentSlot[]{EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND}) {
            var held=mob.getItemBySlot(hand);
            if(held.getItem() instanceof net.minecraft.world.item.BowItem || held.getItem() instanceof net.minecraft.world.item.CrossbowItem) {
               mob.spawnAtLocation(held.copy());mob.setItemSlot(hand,net.minecraft.world.item.ItemStack.EMPTY);
            }
         }
         if((body.severedMask()&0x3c)!=0x3c && slot==EquipmentSlot.MAINHAND) {
            var remaining=mob.getOffhandItem().copy();mob.setItemSlot(EquipmentSlot.OFFHAND,net.minecraft.world.item.ItemStack.EMPTY);
            mob.setLeftHanded(!left);mob.setItemSlot(EquipmentSlot.MAINHAND,remaining);
         }
      }
   }
   @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
      event.getDispatcher().register(Commands.literal("ragdollsever").requires(s->s.hasPermission(2))
         .then(Commands.argument("target",EntityArgument.entity()).then(Commands.argument("limb",StringArgumentType.word())
         .suggests((context,builder)->net.minecraft.commands.SharedSuggestionProvider.suggest(new String[]{"head","right_arm","left_arm","right_leg","left_leg"},builder))
         .executes(context->{int part=switch(StringArgumentType.getString(context,"limb")){case "head"->0;case "right_arm"->2;case "left_arm"->4;case "right_leg"->6;case "left_leg"->8;default->-1;};
            return part>=0 && EntityArgument.getEntity(context,"target") instanceof Mob mob && cut(mob,part)?1:0;}))));
   }
}
