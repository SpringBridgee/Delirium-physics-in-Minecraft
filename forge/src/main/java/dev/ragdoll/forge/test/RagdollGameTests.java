package dev.ragdoll.forge.test;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Wounds;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Forge wiring checks (`gradlew -p forge runGameTestServer`): hits reach the body, deaths become corpses. */
@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private RagdollGameTests() {}

    static Zombie zombieOnFloor(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        return zombie;
    }

    private static void shoot(GameTestHelper helper, Zombie zombie) {
        Arrow arrow = new Arrow(helper.getLevel(), zombie.getX() - 3, zombie.getY() + 1.4, zombie.getZ());
        arrow.setDeltaMovement(new Vec3(2.5, 0, 0));
        zombie.hurt(helper.getLevel().damageSources().arrow(arrow, null), 3);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 220)
    public static void zombieWalksOverCarpetAndDownAHalfBlock(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), z < 5 ? Blocks.STONE : Blocks.STONE_SLAB);
                if (z == 3) helper.setBlock(new BlockPos(x, 1, z), Blocks.WHITE_CARPET);
            }
        }
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        zombie.setYRot(0);
        helper.walkTo(zombie, new BlockPos(2, 1, 8), 1.0f);
        double baseY = helper.absolutePos(new BlockPos(2, 1, 1)).getY();
        double carpetZ = helper.absolutePos(new BlockPos(2, 1, 3)).getZ();
        double endZ = helper.absolutePos(new BlockPos(2, 1, 7)).getZ();
        boolean[] crossedCarpetWithBalance = {false};
        helper.onEachTick(() -> {
            if (BodyManager.walkingOnStairs(zombie)) helper.fail("shallow terrain switched to guided stairs", zombie);
            if (zombie.getZ() >= carpetZ && zombie.getZ() < carpetZ + 1 && zombie.getY() > baseY + 0.04
                    && BodyManager.hasBody(zombie)) {
                crossedCarpetWithBalance[0] = true;
            }
            if (zombie.getZ() >= endZ && Math.abs(zombie.getY() - (baseY - 0.5)) < 0.02
                    && BodyManager.hasBody(zombie) && crossedCarpetWithBalance[0]) {
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 180, batch = "walking_turn")
    public static void zombieTurnsBeforeWalkingBackAlongItsPath(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 12; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        BlockPos start = new BlockPos(2, 1, 2);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, start);
        zombie.setYRot(0);
        zombie.setYBodyRot(0);
        helper.walkTo(zombie, new BlockPos(2, 1, 9), 1.0f);
        double startZ = zombie.getZ();
        double[] turnZ = {Double.NaN};
        helper.onEachTick(() -> {
            if (!BodyManager.hasBody(zombie)) return;
            double[] pose = BodyManager.bloodPose(zombie);
            int chest = Skeleton.BODY * 7;
            double[] forward = dev.ragdoll.pose.M.rot(java.util.Arrays.copyOfRange(pose, chest + 3, chest + 7),
                    new double[]{0, 0, -1});
            double facingZ = forward[2] / Math.max(1e-6, Math.hypot(forward[0], forward[2]));
            if (Double.isNaN(turnZ[0])) {
                if (zombie.getZ() > startZ + 2.5 && facingZ > 0.75) {
                    turnZ[0] = zombie.getZ();
                    zombie.getNavigation().stop();
                    helper.walkTo(zombie, start, 1.0f);
                }
                return;
            }

            double progress = turnZ[0] - zombie.getZ();
            if (progress > 0.45 && facingZ > -0.5) {
                helper.fail("the zombie walked back " + progress + " blocks before its chest turned: " + facingZ, zombie);
            }
            if (progress > 1 && facingZ < -0.8) helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 240)
    public static void crowdedZombiesKeepWalking(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 15; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        java.util.List<Zombie> zombies = new java.util.ArrayList<>();
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(x, 1, z));
                zombie.setYRot(0);
                zombies.add(zombie);
                helper.walkTo(zombie, new BlockPos(2, 1, 13), 1.0f);
            }
        }
        double checkpoint = helper.absolutePos(new BlockPos(2, 1, 7)).getZ();
        helper.succeedWhen(() -> {
            long walking = zombies.stream().filter(zombie -> zombie.getZ() > checkpoint && BodyManager.hasBody(zombie)).count();
            helper.assertTrue(walking >= 7, "only " + walking + " of nine nearby zombies passed the checkpoint");
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 330, batch = "stair_crowd")
    public static void crowdedZombiesClimbAThreeBlockWideStairway(GameTestHelper helper) {
        var start = new java.util.ArrayList<Zombie>();
        for (int z = 0; z <= 11; z++) {
            int height = Math.min(3, Math.max(0, z - 3));
            for (int x = 0; x < 5; x++) {
                if (x == 0 || x == 4) {
                    for (int y = 0; y <= height + 2; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                } else {
                    for (int y = 0; y <= height; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                    for (int y = height + 1; y <= height + 3; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                    if (z >= 4 && z <= 6) helper.setBlock(new BlockPos(x, height, z),
                            Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
                }
            }
        }
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(x, 1, z));
                zombie.setYRot(0);
                start.add(zombie);
                helper.walkTo(zombie, new BlockPos(2, 4, 10), 1.0f);
            }
        }
        BlockPos top = helper.absolutePos(new BlockPos(2, 4, 8));
        helper.succeedWhen(() -> {
            long passed = start.stream().filter(zombie -> zombie.getY() >= top.getY() - 0.05
                    && zombie.getZ() > top.getZ() && BodyManager.hasBody(zombie)).count();
            helper.assertTrue(passed >= 5, "only " + passed + " of nine physical zombies cleared the stairs");
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 220, batch = "corpse_step")
    public static void zombieRaisesAFootToCrossACorpse(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z <= 12; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        Zombie victim = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 5));
        victim.setNoAi(true);
        victim.setYRot(90);
        helper.runAfterDelay(5, () -> victim.hurt(helper.getLevel().damageSources().generic(), 1000));
        Zombie[] walker = {null};
        double[] corpseZ = {0};
        boolean[] crossedWithLift = {false};
        helper.onEachTick(() -> {
            if (walker[0] == null) return;
            if (BodyManager.steppingOverObstacle(walker[0])) crossedWithLift[0] = true;
            if (crossedWithLift[0] && walker[0].getZ() > corpseZ[0] + 1.0 && BodyManager.hasBody(walker[0])) helper.succeed();
        });
        helper.runAfterDelay(215, () -> {
            helper.assertTrue(crossedWithLift[0], "the walker did not lift either foot over the corpse");
            helper.assertTrue(walker[0] != null && walker[0].getZ() > corpseZ[0] + 1.0,
                    "the walker raised a foot but did not cross the corpse");
        });
        helper.runAfterDelay(80, () -> {
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class,
                    new AABB(helper.absolutePos(new BlockPos(2, 1, 5))).inflate(5), RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "there is no corpse on the walkway");
            Vec3 chest = HostEnvironmentTestAccess.chest(corpses.get(0));
            int x = BlockPos.containing(chest).getX() - helper.absolutePos(BlockPos.ZERO).getX();
            helper.assertTrue(x >= 0 && x <= 4, "the body settled outside the walking lane");
            corpseZ[0] = chest.z;
            walker[0] = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(x, 1, 2));
            BlockPos start = helper.absolutePos(new BlockPos(x, 1, 2));
            walker[0].moveTo(chest.x, start.getY(), start.getZ() + 0.5, 0, 0);
            helper.walkTo(walker[0], new BlockPos(x, 1, 10), 1.0f);
        });
    }

    @GameTest(template = "empty5x5")
    public static void babyZombieWalksAndLeavesABabyCorpse(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 10; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Zombie baby = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        baby.setBaby(true);
        baby.setYRot(0);
        helper.walkTo(baby, new BlockPos(2, 1, 8), 1.0f);
        BlockPos start = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(BodyManager.hasBody(baby) && baby.getZ() > start.getZ() + 1.35,
                    "the baby zombie did not walk with its physical body");
            double chestHeight = BodyManager.drawnChest(baby).y - baby.getY();
            helper.assertTrue(chestHeight > 0.30 && chestHeight < 0.85, "the living baby has the wrong height");
            baby.hurt(helper.getLevel().damageSources().generic(), 1000);
            AABB area = new AABB(baby.position(), baby.position()).inflate(1.5);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "the baby zombie did not leave a corpse");
            RagdollEntity corpse = corpses.get(0);
            helper.assertTrue(corpse.size() == BipedSize.BABY && corpse.physicsBody().size() == BipedSize.BABY,
                    "the corpse lost its baby size");
            helper.assertTrue(corpse.getBoundingBox().getYsize() < 1.35, "the baby corpse uses adult render bounds");
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5")
    public static void arrowHitGivesTheZombieAPhysicalBody(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        helper.runAfterDelay(5, () -> shoot(helper, zombie));
        helper.succeedWhen(() -> {
            helper.assertTrue(zombie.isAlive(), "the zombie died from one arrow");
            helper.assertTrue(BodyManager.hasBody(zombie), "the hit zombie has no physical body");
        });
    }

    /** With TACZ loaded (forge/libs): its real bullets hit a zombie through the gun path. Passes at once without TACZ. */
    @GameTest(template = "empty5x5", timeoutTicks = 100)
    public static void taczBulletsHitTheZombie(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "TACZ is loaded but its API was not found");
        Zombie zombie = zombieOnFloor(helper);
        float before = zombie.getHealth();
        helper.runAfterDelay(5, () -> {
            try {
                Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
                EntityType<?> bulletType = (EntityType<?>) type.getField("TYPE").get(null);
                for (int i = 0; i < 3; i++) {   // three in one tick, as a burst or pellets arrive
                    net.minecraft.world.entity.Entity bullet = (net.minecraft.world.entity.Entity)
                            type.getConstructor(EntityType.class, net.minecraft.world.level.Level.class)
                                    .newInstance(bulletType, helper.getLevel());
                    bullet.setPos(zombie.getX() - 4, zombie.getY() + 1.3 + i * 0.1, zombie.getZ());
                    bullet.setDeltaMovement(new Vec3(15, 0, 0));
                    helper.assertTrue(dev.ragdoll.forge.compat.Tacz.isBullet(bullet), "a TACZ bullet is not recognised");
                    zombie.invulnerableTime = 0;
                    zombie.hurt(helper.getLevel().damageSources().thrown(bullet, null), 2);
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not make a TACZ bullet: " + e);
            }
        });
        helper.runAfterDelay(30, () -> helper.succeedIf(() -> {
            helper.assertTrue(zombie.getHealth() < before, "the bullets did no damage");
            helper.assertTrue(!zombie.isAlive() || BodyManager.hasBody(zombie), "the shot zombie has no physical body");
        }));
    }

    /** A TACZ bullet fired the way TACZ fires it (its own entity, gun data and hit logic), from `from` at `target`. */
    static net.minecraft.world.entity.Entity fireTacz(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter,
                                                      String gun, Vec3 from, Vec3 target) throws ReflectiveOperationException {
        net.minecraft.resources.ResourceLocation gunId = new net.minecraft.resources.ResourceLocation("tacz", gun);
        Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
        Object index = ((java.util.Optional<?>) api.getMethod("getCommonGunIndex", net.minecraft.resources.ResourceLocation.class)
                .invoke(null, gunId)).orElseThrow(() -> new AssertionError("no TACZ gun " + gunId));
        Object gunData = index.getClass().getMethod("getGunData").invoke(index);
        Object bulletData = index.getClass().getMethod("getBulletData").invoke(index);
        Object ammo = gunData.getClass().getMethod("getAmmoId").invoke(gunData);
        Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
        java.lang.reflect.Constructor<?> make = null;
        for (var c : type.getConstructors()) if (c.getParameterCount() == 9) make = c;
        Class<?> builder = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
        Object b = builder.getMethod("create").invoke(null);
        b = builder.getMethod("setId", net.minecraft.resources.ResourceLocation.class).invoke(b, gunId);
        net.minecraft.world.item.ItemStack stack = (net.minecraft.world.item.ItemStack) builder.getMethod("build").invoke(b);
        shooter.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
        // the shooter draws the gun, as a player would: TACZ caches the gun's stats for its bullets then
        Class<?> operatorType = Class.forName("com.tacz.guns.api.entity.IGunOperator");
        Object operator = operatorType.getMethod("fromLivingEntity", net.minecraft.world.entity.LivingEntity.class).invoke(null, shooter);
        if (operatorType.getMethod("getCacheProperty").invoke(operator) == null) {
            operatorType.getMethod("initialData").invoke(operator);
            java.util.function.Supplier<net.minecraft.world.item.ItemStack> held = () -> stack;
            operatorType.getMethod("draw", java.util.function.Supplier.class).invoke(operator, held);
        }
        net.minecraft.world.entity.Entity bullet = (net.minecraft.world.entity.Entity) make.newInstance(helper.getLevel(), shooter,
                stack, ammo, gunId, gunId, false, gunData, bulletData);
        float speed = (Float) bulletData.getClass().getMethod("getSpeed").invoke(bulletData);
        bullet.setPos(from.x, from.y, from.z);
        bullet.setDeltaMovement(target.subtract(from).normalize().scale(speed / 20));
        var blockHit = helper.getLevel().clip(new net.minecraft.world.level.ClipContext(from, target,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, bullet));
        RagdollForge.LOG.info("[test] path {} -> {}: {} at {} ({})", from, target, blockHit.getType(), blockHit.getLocation(),
                helper.getLevel().getBlockState(blockHit.getBlockPos()));
        boolean added = helper.getLevel().addFreshEntity(bullet);
        RagdollForge.LOG.info("[test] bullet {} added {}, at {}, v {} (speed {} m/s), removed {}",
                bullet.getId(), added, bullet.position(), bullet.getDeltaMovement(), speed, bullet.isRemoved());
        return bullet;
    }

    private static void fire(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter, Vec3 at) {
        try {
            fireTacz(helper, shooter, "ak47", at.add(0.2, 0.3, -12), at);
        } catch (ReflectiveOperationException e) {
            Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite ? ite.getCause() : e;
            RagdollForge.LOG.error("[test] could not fire TACZ", cause);
            throw new AssertionError("could not fire TACZ: " + cause);
        }
    }

    /** The test world is underground: a firing lane 13 blocks long to the -z side (tests sit side by side along x), and an invisible shooter. */
    static net.minecraft.world.entity.LivingEntity range(GameTestHelper helper) {
        for (int x = 0; x <= 4; x++) for (int z = -13; z <= 4; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
            for (int y = 1; y < 4; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        var shooter = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(0, 1, 0));
        shooter.setInvisible(true);
        return shooter;
    }

    /**
     * TACZ rifle rounds at where the zombie is drawn, one a second for 10 s, at a zombie too tough to die: standing,
     * staggering or lying, each round must hit (damage) and land on the physical body.
     */
    @GameTest(template = "empty5x5", timeoutTicks = 260, batch = "tacz_rifle")
    public static void taczRiflePeppersALivingZombie(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
        zombie.setHealth(1000);
        float[] lastHealth = {zombie.getHealth()};
        int[] hits = {0};
        for (int shot = 0; shot < 10; shot++) {
            int n = shot;
            helper.runAfterDelay(10 + 20 * shot, () -> {
                Vec3 chest = BodyManager.drawnChest(zombie);
                fire(helper, shooter, chest);
                RagdollForge.LOG.info("[test] shot {} fired at the drawn chest {}", n, chest);
            });
            helper.runAfterDelay(19 + 20 * shot, () -> {
                float h = zombie.getHealth();
                RagdollForge.LOG.info("[test] shot {}: health {} -> {}, body {}", n, lastHealth[0], h, BodyManager.hasBody(zombie));
                if (h < lastHealth[0]) hits[0]++;
                lastHealth[0] = h;
            });
        }
        helper.runAfterDelay(215, () -> helper.succeedIf(() ->
                helper.assertTrue(hits[0] == 10, "only " + hits[0] + " of 10 rifle rounds hit the zombie")));
    }

    /** A zombie killed, then its lying corpse shot with a TACZ rifle: the corpse must be hit and move. */
    @GameTest(template = "empty5x5", timeoutTicks = 200, batch = "tacz_corpse")
    public static void taczRifleMovesACorpse(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        RagdollEntity[] corpse = {null};
        double[][] before = {null};
        double[][] control = {null};
        helper.runAfterDelay(80, () -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            var found = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            if (!found.isEmpty()) control[0] = found.get(0).physicsBody().renderState();
        });
        helper.runAfterDelay(90, () -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            var found = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(!found.isEmpty(), "no corpse to shoot");
            corpse[0] = found.get(0);
            before[0] = corpse[0].physicsBody().renderState();
            if (control[0] != null) RagdollForge.LOG.info("[test] corpse moved {} m in the 10 ticks before the shot", maxMove(control[0], before[0]));
            Vec3 chest = HostEnvironmentTestAccess.chest(corpse[0]);
            fire(helper, shooter, chest);
            RagdollForge.LOG.info("[test] corpse shot at {}", chest);
        });
        helper.runAfterDelay(130, () -> helper.succeedIf(() -> {
            double[] now = corpse[0].physicsBody().renderState();
            double moved = 0;
            for (int i = 0; i < now.length; i += 7) moved = Math.max(moved, Math.sqrt(Math.pow(now[i] - before[0][i], 2)
                    + Math.pow(now[i + 1] - before[0][i + 1], 2) + Math.pow(now[i + 2] - before[0][i + 2], 2)));
            RagdollForge.LOG.info("[test] corpse moved up to {} m", moved);
            helper.assertTrue(moved > 0.2, "the shot corpse moved only " + moved + " m");
        }));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "arrow_lethal")
    public static void lethalArrowCarriesTheFreshCorpse(GameTestHelper helper) {
        checkLethalArrowCarry(helper, 0);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "arrow_lethal_punch")
    public static void lethalPunchArrowCarriesTheFreshCorpse(GameTestHelper helper) {
        checkLethalArrowCarry(helper, 2);
    }

    private static void checkLethalArrowCarry(GameTestHelper helper, int punch) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        zombie.setHealth(1);
        helper.runAfterDelay(10, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            Arrow arrow = launchArrow(helper, chest.add(0, 0, -2.5), new Vec3(0, 0, 3));
            arrow.setKnockback(punch);
        });
        helper.runAfterDelay(14, () -> helper.succeedIf(() -> {
            AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(!zombie.isAlive() && corpses.size() == 1, "the lethal arrow did not create one corpse");
            RagdollEntity corpse = corpses.get(0);
            double carry = corpse.physicsBody().motionMc()[2];
            double minimum = punch == 0 ? 0.3 : 1.8;
            helper.assertTrue(carry > minimum, "the corpse did not carry the arrow's forward motion: " + carry);
            helper.assertTrue(Wounds.has(corpse), "the killing arrow did not stay with the corpse");
        }));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120, batch = "arrow_corpse")
    public static void arrowIntoAnExistingCorpseOnlyPushesTheStruckPart(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.runAfterDelay(70, () -> {
            AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "the zombie did not leave a corpse");
            RagdollEntity corpse = corpses.get(0);
            Vec3 chest = HostEnvironmentTestAccess.chest(corpse);
            Arrow arrow = launchArrow(helper, chest.subtract(0, 0, 1.8), new Vec3(0, 0, 3));
            double before = corpse.physicsBody().motionMc()[2];
            // Compare before the next physics step can transmit the local impulse through the joints.
            arrow.tick();
            double after = corpse.physicsBody().motionMc()[2];
            helper.assertTrue(arrow.isRemoved() && Wounds.has(corpse), "the arrow missed the corpse");
            helper.assertTrue(Math.abs(after - before) < 0.1, "an existing corpse received a second whole-body kick");
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "enchanted_melee")
    public static void meleeKnockbackMovesTheWholeBody(GameTestHelper helper) {
        Zombie victim = zombieOnFloor(helper);
        var attacker = EntityType.ZOMBIE.create(helper.getLevel());
        attacker.moveTo(victim.getX(), victim.getY(), victim.getZ() - 1.5, 0, 20);
        var weapon = new ItemStack(Items.IRON_SWORD);
        weapon.enchant(Enchantments.KNOCKBACK, 2);
        attacker.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        helper.runAfterDelay(10, () -> {
            victim.setHealth(1);
            victim.hurt(helper.getLevel().damageSources().mobAttack(attacker), 4);
            AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(2);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "melee did not create one corpse");
            double speed = corpses.get(0).physicsBody().motionMc()[2];
            helper.assertTrue(speed >= 2 && speed <= 4, "Knockback II should carry the body away: " + speed);
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120, batch = "enchanted_arrow")
    public static void punchArrowMovesAnExistingCorpse(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.runAfterDelay(70, () -> {
            AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "the zombie did not leave a corpse");
            RagdollEntity corpse = corpses.get(0);
            Vec3 chest = HostEnvironmentTestAccess.chest(corpse);
            for (int punch = 1; punch <= 2; punch++) {
                double before = corpse.physicsBody().motionMc()[2];
                Arrow arrow = launchArrow(helper, chest.subtract(0, 0, 1.8), new Vec3(0, 0, 3));
                arrow.setKnockback(punch);
                arrow.tick();
                double change = corpse.physicsBody().motionMc()[2] - before;
                helper.assertTrue(arrow.isRemoved() && change >= 2 * punch && change <= 2.5 * punch,
                        "Punch " + punch + " should add one forward impulse: " + change);
            }
            helper.succeed();
        });
    }

    private static Arrow launchArrow(GameTestHelper helper, Vec3 start, Vec3 step) {
        Arrow arrow = new Arrow(helper.getLevel(), start.x, start.y, start.z);
        arrow.setDeltaMovement(step);
        helper.getLevel().addFreshEntity(arrow);
        return arrow;
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "arrow_prone")
    public static void arrowsPassOverTheOldBoxAndHitTheProneBody(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        helper.runAfterDelay(7, () -> topple(helper, zombie));
        helper.runAfterDelay(35, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            helper.assertTrue(BodyManager.hasBody(zombie) && chest.y < zombie.getY() + 0.75, "the zombie is not prone");
            float health = zombie.getHealth();
            Vec3 above = zombie.position().add(0, 1.35, -2);
            Vec3 flight = new Vec3(0, 0, 3.8);
            helper.assertTrue(zombie.getBoundingBox().clip(above, above.add(flight)).isPresent()
                    && BodyManager.projectileContact(zombie, above, above.add(flight)) == null, "the shot needs to cross only the old box");
            Arrow high = launchArrow(helper, above, flight);
            high.tick();
            helper.assertTrue(!high.isRemoved() && high.getDeltaMovement().z > 0 && high.getZ() > zombie.getZ()
                    && zombie.getHealth() == health, "the empty entity box blocked or bounced an arrow");

            Arrow low = launchArrow(helper, chest.subtract(0, 0, 2), flight);
            low.tick();
            helper.assertTrue(low.isRemoved() && zombie.getHealth() < health && Wounds.has(zombie),
                    "the arrow through the drawn chest did not hit the prone zombie");
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "arrow_standing")
    public static void arrowUsesTheFirstContactInFrontOfAStandingBody(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        helper.runAfterDelay(5, () -> BodyManager.shoveNear(helper.getLevel(), zombie.position(),
                new Vec3(0, 0, 1), 0, zombie.position().add(0, 1, 2)));
        helper.runAfterDelay(16, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            helper.assertTrue(BodyManager.hasBody(zombie) && chest.y > zombie.getY() + 0.9, "the zombie is not standing");
            Vec3 from = chest.subtract(0, 0, 2.5);
            Vec3 flight = new Vec3(0, 0, 4.5);
            Vec3 to = from.add(flight);
            var contact = BodyManager.projectileContact(zombie, from, to);
            helper.assertTrue(contact != null, "the aim needs to cross the standing physical chest");

            var cow = helper.spawn(EntityType.COW, new BlockPos(1, 1, 1));
            cow.moveTo(chest.x, zombie.getY(), contact.position().z + 0.45, 0, 0);
            var cowEntry = cow.getBoundingBox().inflate(0.3f).clip(from, to);
            double bodyEntry = from.distanceToSqr(contact.position());
            helper.assertTrue(cowEntry.isPresent() && from.distanceToSqr(cowEntry.get()) < bodyEntry
                    && from.distanceToSqr(cow.position()) > bodyEntry, "the fixture needs a nearer box with a farther origin");
            float health = zombie.getHealth();
            float cowHealth = cow.getHealth();
            Arrow first = launchArrow(helper, from, flight);
            first.tick();
            helper.assertTrue(cow.getHealth() < cowHealth && zombie.getHealth() == health,
                    "the arrow skipped the closer vanilla target and hit the physical body behind it");

            cow.discard();
            Arrow next = launchArrow(helper, from, flight);
            next.tick();
            helper.assertTrue(next.isRemoved() && zombie.getHealth() < health && Wounds.has(zombie),
                    "the clear shot missed the standing physical body");
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "arrow_wall")
    public static void wallStopsAnArrowBeforeItHitsTheBody(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        helper.runAfterDelay(10, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            Vec3 wall = chest.subtract(0, 0, 1.4);
            helper.getLevel().setBlockAndUpdate(BlockPos.containing(wall), Blocks.STONE.defaultBlockState());
            launchArrow(helper, chest.subtract(0, 0, 2.5), new Vec3(0, 0, 3));
        });
        helper.runAfterDelay(17, () -> helper.succeedIf(() ->
                helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "the arrow passed through a wall")));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "tacz_limb")
    public static void taczHitsAnExposedLimbOnce(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(7, () -> topple(helper, zombie));
        helper.runAfterDelay(34, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            Vec3 target = null;
            AABB vanilla = zombie.getBoundingBox();
            double floor = helper.absolutePos(new BlockPos(2, 1, 2)).getY();
            for (double y = floor + 0.1; y < floor + 0.7 && target == null; y += 0.07) {
                for (double x = chest.x - 0.75; x <= chest.x + 0.75; x += 0.04) {
                    Vec3 from = new Vec3(x, y, chest.z - 1.8), to = new Vec3(x, y, chest.z + 1.5);
                    var hit = BodyManager.projectileContact(zombie, from, to);
                    if (hit != null && hit.part() >= 2 && vanilla.clip(from, to).isEmpty() && !vanilla.contains(from)) {
                        target = hit.position();
                        break;
                    }
                }
            }
            helper.assertTrue(target != null, "no exposed limb outside the vanilla box");
            int[] hits = {0};
            try {
                Entity bullet = fireTacz(helper, shooter, "ak47", target.subtract(0, 0, 1.8), target);
                Consumer<Event> listener = countGunHits(bullet, zombie, hits);
                helper.runAfterDelay(8, () -> {
                    MinecraftForge.EVENT_BUS.unregister(listener);
                    helper.succeedIf(() -> {
                        helper.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "the exposed limb took no damage");
                        helper.assertTrue(hits[0] == 1, "the bullet selected the same target " + hits[0] + " times");
                    });
                });
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not fire the test gun", e);
            }
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Consumer<Event> countGunHits(Entity bullet, Entity target, int[] hits) throws ReflectiveOperationException {
        Class<?> eventType = Class.forName("com.tacz.guns.api.event.common.EntityHurtByGunEvent$Pre");
        var getBullet = eventType.getMethod("getBullet");
        var getTarget = eventType.getMethod("getHurtEntity");
        Consumer<Event> listener = event -> {
            try {
                if (getBullet.invoke(event) == bullet && getTarget.invoke(event) == target) hits[0]++;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not read the gun hit", e);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, (Class) eventType, listener);
        return listener;
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "tacz_empty_box")
    public static void taczHitsTheTargetBehindAnEmptyUprightBox(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(7, () -> topple(helper, zombie));
        helper.runAfterDelay(34, () -> {
            AABB box = zombie.getBoundingBox();
            Vec3 center = box.getCenter().add(0, 0.26, 0);
            Vec3 start = center.add(0, 0, 1.1), end = center.subtract(0, 0, 2.3);
            helper.assertTrue(box.clip(start, end).isPresent(), "the shot does not cross the upright box");
            helper.assertTrue(BodyManager.projectileContact(zombie, start, end) == null, "the lane crosses the drawn body");
            var witness = helper.spawn(EntityType.VILLAGER, new BlockPos(2, 1, 1));
            witness.setNoAi(true);
            witness.setPos(end.x, box.minY, end.z);
            try {
                fireTacz(helper, shooter, "ak47", start, end);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not fire the test gun", e);
            }
            helper.runAfterDelay(8, () -> helper.succeedIf(() -> {
                helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "the empty upright box took damage");
                helper.assertTrue(witness.getHealth() < witness.getMaxHealth(), "the empty box blocked the target behind it");
            }));
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "tacz_wall")
    public static void taczStopsAtTheWallBeforeTheDrawnBody(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(10, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            helper.getLevel().setBlockAndUpdate(BlockPos.containing(chest.subtract(0, 0, 1.4)), Blocks.STONE.defaultBlockState());
            fire(helper, shooter, chest);
        });
        helper.runAfterDelay(20, () -> helper.succeedIf(() ->
                helper.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "the bullet passed through a wall")));
    }

    private static void topple(GameTestHelper helper, Zombie zombie) {
        BodyManager.shoveNear(helper.getLevel(), zombie.position(), new Vec3(0, 0, -1), 230,
                zombie.position().add(0, 1, 2));
    }

    @GameTest(template = "empty5x5")
    public static void projectileShapeSupportsStandardAndSlimLimbs(GameTestHelper helper) {
        double[] pose = new double[Skeleton.PARTS * 7];
        for (int part = 0; part < Skeleton.PARTS; part++) {
            pose[part * 7 + 6] = 1;
            if (part != Skeleton.R_UARM) pose[part * 7 + 1] = 5;
        }
        double[] direction = {0, 0, 1};
        double[] edge = {0.28, -0.2, -1};
        double[] center = {0.375, -0.2, -1};
        helper.assertTrue(Wounds.entry(pose, edge, direction, 2, BipedSize.ADULT) != null,
                "the standard arm should catch the edge shot");
        helper.assertTrue(Wounds.entry(pose, edge, direction, 2, BipedSize.ADULT, true) == null,
                "the slim arm should let the edge shot through");
        helper.assertTrue(Wounds.entry(pose, center, direction, 2, BipedSize.ADULT, true) != null,
                "the slim arm should catch a centered shot");
        helper.succeed();
    }

    private static double maxMove(double[] a, double[] b) {
        double moved = 0;
        for (int i = 0; i < a.length; i += 7) {
            moved = Math.max(moved, Math.sqrt(Math.pow(a[i] - b[i], 2) + Math.pow(a[i + 1] - b[i + 1], 2) + Math.pow(a[i + 2] - b[i + 2], 2)));
        }
        return moved;
    }

    private static final class HostEnvironmentTestAccess {
        static Vec3 chest(RagdollEntity r) {
            double[] c = r.physicsBody().chestMc();
            return new Vec3(c[0], c[1], c[2]);
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120, batch = "tacz_rocket_corpse")
    public static void taczRocketDetonatesOnTheDrawnCorpse(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.runAfterDelay(70, () -> checkRocketImpact(helper, shooter, () -> {
            AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(!corpses.isEmpty(), "the zombie left no corpse");
            return HostEnvironmentTestAccess.chest(corpses.get(0));
        }));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "tacz_rocket_prone")
    public static void taczRocketDetonatesOnTheDrawnProneZombie(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(7, () -> BodyManager.shoveNear(helper.getLevel(), zombie.position(), new Vec3(0, 0, -1),
                230, zombie.position().add(0, 1, 2)));
        helper.runAfterDelay(35, () -> checkRocketImpact(helper, shooter, () -> {
            helper.assertTrue(zombie.isAlive() && BodyManager.hasBody(zombie), "the toppled zombie has no live physical body");
            return BodyManager.drawnChest(zombie);
        }));
    }

    private static void checkRocketImpact(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter,
                                          Supplier<Vec3> chest) {
        Vec3 at = chest.get();
        double floor = helper.absolutePos(new BlockPos(2, 1, 2)).getY();
        helper.assertTrue(at.y - floor < 0.75, "the drawn target is not lying down");
        Vec3[] blast = {null};
        Entity rocket;
        try {
            rocket = fireTacz(helper, shooter, "rpg7", at.add(0, 0.08, -1.8), at);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not fire the TACZ rocket", e);
        }
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.isExplosive(rocket), "TACZ did not create an explosive projectile");
        Consumer<ExplosionEvent.Detonate> listener = event -> {
            if (event.getExplosion().getDirectSourceEntity() == rocket || event.getExplosion().getExploder() == rocket) {
                blast[0] = event.getExplosion().getPosition();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        helper.runAfterDelay(12, () -> {
            MinecraftForge.EVENT_BUS.unregister(listener);
            helper.succeedIf(() ->
                    helper.assertTrue(blast[0] != null && blast[0].distanceTo(at) < 0.65,
                            "the rocket did not detonate at the drawn target: " + blast[0]));
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120)
    public static void killedZombieBecomesACorpse(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.succeedWhen(() -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            helper.assertTrue(!helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, r -> r.isCorpse()).isEmpty(),
                    "no corpse after the zombie died");
            helper.assertTrue(zombie.isInvisible(), "the vanilla zombie is still drawn");
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=120)
   public static void bloodFitsActualSlabTopAndRejectsEdges(GameTestHelper helper) {
      helper.setBlock(new BlockPos(2,1,2),Blocks.STONE_SLAB);
      var origin=helper.absolutePos(new BlockPos(2,1,2));
      Vec3 center=new Vec3(origin.getX()+.5,origin.getY()+.5,origin.getZ()+.5);
      var level=helper.getLevel();
      helper.assertTrue(dev.ragdoll.forge.body.BloodSurface.fits(level,center,.1f,null),"blood did not fit slab top");
      helper.assertTrue(!dev.ragdoll.forge.body.BloodSurface.supported(level,center.add(0,.5,0),null),"blood floated at full-block height");
      helper.assertTrue(!dev.ragdoll.forge.body.BloodSurface.fits(level,center.add(.48,0,0),.1f,null),"blood extended beyond slab edge");
      helper.setBlock(new BlockPos(2,1,2),Blocks.AIR);
      helper.assertTrue(!dev.ragdoll.forge.body.BloodSurface.supported(level,center,null),"removed floor retained blood support");
      helper.succeed();
   }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="enabled_features")
   public static void splashesStainArmorWithoutStartingPhysics(GameTestHelper helper) {
      Zombie zombie=zombieOnFloor(helper);
      zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
      helper.runAfterDelay(3,()->{
         Vec3 from=zombie.position().add(0,1.15,-1.2);
         dev.ragdoll.forge.body.BloodSplashes.burst(helper.getLevel(),new double[]{from.x,from.y,from.z},new double[]{0,.04,.4},8,42);
         helper.assertTrue(!zombie.getPersistentData().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10).isEmpty(),"splash did not stain target");
         helper.assertTrue(!BodyManager.hasBody(zombie),"cosmetic splash activated physics");
         var armor=zombie.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
         helper.assertTrue(armor.hasTag() && !armor.getTag().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10).isEmpty(),"armor did not retain stain");
         var saved=armor.save(new net.minecraft.nbt.CompoundTag());
         helper.assertTrue(net.minecraft.world.item.ItemStack.of(saved).getTag().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"armor save lost blood");
         zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
         var clean=zombie.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
         helper.assertTrue(!clean.hasTag() || !clean.getTag().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"clean replacement inherited blood");
         zombie.getPersistentData().remove(dev.ragdoll.forge.body.BloodMarks.KEY);
         BlockPos wall=BlockPos.containing(zombie.position().add(0,1,-1));
         helper.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
         dev.ragdoll.forge.body.BloodSplashes.burst(helper.getLevel(),new double[]{from.x,from.y,from.z},new double[]{0,.04,.4},8,42);
         helper.assertTrue(!zombie.getPersistentData().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"blood crossed wall");
         helper.succeed();
      });
   }

    @GameTest(template="empty5x5",timeoutTicks=120)
   public static void livingWoundsExpireWithoutPhysics(GameTestHelper helper) {
      Zombie zombie=zombieOnFloor(helper);
      dev.ragdoll.forge.body.BloodMarks.add(zombie,1,new double[]{0,-.3,-.125},1,false,"slash");
      var marks=zombie.getPersistentData().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10);
      marks.getCompound(0).putLong("Born",helper.getLevel().getGameTime()-2401);
      helper.runAfterDelay(25,()->{
         helper.assertTrue(!zombie.getPersistentData().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"expired wound survived living tick cleanup");
         helper.assertTrue(!BodyManager.hasBody(zombie),"wound cleanup created physics");
         helper.succeed();
      });
   }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="enabled_features")
   public static void babyZombieKeepsSizeAndSeveredArmAfterDeath(GameTestHelper helper) {
      Zombie zombie = zombieOnFloor(helper);
      zombie.setBaby(true);
      helper.runAfterDelay(3, () -> BodyManager.shoveNear(helper.getLevel(), zombie.position(), new Vec3(0,0,1), 0, zombie.getEyePosition().add(0,0,3)));
      helper.runAfterDelay(10, () -> {
         helper.assertTrue(BodyManager.hasBody(zombie), "baby zombie did not acquire physics");
         helper.assertTrue(BodyManager.physicallyUpright(zombie), "baby standing thresholds are adult sized");
         helper.assertTrue(dev.ragdoll.forge.body.Dismemberment.cut(zombie, 2), "baby arm did not detach");
         helper.assertTrue(zombie.getPersistentData().getList(dev.ragdoll.forge.body.Bleeding.KEY,10).size()==2,
            "severing did not create wounds on both sides");
         zombie.hurt(helper.getLevel().damageSources().genericKill(), 1000);
      });
      helper.runAfterDelay(30, () -> {
         var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class,
            new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(7), corpse -> corpse.isCorpse()
               && corpse.getPersistentData().hasUUID("RagdollSource")
               && corpse.getPersistentData().getUUID("RagdollSource").equals(zombie.getUUID()));
         helper.assertTrue(!corpses.isEmpty(), "baby left no corpse");
         RagdollEntity corpse = corpses.get(0);
         helper.assertTrue(corpse.size() == dev.ragdoll.physics.BipedSize.BABY, "corpse lost baby metadata");
         helper.assertTrue(corpse.physicsBody().size() == corpse.size(), "corpse physics size differs");
         helper.assertTrue(corpse.physicsBody().severedMask() == 12, "corpse reattached missing arm");
         helper.assertTrue(corpse.getPersistentData().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10).size()>=2,"corpse lost body blood marks");
         helper.assertTrue(corpse.physicsBody().finite(), "baby corpse became nonfinite");
         helper.assertTrue(!corpse.getPersistentData().getList(dev.ragdoll.forge.body.Bleeding.KEY,10).isEmpty(),
            "bleeding stopped on death");
         var tag=new net.minecraft.nbt.CompoundTag();
         helper.assertTrue(corpse.save(tag), "corpse refused persistence");
         double[] before=corpse.physicsBody().renderState();
         RagdollEntity restored=new RagdollEntity(dev.ragdoll.forge.RagdollForge.RAGDOLL.get(),helper.getLevel());
         restored.load(tag);
         corpse.discard();
         restored.tick();
         helper.assertTrue(restored.physicsBody()!=null, "saved corpse did not restore its native body");
         helper.assertTrue(restored.size()==dev.ragdoll.physics.BipedSize.BABY, "saved corpse became adult");
         helper.assertTrue(restored.physicsBody().severedMask()==12, "saved corpse reattached arm");
         helper.assertTrue(restored.getPersistentData().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10).size()>=2,"saved corpse lost body blood marks");
         helper.assertTrue(!restored.getPersistentData().getList(dev.ragdoll.forge.body.Bleeding.KEY,10).isEmpty(),
            "saved corpse lost bleeding wounds");
         double[] after=restored.physicsBody().renderState();
         for(int i=0;i<before.length;i++) helper.assertTrue(Math.abs(before[i]-after[i])<0.001,"corpse pose changed on reload at "+i);
         restored.discard();
         helper.succeed();
      });
   }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="enabled_features")
   public static void babyPiglinKeepsSizeAndSeveredArmAfterDeath(GameTestHelper helper) {
      for (int x=0;x<5;x++) for(int z=0;z<5;z++) helper.setBlock(new BlockPos(x,0,z),Blocks.STONE);
      var zombie=helper.spawn(EntityType.PIGLIN,new BlockPos(2,1,2));
      zombie.setNoAi(true); zombie.setImmuneToZombification(true); zombie.setPersistenceRequired();
      zombie.setBaby(true);
      helper.runAfterDelay(3, () -> BodyManager.shoveNear(helper.getLevel(), zombie.position(), new Vec3(0,0,1), 0, zombie.getEyePosition().add(0,0,3)));
      helper.runAfterDelay(10, () -> {
         helper.assertTrue(BodyManager.hasBody(zombie), "baby piglin did not acquire physics");
         helper.assertTrue(BodyManager.physicallyUpright(zombie), "baby standing thresholds are adult sized");
         helper.assertTrue(dev.ragdoll.forge.body.Dismemberment.cut(zombie, 2), "baby arm did not detach");
         zombie.hurt(helper.getLevel().damageSources().genericKill(), 1000);
      });
      helper.runAfterDelay(30, () -> {
         var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class,
            new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(7), corpse -> corpse.isCorpse()
               && corpse.getPersistentData().hasUUID("RagdollSource")
               && corpse.getPersistentData().getUUID("RagdollSource").equals(zombie.getUUID()));
         helper.assertTrue(!corpses.isEmpty(), "baby left no corpse");
         RagdollEntity corpse = corpses.get(0);
         helper.assertTrue(corpse.size() == dev.ragdoll.physics.BipedSize.BABY, "corpse lost baby metadata");
         helper.assertTrue(corpse.physicsBody().size() == corpse.size(), "corpse physics size differs");
         helper.assertTrue(corpse.physicsBody().severedMask() == 12, "corpse reattached missing arm");
         helper.assertTrue(corpse.physicsBody().finite(), "baby corpse became nonfinite");
         var tag=new net.minecraft.nbt.CompoundTag();
         helper.assertTrue(corpse.save(tag), "corpse refused persistence");
         double[] before=corpse.physicsBody().renderState();
         RagdollEntity restored=new RagdollEntity(dev.ragdoll.forge.RagdollForge.RAGDOLL.get(),helper.getLevel());
         restored.load(tag);
         corpse.discard();
         restored.tick();
         helper.assertTrue(restored.physicsBody()!=null, "saved corpse did not restore its native body");
         helper.assertTrue(restored.size()==dev.ragdoll.physics.BipedSize.BABY, "saved corpse became adult");
         helper.assertTrue(restored.physicsBody().severedMask()==12, "saved corpse reattached arm");
         double[] after=restored.physicsBody().renderState();
         for(int i=0;i<before.length;i++) helper.assertTrue(Math.abs(before[i]-after[i])<0.001,"corpse pose changed on reload at "+i);
         restored.discard();
         helper.succeed();
      });
   }
    private static boolean previousSevering,previousSplashes;
    @net.minecraft.gametest.framework.BeforeBatch(batch="enabled_features")
    public static void enableOptionalFeatures(net.minecraft.server.level.ServerLevel level) {
        previousSevering=dev.ragdoll.forge.FeatureOptions.DISMEMBERMENT.get();
        previousSplashes=dev.ragdoll.forge.FeatureOptions.NEARBY_SPLASHES.get();
        dev.ragdoll.forge.FeatureOptions.DISMEMBERMENT.set(true);
        dev.ragdoll.forge.FeatureOptions.NEARBY_SPLASHES.set(true);
    }
    @net.minecraft.gametest.framework.AfterBatch(batch="enabled_features")
    public static void restoreOptionalFeatures(net.minecraft.server.level.ServerLevel level) {
        dev.ragdoll.forge.FeatureOptions.DISMEMBERMENT.set(previousSevering);
        dev.ragdoll.forge.FeatureOptions.NEARBY_SPLASHES.set(previousSplashes);
    }
}
