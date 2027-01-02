package dev.ragdoll.forge.body;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_ascent")
@PrefixGameTestTemplate(false)
public class FullBlockAscentGameTests {
    // HYW has its own combat orders and arrival distance, independent of vanilla goals.
    // Keep fire from adjacent tests out of these navigation lanes.
    private static void prepareWalker(GameTestHelper helper, Mob mob, int width) {
        mob.removeFreeWill();
        for (int x : new int[]{-1, width}) for (int y = 1; y <= 7; y++) for (int z = 0; z <= 13; z++) {
            helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        if (mob.getType() == EntityType.ZOMBIE || mob.getType() == EntityType.SKELETON) return;
        try {
            var strategy = Class.forName("ydmsama.hundred_years_war.main.entity.utils.AttackStrategy");
            mob.getClass().getMethod("setAttackStrategy", strategy).invoke(mob, strategy.getField("CEASE_FIRE").get(null));
            mob.getClass().getMethod("setArrivalDistance", double.class).invoke(mob, .3);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot isolate the mercenary navigation test", error);
        }
    }

    private static void walkCourse(GameTestHelper helper, Mob mob, BlockPos end) {
        helper.walkTo(mob, end, 1);
        BlockPos goal = helper.absolutePos(end);
        // A soldier can cancel the vanilla path to face a target. Reissue the same
        // destination, leaving the entire route and each step to navigation and physics.
        helper.onEachTick(() -> {
            if (mob.tickCount % 10 == 0 && mob.getNavigation().isDone() && mob.getZ() < goal.getZ()) {
                mob.getNavigation().moveTo(goal.getX() + .5, goal.getY(), goal.getZ() + .5, 1);
            }
        });
    }

    @GameTest(template="walkway", timeoutTicks=320)
    public static void zombieClimbsThreeFullBlocks(GameTestHelper helper) {
        climb(helper, EntityType.ZOMBIE, false);
    }

    // Isolate the armed climb from projectile tests and other AI targets.
    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=320, batch="mercenary_ascent")
    public static void mercenaryClimbsThreeFullBlocks(GameTestHelper helper) {
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "Hundred Years War mercenary is required");
        climb(helper, type, false);
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=320)
    public static void mercenaryDescendsStoneStairs(GameTestHelper helper) {
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "Hundred Years War mercenary is required");
        climb(helper, type, true);
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=300)
    public static void mercenaryCrossesSlabsCarpetAndPassesFence(GameTestHelper helper) {
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "Hundred Years War mercenary is required");
        for (int z = 0; z < 13; z++) for (int x = 0; x < 9; x++) {
            helper.setBlock(new BlockPos(x,0,z), Blocks.STONE);
            var block = z == 3 || z == 4 ? Blocks.STONE_SLAB : z == 6 ? Blocks.WHITE_CARPET :
                    z == 8 && x == 4 ? Blocks.OAK_FENCE : Blocks.AIR;
            helper.setBlock(new BlockPos(x,1,z), block);
            for (int y = 2; y <= 7; y++) helper.setBlock(new BlockPos(x,y,z), Blocks.AIR);
        }
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(4,1,1));
        prepareWalker(helper, mob, 9);
        var end = new BlockPos(4,1,11);
        var fence = helper.absolutePos(new BlockPos(4,1,8));
        walkCourse(helper, mob, end);
        boolean[] seen = new boolean[4];
        helper.onEachTick(() -> {
            if (BodyManager.usesPhysicalWalking(mob)) {
                seen[0] = true;
                var rig = BodyManager.ensure(mob, helper.getLevel()).body;
                if (rig.fallen() || mob.getDeltaMovement().y > .2) helper.fail("fell or jumped on partial block", mob);
                int z = mob.blockPosition().getZ() - fence.getZ() + 8;
                if (z == 3 || z == 4) seen[1] |= Math.abs(mob.getY() - fence.getY() - .5) < .02;
                if (z == 6) seen[2] |= Math.abs(mob.getY() - fence.getY() - .0625) < .02;
                if (z == 8) seen[3] |= Math.abs(mob.getX() - fence.getX() - .5) > .6;
                if (z >= 11 && mob.onGround() && seen[1] && seen[2] && seen[3]) helper.succeed();
            } else if (seen[0]) helper.fail("lost physical walking", mob);
        });
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=300)
    public static void mercenaryApproachesGlassPaneRow(GameTestHelper helper) {
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "Hundred Years War mercenary is required");
        for (int z = 0; z < 13; z++) for (int x = 0; x < 9; x++) {
            helper.setBlock(new BlockPos(x,0,z), Blocks.STONE);
            var block = z == 3 || z == 4 ? Blocks.STONE_SLAB : z == 6 ? Blocks.WHITE_CARPET :
                    z == 8 && x >= 3 && x <= 5 ? Blocks.GLASS_PANE : Blocks.AIR;
            helper.setBlock(new BlockPos(x,1,z), block);
            for (int y = 2; y <= 7; y++) helper.setBlock(new BlockPos(x,y,z), Blocks.AIR);
        }
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(4,1,1));
        prepareWalker(helper, mob, 9);
        var end = new BlockPos(4,1,11);
        var fence = helper.absolutePos(new BlockPos(4,1,8));
        walkCourse(helper, mob, end);
        boolean[] seen = new boolean[4];
        helper.onEachTick(() -> {
            if (BodyManager.usesPhysicalWalking(mob)) {
                seen[0] = true;
                var rig = BodyManager.ensure(mob, helper.getLevel()).body;
                if (rig.fallen()) helper.fail("fell at glass pane row", mob);
                int z = mob.blockPosition().getZ() - fence.getZ() + 8;
                if (z == 3 || z == 4) seen[1] |= Math.abs(mob.getY() - fence.getY() - .5) < .02;
                if (z == 6) seen[2] |= Math.abs(mob.getY() - fence.getY() - .0625) < .02;
                if (Math.abs(mob.getZ() - fence.getZ() - .5) < .25) {
                    helper.assertTrue(Math.abs(mob.getX() - fence.getX() - .5) > 1.5
                            && mob.getY() < fence.getY() + .2, "did not go around pane row at ground level");
                    seen[3] = true;
                }
                if (z >= 11 && mob.onGround() && seen[1] && seen[2] && seen[3]) helper.succeed();
            } else if (seen[0]) helper.fail("lost physical walking", mob);
        });
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=300, batch="slab_stairs")
    public static void mercenaryWalksUpSixHalfSteps(GameTestHelper helper) {
        walkSixHalfSteps(helper, false);
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=300, batch="slab_stairs")
    public static void mercenaryWalksDownSixHalfSteps(GameTestHelper helper) {
        walkSixHalfSteps(helper, true);
    }

    private static void walkSixHalfSteps(GameTestHelper helper, boolean descending) {
        for (int z = 0; z <= 12; z++) {
            int steps = Math.max(0, Math.min(6, z - 2));
            if (descending) steps = 6 - steps;
            for (int x = 0; x < 5; x++) {
                for (int y = 0; y <= 6; y++) helper.setBlock(new BlockPos(x,y,z), y <= steps / 2 ? Blocks.STONE : Blocks.AIR);
                if (steps % 2 == 1) helper.setBlock(new BlockPos(x,steps / 2 + 1,z), Blocks.STONE_SLAB);
            }
        }
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "mercenary required");
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(2,descending ? 4 : 1,1));
        prepareWalker(helper, mob, 5);
        var end = new BlockPos(2, descending ? 1 : 4, 11);
        var finish = helper.absolutePos(end);
        walkCourse(helper, mob, end.south());
        boolean[] walking = {false};
        int[] stable = {0};
        helper.onEachTick(() -> {
            boolean physical = BodyManager.usesPhysicalWalking(mob);
            if (descending && walking[0] && !physical) helper.fail("lost physical walking during descent", mob);
            if (physical) {
                walking[0] = true;
                if (descending && BodyManager.ensure(mob, helper.getLevel()).body.fallen()) helper.fail("fell on descent", mob);
            }
            if (mob.getDeltaMovement().y > .2) helper.fail("jumped on half-step staircase", mob);
            if (physical && mob.onGround()
                    && Math.abs(mob.getY() - finish.getY()) < .02
                    && mob.getZ() >= finish.getZ() - .5) {
                if (++stable[0] >= (descending ? 12 : 1)) helper.succeed();
            } else stable[0] = 0;
        });
    }

    @GameTest(template="walkway", timeoutTicks=220, batch="wall_aim")
    public static void skeletonMovesAlongWallWhileAiming(GameTestHelper helper) {
        walkAlongWall(helper, EntityType.SKELETON);
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template="walkway", timeoutTicks=220, batch="wall_aim")
    public static void mercenaryMovesAlongWallWhileAiming(GameTestHelper helper) {
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != EntityType.PIG, "mercenary required");
        walkAlongWall(helper, type);
    }

    private static void walkAlongWall(GameTestHelper helper, EntityType<?> type) {
        for (int z=0; z<=12; z++) for (int x=1; x<=4; x++) {
            helper.setBlock(new BlockPos(x,0,z), Blocks.STONE);
            for (int y=1; y<=3; y++) helper.setBlock(new BlockPos(x,y,z), x == 1 ? Blocks.STONE : Blocks.AIR);
        }
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(2,1,1));
        prepareWalker(helper, mob, 5);
        mob.setPos(mob.getX()-.17, mob.getY(), mob.getZ());
        var target = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3,1,12));
        target.setInvulnerable(true);
        if (mob instanceof net.minecraft.world.entity.monster.Skeleton) {
            mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
            mob.removeFreeWill(); // Equipping a skeleton bow reinstalls its ranged AI goal.
            mob.setTarget(target);
            mob.setAggressive(true);
        } else equipGunner(mob,target);
        walkCourse(helper, mob, new BlockPos(2,1,10));
        int[] aimed = {0};
        helper.onEachTick(() -> {
            if (!BodyManager.usesPhysicalWalking(mob)) return;
            var rig = BodyManager.ensure(mob,helper.getLevel()).body;
            if (rig.aiming()) aimed[0]++;
            helper.assertFalse(mob.isInWall(), "ranged host inside wall");
            for (var collision : helper.getLevel().getBlockCollisions(mob, mob.getBoundingBox().deflate(.01))) {
                helper.fail("host footprint " + mob.getBoundingBox() + " embedded in " + collision.bounds(), mob);
            }
            helper.assertTrue(rig.hipsMc()[0] >= helper.absolutePos(new BlockPos(2,1,1)).getX() + .13, "pelvis inside wall");
            if (aimed[0] >= 5 && mob.getZ() >= helper.absolutePos(new BlockPos(2,1,7)).getZ()) helper.succeed();
        });
    }

    private static void climb(GameTestHelper helper, EntityType<?> type, boolean descending) {
        for (int z = 0; z <= 12; z++) {
            int height = Math.min(3, Math.max(0, z - 2));
            if (descending) height = 3 - height;
            for (int x = 0; x < 9; x++) {
                for (int y = 0; y <= height + 3; y++)
                    helper.setBlock(new BlockPos(x,y,z), y <= height ? Blocks.STONE : Blocks.AIR);
                if (descending && z >= 3 && z <= 5) helper.setBlock(new BlockPos(x,height+1,z),
                        Blocks.STONE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING,
                                net.minecraft.core.Direction.NORTH));
            }
        }
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(4,descending ? 4 : 1,1));
        prepareWalker(helper, mob, 9);
        if (mob instanceof net.minecraft.world.entity.monster.Zombie zombie) zombie.setBaby(false);
        if (type != EntityType.ZOMBIE) {
            var target = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(4,descending ? 1 : 4,12));
            target.setInvulnerable(true);
            equipGunner(mob,target);
        }
        mob.setYRot(0);
        var end = new BlockPos(4,descending ? 1 : 4,11);
        walkCourse(helper, mob, end);
        boolean[] walking = {false};
        int[] stable = {0};
        helper.onEachTick(() -> {
            if (BodyManager.usesPhysicalWalking(mob)) {
                walking[0] = true;
                var rig = BodyManager.ensure(mob, helper.getLevel()).body;
                if (descending && mob.getDeltaMovement().y > .2) helper.fail("jumped descending stairs", mob);
                // Full-body keyframes own a guided jump. The native fallen flag is stale until
                // balance resumes, so verify head clearance and hip tracking throughout the arc.
                if (rig.navigationLanding()) {
                    helper.assertTrue(rig.headMc()[1] - rig.hipsMc()[1] > .55 && Math.abs(rig.hipsMc()[1] - mob.getY() - rig.standingHipHeight()) < .20, "jump lost upright pose");
                } else if (rig.fallen()) helper.fail("rig fell at " + mob.position(), mob);
            }
            else if (walking[0]) helper.fail("physical walking interrupted at " + mob.position() + ", damage=" + mob.getLastDamageSource()
                    + ", alive=" + mob.isAlive() + ", grounded=" + mob.onGround() + ", pathDone=" + mob.getNavigation().isDone(), mob);
            var top = helper.absolutePos(end);
            if (walking[0] && mob.onGround() && Math.abs(mob.getY() - top.getY()) < .02 && mob.getZ() >= top.getZ() - .5) {
                if (++stable[0] == 12) helper.succeed();
            } else stable[0] = 0;
        });
    }
    private static void equipGunner(net.minecraft.world.entity.Mob mob, net.minecraft.world.entity.LivingEntity target) {
            try {
                var integration = Class.forName("ydmsama.hundred_years_war.main.utils.TaczIntegration");
                var gun = (net.minecraft.world.item.ItemStack) integration.getMethod("createGunItemStack",
                        String.class, int.class, boolean.class).invoke(null, "tacz:g36k", 30, false);
                mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, gun);
                mob.getClass().getMethod("setHywTarget", net.minecraft.world.entity.LivingEntity.class).invoke(mob,target);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
