package dev.ragdoll.forge.body;

import dev.ragdoll.forge.FeatureOptions;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_animation")
@PrefixGameTestTemplate(false)
public final class LocomotionReactionGameTests {
    private static boolean previous;
    @BeforeBatch(batch="locomotion_reaction")
    public static void enable(net.minecraft.server.level.ServerLevel level) {
        previous=FeatureOptions.ANIMATED_LOCOMOTION.get();FeatureOptions.ANIMATED_LOCOMOTION.set(true);
    }
    @AfterBatch(batch="locomotion_reaction")
    public static void restore(net.minecraft.server.level.ServerLevel level) {FeatureOptions.ANIMATED_LOCOMOTION.set(previous);}

    @GameTest(template="empty5x5",timeoutTicks=60,batch="locomotion_reaction")
    public static void arrowHitsAnimatedArmOutsideVanillaBoxWithoutLaunchingHost(GameTestHelper helper) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var mob=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));mob.setNoAi(true);
        helper.runAfterDelay(3,()->{
            helper.assertTrue(!BodyManager.hasBody(mob),"idle animated host allocated physics");
            mob.setYRot(0);mob.yBodyRot=mob.yBodyRotO=0;
            var pose=BodyManager.bloodPose(mob);
            int part=dev.ragdoll.physics.Skeleton.R_UARM, offset=part*7;
            double[] local=new double[3];
            for(int axis=0;axis<3;axis++)local[axis]=(dev.ragdoll.physics.Skeleton.LMIN[part][axis]+dev.ragdoll.physics.Skeleton.LMAX[part][axis])*.5;
            var rotated=dev.ragdoll.pose.M.rot(java.util.Arrays.copyOfRange(pose,offset+3,offset+7),local);
            var centre=new Vec3(pose[offset]+rotated[0],pose[offset+1]+rotated[1],pose[offset+2]+rotated[2]);
            var from=centre.add(0,0,-1.5);var to=centre.add(0,0,1.5);
            helper.assertTrue(mob.getBoundingBox().clip(from,to).isEmpty(),"test ray crossed vanilla box");
            helper.assertTrue(BodyManager.projectileContact(mob,from,to)!=null,"animated arm was excluded from limb hit testing");
            var arrow=new net.minecraft.world.entity.projectile.Arrow(helper.getLevel(),from.x,from.y,from.z);
            arrow.setNoGravity(true);arrow.setDeltaMovement(0,0,.8);helper.getLevel().addFreshEntity(arrow);
        });
        helper.runAfterDelay(14,()->{
            try {
                helper.assertTrue(mob.getHealth()<mob.getMaxHealth(),"arrow passed through the animated arm");
                helper.assertTrue(BodyManager.hasBody(mob),"arm hit did not hand off to physics");
                helper.assertTrue(mob.getY()<helper.absolutePos(new BlockPos(2,1,2)).getY()+1,"arm hit launched the host");
                helper.succeed();
            } finally { mob.discard(); }
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=60,batch="locomotion_reaction")
    public static void pursuingZombieKeepsPhysicalArmsInAnimationMode(GameTestHelper helper) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var zombie=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,1));zombie.setNoAi(true);
        var target=helper.spawn(EntityType.VILLAGER,new BlockPos(2,1,3));target.setNoAi(true);
        // NoAI skips travel, so the fixture must establish its ground contact explicitly.
        zombie.setOnGround(true);
        zombie.setTarget(target);
        helper.runAfterDelay(8,()->{
            try {
                helper.assertTrue(BodyManager.hasBody(zombie),"pursuit stayed in fixed animation");
                var host=BodyManager.ensure(zombie,helper.getLevel());
                helper.assertTrue(host.body.aiming(),"zombie did not physically reach");
                BodyManager.meleeAttack(zombie,target);
                helper.assertTrue(host.attackSwingUntil==0,"a second single-arm attack was started");
                helper.assertTrue(host.body.finite(),"physical attack broke the rig");
                helper.succeed();
            } finally { zombie.discard(); target.discard(); }
        });
    }
}
