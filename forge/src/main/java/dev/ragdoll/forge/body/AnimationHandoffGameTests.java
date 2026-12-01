package dev.ragdoll.forge.body;

import dev.ragdoll.forge.FeatureOptions;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll")
@PrefixGameTestTemplate(false)
public final class AnimationHandoffGameTests {
    private static boolean previous;
    @BeforeBatch(batch="animated_handoff")
    public static void enable(net.minecraft.server.level.ServerLevel level) {
        previous=FeatureOptions.ANIMATED_LOCOMOTION.get();FeatureOptions.ANIMATED_LOCOMOTION.set(true);
    }
    @AfterBatch(batch="animated_handoff")
    public static void restore(net.minecraft.server.level.ServerLevel level) {FeatureOptions.ANIMATED_LOCOMOTION.set(previous);}
    @GameTest(template="empty5x5",timeoutTicks=80,batch="animated_handoff")
    public static void animationHandsPoseToPhysicsAtBothSizes(GameTestHelper helper) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var adult=helper.spawn(EntityType.ZOMBIE,new BlockPos(1,1,2));
        var baby=helper.spawn(EntityType.ZOMBIE,new BlockPos(3,1,2));baby.setBaby(true);
        adult.setNoAi(true);baby.setNoAi(true);
        helper.runAfterDelay(3,()->{
            for(var mob:java.util.List.of(adult,baby)) {
                helper.assertTrue(!BodyManager.hasBody(mob),"idle animation allocated physics");
                mob.xo=mob.getX()-.025;mob.yo=mob.getY();mob.zo=mob.getZ();
                var host=BodyManager.ensure(mob,helper.getLevel());
                helper.assertTrue(host!=null,"handoff did not create physics");
                helper.assertTrue(host.body.finite(),"nonfinite handed off pose");
                helper.assertTrue(Math.abs(host.body.hipsMc()[0]-mob.getX())<.03,"handoff displaced hips");
                helper.assertTrue(Math.abs(host.body.motionMc()[0]-.5)<.2,"handoff lost incoming velocity");
                helper.assertTrue(host.body.size()==HostTypes.size(mob),"handoff lost baby scale");
            }
            helper.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=80,batch="animated_handoff")
    public static void armedAnimationHandsBothArmsToPhysics(GameTestHelper helper) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var mob=helper.spawn(EntityType.PIGLIN,new BlockPos(2,1,2));
        mob.setNoAi(true);mob.setImmuneToZombification(true);
        mob.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CROSSBOW));
        mob.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.runAfterDelay(12,()->{
            helper.assertTrue(!BodyManager.hasBody(mob),"charging allocated native physics");
            double[] origin={Math.floor(mob.getX()),Math.floor(mob.getY()),Math.floor(mob.getZ())};
            var frame=AnimationFrames.sample(mob,origin,1);
            var expected=dev.ragdoll.nm.McRig.renderState(frame,origin,HostTypes.size(mob));
            var host=BodyManager.ensure(mob,helper.getLevel());
            helper.assertTrue(host!=null && host.body.finite(),"armed handoff failed");
            var actual=host.body.renderState();
            for(int part=2;part<=5;part++) {
                int offset=part*7;
                double dot=0;for(int k=3;k<7;k++)dot+=expected[offset+k]*actual[offset+k];
                helper.assertTrue(Math.abs(dot)>.98,"weapon arm rotated on handoff: "+part);
            }
            helper.succeed();
        });
    }
}
