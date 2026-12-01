package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll")
@PrefixGameTestTemplate(false)
public final class DismembermentGameTests {
   @GameTest(template="empty5x5", timeoutTicks=70,batch="enabled_features")
   public static void swordHeadHitKillsOnceWithOriginalDamageSource(GameTestHelper helper) {
      for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
      Zombie mob=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,3));
      Zombie attacker=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,1));
      mob.setNoAi(true);attacker.setNoAi(true);
      attacker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
         new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
      helper.runAfterDelay(5,()->{
         var host=BodyManager.ensure(mob,helper.getLevel());
         double[] head=host.body.headMc();
         var eye=attacker.getEyePosition();
         double dx=head[0]-eye.x,dy=head[1]-eye.y,dz=head[2]-eye.z;
         attacker.setYRot((float)Math.toDegrees(Math.atan2(-dx,dz)));
         attacker.setXRot((float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));
         mob.hurt(helper.getLevel().damageSources().mobAttack(attacker),8);
         helper.assertTrue(!mob.isAlive(),"nonlethal sword damage did not become lethal after head cut");
      });
      helper.runAfterDelay(25,()->{
         var corpses=helper.getLevel().getEntitiesOfClass(RagdollEntity.class,mob.getBoundingBox().inflate(3),
            c->c.isCorpse() && c.physicsBody()!=null && (c.physicsBody().severedMask()&1)!=0);
         helper.assertTrue(corpses.size()==1,"head hit must produce exactly one headless corpse");
         helper.succeed();
      });
   }
   @GameTest(template="empty5x5", timeoutTicks=70,batch="enabled_features")
   public static void severingHeadImmediatelyKillsAndTransfersToCorpse(GameTestHelper helper) {
      for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
      Zombie mob=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));
      mob.setNoAi(true);
      helper.runAfterDelay(5,()->{
         helper.assertTrue(Dismemberment.cut(mob,0),"head cut failed");
         helper.assertTrue(!mob.isAlive(),"decapitated mob is still alive");
         helper.assertTrue(!Dismemberment.cut(mob,0),"dead host can be cut again");
      });
      helper.runAfterDelay(30,()->{
         var corpses=helper.getLevel().getEntitiesOfClass(RagdollEntity.class,mob.getBoundingBox().inflate(3),
            c->c.isCorpse() && c.physicsBody()!=null && (c.physicsBody().severedMask()&1)!=0);
         helper.assertTrue(corpses.size()==1,"expected one headless corpse");
         helper.assertTrue(corpses.get(0).physicsBody().finite(),"invalid decapitated physics");
         helper.succeed();
      });
   }
   @GameTest(template="empty5x5", timeoutTicks=100,batch="enabled_features")
   public static void livingCutsSurviveEntityNbtReloadAndDeath(GameTestHelper helper) {
      for(int x=0;x<5;x++) for(int z=0;z<5;z++) helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
      Zombie original=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));
      original.setNoAi(true);original.setPersistenceRequired();
      original.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,
         new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
      Zombie[] loaded=new Zombie[1];
      helper.runAfterDelay(5,()->{
         helper.assertTrue(Dismemberment.cut(original,2),"first cut failed");
         helper.assertTrue(Dismemberment.cut(original,6),"second cut failed");
      });
      helper.runAfterDelay(45,()->{
         // Exercise the periodic snapshot and Minecraft's actual entity NBT codec.
         CompoundTag tag=original.saveWithoutId(new CompoundTag());
         var poses=original.getPersistentData().getList(Dismemberment.KEY+"Pose",Tag.TAG_DOUBLE);
         helper.assertTrue(!poses.isEmpty(),"no periodic detached-pose snapshot");
         double[] expected=new double[poses.size()];
         for(int i=0;i<expected.length;i++)expected[i]=poses.getDouble(i);
         original.discard();
         Zombie restored=new Zombie(EntityType.ZOMBIE,helper.getLevel());
         restored.load(tag);restored.setUUID(java.util.UUID.randomUUID());
         helper.getLevel().addFreshEntity(restored);loaded[0]=restored;
         var host=BodyManager.ensure(restored,helper.getLevel());
         helper.assertTrue(host!=null,"reloaded host missing");
         helper.assertTrue(host.body.severedMask()==((3<<2)|(3<<6)),"lost missing-limb mask");
         double[] actual=host.body.saveDetachedState();
         helper.assertTrue(actual.length==expected.length,"snapshot length changed");
         for(int i=0;i<actual.length;i++) helper.assertTrue(Math.abs(actual[i]-expected[i])<1e-4,
            "NBT reload changed detached state at "+i);
      });
      helper.runAfterDelay(50,()->loaded[0].hurt(helper.getLevel().damageSources().generic(),1000));
      helper.runAfterDelay(55,()->{
         var corpses=helper.getLevel().getEntitiesOfClass(RagdollEntity.class,loaded[0].getBoundingBox().inflate(2),RagdollEntity::isCorpse);
         helper.assertTrue(corpses.stream().anyMatch(c->c.physicsBody()!=null
            && c.physicsBody().severedMask()==((3<<2)|(3<<6)) && c.physicsBody().finite()),
            "reloaded cuts did not survive death");
         helper.succeed();
      });
   }
}
