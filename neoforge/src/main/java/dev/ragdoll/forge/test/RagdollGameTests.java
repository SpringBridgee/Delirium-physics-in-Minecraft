package dev.ragdoll.forge.test;

import com.mojang.authlib.GameProfile;
import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BloodMarks;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.Wounds;
import dev.ragdoll.forge.client.ClientBodies;
import dev.ragdoll.forge.client.MeleePicking;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** NeoForge wiring checks (`gradlew -p neoforge runGameTestServer`): hits reach the body, deaths become corpses. */
@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private static AnimationOptions.TurnStyle previousTurnStyle;

    private RagdollGameTests() {}

    static Zombie zombieOnFloor(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        return zombie;
    }

    private static void shoot(GameTestHelper helper, Zombie zombie) {
        Arrow arrow = new Arrow(helper.getLevel(), zombie.getX() - 3, zombie.getY() + 1.4, zombie.getZ(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
        arrow.setDeltaMovement(new Vec3(2.5, 0, 0));
        zombie.hurt(helper.getLevel().damageSources().arrow(arrow, null), 3);
    }

    @GameTest(template = "walkway", timeoutTicks = 220, batch = "carpet_descent")
    public static void zombieWalksOverCarpetAndDownAHalfBlock(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), z < 5 ? Blocks.STONE : Blocks.STONE_SLAB);
                helper.setBlock(new BlockPos(x, 1, z), z == 3 ? Blocks.WHITE_CARPET : Blocks.AIR);
            }
        }
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        zombie.setBaby(false);
        zombie.setYRot(0);
        zombie.setYBodyRot(0);
        helper.walkTo(zombie, new BlockPos(2, 1, 8), 1.0f);
        double baseY = helper.absolutePos(new BlockPos(2, 1, 1)).getY();
        double carpetZ = helper.absolutePos(new BlockPos(2, 1, 3)).getZ();
        double endZ = helper.absolutePos(new BlockPos(2, 1, 7)).getZ();
        boolean[] crossedCarpetWithBalance = {false};
        boolean[] walking = {false};
        helper.onEachTick(() -> {
            if (BodyManager.usesPhysicalWalking(zombie)) walking[0] = true;
            else if (walking[0]) helper.fail("lost physical balance crossing the carpet or slab", zombie);
            if (zombie.getDeltaMovement().y > .2 || zombie.getY() > baseY + .125) {
                helper.fail("jumped on approach to carpet or slab", zombie);
            }
            if (zombie.getZ() >= carpetZ && zombie.getZ() < carpetZ + 1 && zombie.getY() > baseY + 0.04
                    && BodyManager.hasBody(zombie)) {
                if (BodyManager.walkingOnStairs(zombie)) helper.fail("carpet switched to guided stairs", zombie);
                crossedCarpetWithBalance[0] = true;
            }
            if (zombie.getZ() >= endZ && Math.abs(zombie.getY() - (baseY - 0.5)) < 0.02
                    && walking[0] && BodyManager.hasBody(zombie) && crossedCarpetWithBalance[0]) {
                helper.succeed();
            }
        });
    }


    @BeforeBatch(batch = "walking_turn")
    public static void enablePhysicalTurns(ServerLevel level) {
        previousTurnStyle = AnimationOptions.TURN_STYLE.get();
        AnimationOptions.TURN_STYLE.set(AnimationOptions.TurnStyle.PHYSICAL);
    }

    @AfterBatch(batch = "walking_turn")
    public static void restoreTurnStyle(ServerLevel level) {
        AnimationOptions.TURN_STYLE.set(previousTurnStyle);
    }

    @GameTest(template = "walkway", timeoutTicks = 180, batch = "walking_turn")
    public static void zombieTurnsBeforeWalkingBackAlongItsPath(GameTestHelper helper) {
        reverseCourse(helper, 0, 0);
    }

    @GameTest(template = "walkway", timeoutTicks = 180, batch = "walking_turn")
    public static void offCenterPivotDoesNotOvershootTheReturnPath(GameTestHelper helper) {
        reverseCourse(helper, -.028, .07);
    }

    private static void reverseCourse(GameTestHelper helper, double dx, double dz) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 12; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        BlockPos start = new BlockPos(2, 1, 2);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, start);
        zombie.setBaby(false);
        zombie.setPos(zombie.position().add(dx, 0, dz));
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

    @GameTest(template = "walkway", timeoutTicks = 240, batch = "flat_crowd")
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

    @GameTest(template = "walkway", timeoutTicks = 330, batch = "stair_crowd")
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

    @GameTest(template = "walkway", timeoutTicks = 220, batch = "corpse_step")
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

    @GameTest(template = "walkway")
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

    @GameTest(template = "walkway", timeoutTicks = 320, batch = "corpse_sleep")
    public static void corpseSleepsAndWakesOnImpulseAndTerrainChange(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        }
        RagdollEntity corpse = spawnTestCorpse(helper, new BlockPos(2, 4, 2));
        double supportY = helper.absolutePos(new BlockPos(2, 4, 2)).getY();
        var body = corpse.physicsBody();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(body.corpseSleeping(), "still corpse kept simulating"))
                .thenExecute(() -> {
                    int before = body.ticks;
                    helper.runAfterDelay(5, () -> helper.assertTrue(body.ticks == before, "sleeping corpse still steps"));
                })
                .thenIdle(8)
                .thenExecute(() -> {
                    corpse.shove(new double[]{5, 0, 0}, null);
                    helper.assertTrue(!body.corpseSleeping(), "a shove did not wake the corpse");
                })
                .thenWaitUntil(() -> helper.assertTrue(body.corpseSleeping(), "corpse never settled again"))
                .thenExecute(() -> {
                    for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                        helper.setBlock(new BlockPos(x, 3, z), Blocks.AIR);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(!body.corpseSleeping(), "removing support did not wake the corpse"))
                .thenWaitUntil(() -> helper.assertTrue(corpse.getY() < supportY - .25,
                        "the awakened corpse did not fall through the removed support, y=" + corpse.getY()
                                + ", support=" + supportY + ", tick=" + helper.getTick()))
                .thenSucceed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 150)
    public static void corpseFloatsAndReleasesBuoyancyWhenTheWaterIsRemoved(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            for (int y = 1; y <= 3; y++) {
                helper.setBlock(new BlockPos(x, y, z), x == 0 || x == 4 || z == 0 || z == 4 ? Blocks.GLASS : Blocks.WATER);
            }
        }
        RagdollEntity corpse = spawnTestCorpse(helper, new BlockPos(2, 1, 2));
        var body = corpse.physicsBody();
        double initialY = body.hipsMc()[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(body.floating() && body.hipsMc()[1] > initialY + .35,
                        "the submerged corpse did not float up"))
                .thenExecute(() -> {
                    for (int x = 1; x < 4; x++) for (int z = 1; z < 4; z++) for (int y = 1; y <= 3; y++) {
                        helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(!body.floating(), "buoyancy was retained outside water"))
                .thenSucceed();
    }

    private static RagdollEntity spawnTestCorpse(GameTestHelper helper, BlockPos spot) {
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, spot);
        zombie.hurt(helper.getLevel().damageSources().generic(), 1000);
        var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, zombie.getBoundingBox().inflate(2), RagdollEntity::isCorpse);
        helper.assertTrue(corpses.size() == 1, "expected one corpse");
        return corpses.get(0);
    }

    @GameTest(template = "empty5x5")
    public static void humanoidVariantsUsePhysicsAndKeepTheirCorpseAppearance(GameTestHelper helper) {
        BlockPos spot = new BlockPos(2, 1, 2);
        helper.setBlock(spot.below(), Blocks.STONE);
        List<EntityType<? extends Mob>> types = List.of(EntityType.HUSK, EntityType.DROWNED, EntityType.STRAY,
                EntityType.WITHER_SKELETON, EntityType.ZOMBIFIED_PIGLIN, EntityType.PIGLIN, EntityType.PIGLIN_BRUTE,
                EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.EVOKER);
        var level = helper.getLevel();
        for (EntityType<? extends Mob> type : types) {
            Mob mob = helper.spawn(type, spot);
            mob.setNoAi(true);
            Arrow arrow = new Arrow(level, mob.getX() - 2, mob.getEyeY(), mob.getZ(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
            arrow.setDeltaMovement(2.5, 0, 0);
            mob.hurt(level.damageSources().arrow(arrow, null), 3);
            helper.assertTrue(BodyManager.hasBody(mob), "nonlethal hit did not activate " + type);

            mob.invulnerableTime = 0;
            mob.hurt(level.damageSources().generic(), 1000);
            var corpses = level.getEntitiesOfClass(RagdollEntity.class, mob.getBoundingBox().inflate(2), RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "missing corpse for " + type);
            RagdollEntity corpse = corpses.get(0);
            helper.assertTrue(HostTypes.appearanceType(corpse) == type, "wrong corpse skin for " + type);
            helper.assertTrue(corpse.piglinSkin() == HostTypes.piglinModel(mob), "wrong piglin mesh for " + type);
            helper.assertTrue(corpse.size() == HostTypes.size(mob) && corpse.physicsBody().size() == corpse.size(),
                    "wrong corpse size for " + type);
            helper.assertTrue(corpse.physicsBody().finite(), "nonfinite corpse pose for " + type);
            var saved = new net.minecraft.nbt.CompoundTag();
            helper.assertTrue(corpse.save(saved), "unable to save corpse for " + type);
            var restored = (RagdollEntity) EntityType.loadEntityRecursive(saved, level, entity -> entity);
            helper.assertTrue(restored != null && HostTypes.appearanceType(restored) == type && restored.size() == corpse.size(),
                    "appearance or size missing after loading " + type);
            corpse.discard();
            mob.discard();
        }
        helper.succeed();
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

    /** Optional integration suite. Requires a compatible 1.21.1 TaCZ build. */
    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 100)
    public static void taczBulletsHitTheZombie(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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

    public static ItemStack testGun(String gun) throws ReflectiveOperationException {
        var builder = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tacz", gun);
        Object b = builder.getMethod("create").invoke(null);
        b = builder.getMethod("setId", net.minecraft.resources.ResourceLocation.class).invoke(b, id);
        return (ItemStack) builder.getMethod("build").invoke(b);
    }

    /** A TACZ bullet fired the way TACZ fires it (its own entity, gun data and hit logic), from `from` at `target`. */
    public static net.minecraft.world.entity.Entity fireTacz(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter,
                                                      String gun, Vec3 from, Vec3 target) throws ReflectiveOperationException {
        net.minecraft.resources.ResourceLocation gunId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tacz", gun);
        Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
        Object index = ((java.util.Optional<?>) api.getMethod("getCommonGunIndex", net.minecraft.resources.ResourceLocation.class)
                .invoke(null, gunId)).orElseThrow(() -> new AssertionError("no TACZ gun " + gunId));
        Object gunData = index.getClass().getMethod("getGunData").invoke(index);
        Object bulletData = index.getClass().getMethod("getBulletData").invoke(index);
        Object ammo = gunData.getClass().getMethod("getAmmoId").invoke(gunData);
        Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
        java.lang.reflect.Constructor<?> make = null;
        for (var c : type.getConstructors()) if (c.getParameterCount() == 9) make = c;
        ItemStack stack = testGun(gun);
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
        // The firing lane extends beyond the 5x5 template into the previous test row.
        // Only clear leftover targets in the headless test world, outside this fixture.
        if (helper.getLevel().getServer() instanceof net.minecraft.gametest.framework.GameTestServer) {
            // 1.21.1 ticks entities only inside chunks covered by the current fixtures.
            // The runner releases forced chunks at the end of the batch.
            var from = new net.minecraft.world.level.ChunkPos(helper.absolutePos(new BlockPos(0, 1, -13)));
            var to = new net.minecraft.world.level.ChunkPos(helper.absolutePos(new BlockPos(5, 4, 4)));
            net.minecraft.world.level.ChunkPos.rangeClosed(from, to)
                    .forEach(pos -> helper.getLevel().setChunkForced(pos.x, pos.z, true));
            AABB lane = AABB.encapsulatingFullBlocks(helper.absolutePos(new BlockPos(0, 1, -13)),
                    helper.absolutePos(new BlockPos(5, 4, 0)));
            helper.getLevel().getEntities((Entity) null, lane, e -> e instanceof Mob || e instanceof RagdollEntity)
                    .forEach(Entity::discard);
        }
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
    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 260, batch = "tacz_rifle")
    public static void taczRiflePeppersALivingZombie(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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
    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 200, batch = "tacz_corpse")
    public static void taczRifleMovesACorpse(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        RagdollEntity[] corpse = {null};
        double[][] before = {null};
        double[][] control = {null};
        AABB targetArea = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(2);
        helper.runAfterDelay(80, () -> {
            var found = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, targetArea, RagdollEntity::isCorpse);
            helper.assertTrue(found.size() == 1, "expected one corpse on the firing platform");
            corpse[0] = found.get(0);
            control[0] = corpse[0].physicsBody().renderState();
        });
        helper.runAfterDelay(90, () -> {
            helper.assertTrue(corpse[0].isAlive(), "no corpse to shoot");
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
            launchArrow(helper, chest.add(0, 0, -2.5), new Vec3(0, 0, 3), punch);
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
        weapon.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.KNOCKBACK), 2);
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
                Arrow arrow = launchArrow(helper, chest.subtract(0, 0, 1.8), new Vec3(0, 0, 3), punch);
                arrow.tick();
                double change = corpse.physicsBody().motionMc()[2] - before;
                helper.assertTrue(arrow.isRemoved() && change >= 2 * punch && change <= 2.5 * punch,
                        "Punch " + punch + " should add one forward impulse: " + change);
            }
            helper.succeed();
        });
    }

    private static Arrow launchArrow(GameTestHelper helper, Vec3 start, Vec3 step) {
        return launchArrow(helper, start, step, 0);
    }

    private static Arrow launchArrow(GameTestHelper helper, Vec3 start, Vec3 step, int punch) {
        ItemStack bow = new ItemStack(Items.BOW);
        if (punch > 0) bow.enchant(helper.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.PUNCH), punch);
        Arrow arrow = new Arrow(helper.getLevel(), start.x, start.y, start.z, new ItemStack(Items.ARROW), bow);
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

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "melee_prone")
    public static void meleeSelectsTheProneBodyAndRespectsReachAndWalls(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        zombie.setBaby(false);
        range(helper);
        helper.runAfterDelay(7, () -> topple(helper, zombie));
        helper.runAfterDelay(35, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            helper.assertTrue(BodyManager.hasBody(zombie) && chest.y < zombie.getY() + 0.75, "the zombie is not prone");
            ServerPlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "MeleeTester"));
            float health = zombie.getHealth();
            Vec3 empty = zombie.position().add(0, 1.35, 0);
            aimMelee(player, empty.add(0, 0, -2), empty);
            Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(player.entityInteractionRange()));
            AABB area = new AABB(eye, end).inflate(1);
            var vanilla = ProjectileUtil.getEntityHitResult(player, eye, end, area, entity -> entity == zombie, 9);
            helper.assertTrue(vanilla != null && vanilla.getEntity() == zombie, "the test must cross the old box");
            ClientBodies.receive(zombie.getId(), BodyManager.bloodPose(zombie), false, -1);
            try {
                helper.assertTrue(MeleePicking.pick(player, eye, end, area, entity -> entity == zombie, 9, 1) == null,
                        "the crosshair selected the empty upright box");
                player.attack(zombie);
                helper.assertTrue(zombie.getHealth() == health, "the server accepted melee against the empty upright box");

                aimMelee(player, chest.add(0, 0, -4.2), chest);
                player.attack(zombie);
                helper.assertTrue(zombie.getHealth() == health, "the server accepted melee beyond normal reach");

                aimMelee(player, chest.add(0, 0, -2), chest);
                BlockPos wall = BlockPos.containing(chest.subtract(0, 0, 1));
                helper.getLevel().setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                player.attack(zombie);
                helper.assertTrue(zombie.getHealth() == health, "the server accepted melee through a solid block");
                helper.getLevel().setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());

                Vec3 limb = exposedMeleePoint(zombie);
                helper.assertTrue(limb != null, "no physical limb extended outside the upright box");
                aimMelee(player, limb.add(0, 1.6, 0), limb);
                eye = player.getEyePosition();
                end = eye.add(player.getLookAngle().scale(player.entityInteractionRange()));
                helper.assertTrue(zombie.getBoundingBox().inflate(zombie.getPickRadius()).clip(eye, end).isEmpty(),
                        "the test must strike outside the old box");
                var picked = MeleePicking.pick(player, eye, end, new AABB(eye, end).inflate(1), entity -> entity == zombie, 9, 1);
                helper.assertTrue(picked != null && picked.getEntity() == zombie, "the crosshair missed the prone body");
                player.attack(zombie);
                helper.assertTrue(zombie.getHealth() < health && !BloodMarks.data(zombie).getList("Marks", Tag.TAG_COMPOUND).isEmpty(),
                        "the exposed part did not take damage and leave a mark");

                zombie.hurt(helper.getLevel().damageSources().genericKill(), 1000);
                var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, zombie.getBoundingBox().inflate(2),
                        RagdollEntity::isCorpse);
                helper.assertTrue(corpses.size() == 1, "the victim did not leave a corpse");
                var corpse = corpses.get(0);
                Vec3 corpseChest = HostEnvironmentTestAccess.chest(corpse);
                aimMelee(player, corpseChest.add(0, 1.4, 0), corpseChest);
                corpse.physicsBody().lastHit = null;
                player.attack(corpse);
                helper.assertTrue(corpse.physicsBody().lastHit != null, "melee did not reach the physical corpse");
            } finally {
                ClientBodies.remove(zombie.getId());
                player.discard();
            }
            helper.succeed();
        });
    }

    private static Vec3 exposedMeleePoint(Zombie zombie) {
        double[] pose = BodyManager.bloodPose(zombie);
        AABB upright = zombie.getBoundingBox().inflate(zombie.getPickRadius() + 0.02);
        for (int part = Skeleton.R_UARM; part < Skeleton.PARTS; part++) {
            int offset = part * 7;
            double[] local = M.mul(Skeleton.BIND_CENTER[part], BipedSize.ADULT.part(part));
            double[] point = M.add(Arrays.copyOfRange(pose, offset, offset + 3),
                    M.rot(Arrays.copyOfRange(pose, offset + 3, offset + 7), local));
            if (point[0] < upright.minX || point[0] > upright.maxX || point[2] < upright.minZ || point[2] > upright.maxZ) {
                return new Vec3(point[0], point[1], point[2]);
            }
        }
        return null;
    }

    private static void aimMelee(ServerPlayer player, Vec3 eye, Vec3 at) {
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "mob_melee_prone")
    public static void meleeGoalHitsTheBodyOutsideItsOriginalRange(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        range(helper);
        helper.runAfterDelay(7, () -> topple(helper, zombie));
        helper.runAfterDelay(35, () -> {
            Vec3 chest = BodyManager.drawnChest(zombie);
            var golem = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(1, 1, 1));
            golem.setNoAi(true);
            golem.setPos(chest.x, zombie.getY(), chest.z - 1);
            float health = zombie.getHealth();
            var goal = new MeleeAttackGoal(golem, 1, true) {
                void tryStrike(LivingEntity target) {
                    checkAndPerformAttack(target);
                }
            };
            helper.assertTrue(golem.isWithinMeleeAttackRange(zombie), "the brain melee reach missed the prone body");
            goal.tryStrike(zombie);
            helper.assertTrue(zombie.getHealth() < health, "the melee goal did not use its physical reach");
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

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "walkway", timeoutTicks = 180, batch = "rifle_walk")
    public static void armedZombieWalksForwardWithTargetBehind(GameTestHelper helper) throws ReflectiveOperationException {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 12; z++)
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        // removeFreeWill clears movement goals, but vanilla and HYW can still retarget the mob.
        zombie.targetSelector.removeAllGoals(goal -> true);
        zombie.setBaby(false);
        zombie.setYRot(0);
        zombie.setYBodyRot(0);
        zombie.setOnGround(true);
        zombie.setItemInHand(InteractionHand.MAIN_HAND, testGun("ak47"));
        var target = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 1, 0));
        // Mobs TaCZ adds new AI goals on equipment change. Clear those after the
        // event, so this fixture can prescribe a path independently of its target.
        helper.runAfterDelay(5, () -> {
            zombie.removeFreeWill();
            zombie.targetSelector.removeAllGoals(goal -> true);
            zombie.setTarget(target);
            BlockPos end = helper.absolutePos(new BlockPos(2, 1, 10));
            helper.assertTrue(zombie.getNavigation().moveTo(end.getX() + .5, end.getY(), end.getZ() + .5, 1),
                    "no route along the rifle test lane");
        });
        double start = zombie.getZ();
        helper.runAfterDelay(165, () -> helper.fail("age=" + zombie.tickCount + " progress=" + (zombie.getZ() - start)
                + " live=" + zombie.isAlive() + " body=" + BodyManager.hasBody(zombie)
                + " path=" + !zombie.getNavigation().isDone() + " held=" + zombie.getMainHandItem()));
        helper.onEachTick(() -> {
            if (!BodyManager.hasBody(zombie)) return;
            double[] pose = BodyManager.bloodPose(zombie);
            int head = Skeleton.HEAD * 7, body = Skeleton.BODY * 7;
            var gaze = M.rot(java.util.Arrays.copyOfRange(pose, head + 3, head + 7), new double[]{0, 0, -1});
            var chest = M.rot(java.util.Arrays.copyOfRange(pose, body + 3, body + 7), new double[]{0, 0, -1});
            helper.assertTrue(M.dot(gaze, chest) > .5, "head turned through the shoulders");
            if (zombie.getZ() > start + 4) {
                helper.assertTrue(zombie.getTarget() == target, "unexpected walking target " + zombie.getTarget());
                helper.assertTrue(dev.ragdoll.forge.body.HumanoidGun.holding(zombie),
                        "lost rifle while walking, held=" + zombie.getMainHandItem() + ", passenger=" + zombie.isPassenger());
                helper.assertTrue(BodyManager.usesPhysicalWalking(zombie) && chest[2] > .55, "walked backwards");
                helper.succeed();
            }
        });
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 80, batch = "zombie_gun")
    public static void taczBulletDisarmsLivingZombie(GameTestHelper helper) throws ReflectiveOperationException {
        Zombie zombie = zombieOnFloor(helper);
        zombie.setBaby(false);
        zombie.setLeftHanded(false);
        zombie.setYRot(135);
        zombie.setYBodyRot(135);
        zombie.setYHeadRot(135);
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
        zombie.setHealth(200);
        var shooter = range(helper);
        zombie.setItemInHand(InteractionHand.MAIN_HAND, testGun("ak47"));
        zombie.setTarget(shooter);
        zombie.setOnGround(true);
        var held = new org.joml.Quaternionf();
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(BodyManager.hasBody(zombie), "no gun pose: " + zombie.getMainHandItem()
                    + " ground=" + zombie.onGround() + " alive=" + zombie.isAlive() + " age=" + zombie.tickCount
                    + " ticking=" + helper.getLevel().isPositionEntityTicking(zombie.blockPosition()));
            double[] pose = BodyManager.bloodPose(zombie);
            int part = Skeleton.R_LARM;
            int offset = 7 * part;
            double[] q = java.util.Arrays.copyOfRange(pose, offset + 3, offset + 7);
            double[] wrist = M.rot(q, new double[]{6.0 / 16, -10.5 / 16, 0});
            Vec3 point = new Vec3(pose[offset]+wrist[0], pose[offset+1]+wrist[1], pose[offset+2]+wrist[2]);
            // Fire along the actual forearm. A fixed world axis can enter at the elbow first.
            double[] outward = M.rot(q, new double[]{0, -1.2, 0});
            Vec3 from = point.add(outward[0], outward[1], outward[2]);
            var contact = BodyManager.projectileContact(zombie, from, point);
            // The support hand may screen the trigger hand. Both are gripping this rifle.
            helper.assertTrue(contact != null && (contact.part() == part || contact.part() == Skeleton.L_LARM)
                    && contact.localY() <= -9.0 / 16, "no clear line to the raised grip: " + contact);
            helper.assertTrue(contact.gunPose() != null, "missing pre-impact gun transform");
            held.set(contact.gunPose().rotation());
            try {
                fireTacz(helper, shooter, "ak47", from, point);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not fire test rifle", e);
            }
        });
        helper.runAfterDelay(23, () -> {
            helper.assertTrue(zombie.isAlive() && zombie.getHealth() < 200, "expected a nonlethal bullet wound");
            helper.assertTrue(zombie.getMainHandItem().isEmpty(), "rifle remained in the wounded hand");
            var drops = helper.getLevel().getEntitiesOfClass(dev.ragdoll.forge.entity.DroppedWeaponEntity.class,
                    zombie.getBoundingBox().inflate(5), drop -> dev.ragdoll.forge.body.ItemPhysics.isTaczGun(drop.getItem()));
            helper.assertTrue(drops.size() == 1, "expected one dropped gun");
            var dropped = drops.getFirst().initialOrientation().rotateX((float) (Math.PI / 2));
            // The bullet travels after the test's raycast. Allow slight motion until contact.
            helper.assertTrue(Math.abs(dropped.dot(held)) > .999f, "bullet impact snapped the rifle out of alignment");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 100, batch = "tacz_limb")
    public static void taczHitsAnExposedLimbOnce(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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
                    NeoForge.EVENT_BUS.unregister(listener);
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
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, (Class) eventType, listener);
        return listener;
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 100, batch = "tacz_empty_box")
    public static void taczHitsTheTargetBehindAnEmptyUprightBox(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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
                witness.discard();
            }));
        });
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 100, batch = "tacz_wall")
    public static void taczStopsAtTheWallBeforeTheDrawnBody(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 120, batch = "tacz_rocket_corpse")
    public static void taczRocketDetonatesOnTheDrawnCorpse(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", timeoutTicks = 100, batch = "tacz_rocket_prone")
    public static void taczRocketDetonatesOnTheDrawnProneZombie(GameTestHelper helper) {
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "The TaCZ integration suite requires its API");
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
            if (event.getExplosion().getDirectSourceEntity() == rocket) {
                blast[0] = event.getExplosion().center();
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        helper.runAfterDelay(12, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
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
}
