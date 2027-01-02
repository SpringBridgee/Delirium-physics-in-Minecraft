package dev.ragdoll.forge.body;

import dev.ragdoll.forge.AnimationOptions;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_animation")
@PrefixGameTestTemplate(false)
public final class LocomotionReactionGameTests {
    private static boolean previous;

    @GameTest(template="walkway", templateNamespace="activeragdoll", timeoutTicks=95, batch="pursuit_arrow")
    public static void arrowReversesAnApproachingZombie(GameTestHelper h) {
        pursuingArrow(h, 2.5, 0, 0);
    }

    @GameTest(template="walkway", templateNamespace="activeragdoll", timeoutTicks=95, batch="pursuit_arrow")
    public static void highArrowDoesNotSnapTheHeadForward(GameTestHelper h) {
        pursuingArrow(h, 3, .27, 0);
    }

    @GameTest(template="walkway", templateNamespace="activeragdoll", timeoutTicks=95, batch="pursuit_arrow")
    public static void punchDoesNotSnapTheBodyBackToPursuit(GameTestHelper h) {
        pursuingArrow(h, 2.5, 0, 1);
    }

    private static void pursuingArrow(GameTestHelper h, double speed, double height, int punch) {
        for (int x=0; x<5; x++) for (int z=0; z<=12; z++) h.setBlock(new BlockPos(x,0,z), Blocks.STONE);
        var mob = h.spawn(EntityType.ZOMBIE, new BlockPos(2,1,3));
        mob.setBaby(false);
        mob.goalSelector.removeAllGoals(goal -> true);
        mob.targetSelector.removeAllGoals(goal -> true);
        mob.setYRot(0);
        mob.setYHeadRot(0);
        mob.setYBodyRot(0);
        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        var shooter = h.spawnWithNoFreeWill(EntityType.SKELETON, new BlockPos(2,1,9));
        mob.setTarget(shooter);
        var start = mob.position();
        h.walkTo(mob, new BlockPos(2,1,8), 1);
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(mob.onGround() && mob.getZ() - start.z > .45 && mob.getZ() > mob.zOld
                    && BodyManager.usesPhysicalWalking(mob) && BodyManager.ensure(mob,h.getLevel()).body.partialActive(),
                    "not approaching under upper-body control");
        }).thenExecute(() -> {
            var host = BodyManager.ensure(mob,h.getLevel());
            var body = host.body;
            double z = mob.getZ(), floor = mob.getY();
            var chest = BodyManager.drawnChest(mob);
            var bow = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW);
            if (punch > 0) bow.enchant(h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.PUNCH), punch);
            var arrow = new net.minecraft.world.entity.projectile.Arrow(h.getLevel(), shooter, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), bow);
            arrow.setPos(chest.x, chest.y + height, chest.z + 1.6);
            arrow.setDeltaMovement(0, 0, -speed);
            h.getLevel().addFreshEntity(arrow);
            arrow.tick();
            h.assertTrue(mob.getHealth() < mob.getMaxHealth() && !body.partialActive(), "arrow failed to release pursuit");
            // The vanilla hitbox can advance normally while the head jumps half a block in one tick.
            // Follow the physical pose through the transition out of the initial 12-tick backstep.
            boolean ordinaryChestHit = height == 0 && punch == 0;
            int duration = ordinaryChestHit ? 50 : 25;
            double[] head = new double[duration+1], pelvis = new double[duration+1];
            head[0] = body.headCenterMc()[2];
            pelvis[0] = body.hipsMc()[2];
            for (int i = 1; i <= duration; i++) {
                int tick = i;
                h.runAfterDelay(tick, () -> {
                    h.assertTrue(BodyManager.hasBody(mob) && BodyManager.ensure(mob,h.getLevel()) == host,
                            "lost the original body at " + tick);
                    head[tick] = body.headCenterMc()[2];
                    pelvis[tick] = body.hipsMc()[2];
                    double advance = head[tick] - head[tick-1];
                    h.assertTrue(advance < .25 && pelvis[tick] - pelvis[tick-1] < .2
                                    && Math.abs(mob.getZ() - pelvis[tick]) < .08,
                            "pursuit snapped forward at " + tick + ", head advance=" + advance);
                    if (tick == 12) {
                        double retreat = z - Math.max(mob.getZ(),pelvis[tick]);
                        h.assertTrue(retreat > .45 && Math.abs(mob.getY()-floor) < .03
                                        && (height != 0 || host.reachingForWound()) && !body.partialActive() && !body.fallen(),
                                "pursuit swallowed backstep or wound reach, retreat=" + retreat + ", lift=" + (mob.getY()-floor));
                    }
                    if (tick == duration) {
                        if (ordinaryChestHit) h.assertTrue(host.locomotion && !body.fallen() && mob.getZ() > z,
                                "zombie never resumed pursuit after an ordinary hit");
                        h.succeed();
                    }
                });
            }
        });
    }

    @BeforeBatch(batch="locomotion_reaction")
    public static void enable(net.minecraft.server.level.ServerLevel level) {
        previous=AnimationOptions.ENABLED.get();AnimationOptions.ENABLED.set(true);
    }
    @AfterBatch(batch="locomotion_reaction")
    public static void restore(net.minecraft.server.level.ServerLevel level) {AnimationOptions.ENABLED.set(previous);}

    @GameTest(template="empty5x5",timeoutTicks=60,batch="locomotion_reaction")
    public static void arrowHitsAnimatedArmOutsideVanillaBoxWithoutLaunchingHost(GameTestHelper helper) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var mob=helper.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));mob.setNoAi(true);mob.setBaby(false);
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
            var arrow=new net.minecraft.world.entity.projectile.Arrow(helper.getLevel(),from.x,from.y,from.z, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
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
                helper.assertTrue(host.body.partialActive(),"zombie did not use native upper-body control");
                BodyManager.meleeAttack(zombie,target);
                helper.assertTrue(host.attackSwingUntil==0,"a second single-arm attack was started");
                helper.assertTrue(host.body.finite(),"physical attack broke the rig");
                helper.succeed();
            } finally { zombie.discard(); target.discard(); }
        });
    }
}
