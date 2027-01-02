package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CorpseEquipmentOptions;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.fml.ModList;
import org.joml.Quaternionf;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class DroppedItemGameTests {
    private DroppedItemGameTests() {}
    private static CorpseEquipmentOptions.PhysicalDrops prior;

    @net.minecraft.gametest.framework.BeforeBatch(batch = "all_item_physics")
    public static void allDrops(ServerLevel level) {
        prior = CorpseEquipmentOptions.PHYSICAL_DROPS.get();
        CorpseEquipmentOptions.PHYSICAL_DROPS.set(CorpseEquipmentOptions.PhysicalDrops.ALL);
    }

    @net.minecraft.gametest.framework.AfterBatch(batch = "all_item_physics")
    public static void restoreDrops(ServerLevel level) {
        CorpseEquipmentOptions.PHYSICAL_DROPS.set(prior);
    }

    private static double halfHeight(ItemPhysics.State state) {
        return ItemVolume.bounds(state.shape(), Vec3.ZERO, state.orientation(1)).getYsize() * .5;
    }

    @GameTest(template = "empty5x5", timeoutTicks = 50, batch = "all_item_physics")
    public static void ordinaryItemTumblesAndBouncesOffStone(GameTestHelper helper) {
        for (int y = 1; y <= 3; y++) helper.setBlock(new BlockPos(3, y, 2), Blocks.STONE);
        Vec3 start = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
        var item = new ItemEntity(helper.getLevel(), start.x, start.y, start.z, new ItemStack(Items.IRON_SWORD));
        item.setDeltaMovement(.65, 0, 0);
        helper.getLevel().addFreshEntity(item);
        double wall = helper.absolutePos(new BlockPos(3, 1, 2)).getX();
        helper.succeedWhen(() -> {
            var state = ItemPhysics.state(item);
            helper.assertTrue(state != null && state.shape() != null && state.shape().y() > .5f,
                    "global physics did not size the sword");
            helper.assertTrue(item.getDeltaMovement().x < -.05, "stone did not deflect the thrown sword");
            helper.assertTrue(item.getBoundingBox().maxX <= wall + .02, "sword passed into the wall");
        });
    }

    // The barrier roof of the three-block room clips upward throws from eye level.
    @GameTest(template = "cliff", timeoutTicks = 35, batch = "all_item_physics")
    public static void playerTossKeepsItsVanillaThrowVelocityAndNoOpenAirTeleport(GameTestHelper helper) {
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
        player.setPos(origin);
        player.setYRot(-90);
        var drop = player.drop(new ItemStack(Items.APPLE), false);
        helper.assertTrue(drop != null && drop.getDeltaMovement().x > .18, "vanilla did not produce a throw");
        Vec3 start = drop.position();
        Vec3 throwVelocity = drop.getDeltaMovement();
        helper.assertTrue(helper.getLevel().noCollision(drop, drop.getBoundingBox().expandTowards(throwVelocity.scale(2)).inflate(.12)),
                "the two-tick throw path must be clear of the fixture walls and ceiling");
        if (!drop.isAddedToLevel()) helper.getLevel().addFreshEntity(drop);
        var state = ItemPhysics.state(drop);
        state.prepare(drop);
        helper.assertTrue(Math.abs(state.center(1).y - start.y) < 1e-5,
                "open-air spawn teleported vertically: " + state.center(1).y + " vs " + start.y);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(drop.getX() > start.x + .25 && drop.getDeltaMovement().x > .9 * throwVelocity.x,
                    "lost horizontal throw speed from " + throwVelocity + " to " + drop.getDeltaMovement());
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 50, batch = "all_item_physics")
    public static void aShieldReboundsWithoutFlippingItsPoseOnContact(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 start = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 3, 2)));
        var item = new ItemEntity(helper.getLevel(), start.x, start.y, start.z, new ItemStack(Items.SHIELD));
        item.setDeltaMovement(.045, -.5, 0);
        helper.getLevel().addFreshEntity(item);
        helper.succeedWhen(() -> {
            var state = ItemPhysics.state(item);
            helper.assertTrue(state != null && state.shape() != null && state.shape().x() > .65f,
                    "the shield did not use its broad collision shape");
            helper.assertTrue(item.getDeltaMovement().y > .04 && item.getDeltaMovement().y < .14
                            && item.getY() < start.y - 1,
                    "the shield did not rebound off the floor: vy=" + item.getDeltaMovement().y);
            helper.assertTrue(Math.abs(state.orientation(0).dot(state.orientation(1))) > .96f,
                    "landing radically changed the shield's pose within one tick");
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 142, batch = "all_item_physics")
    public static void aVerticalLongItemTopplesAndSleepsUntilSupportIsRemoved(GameTestHelper helper) throws Exception {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 start = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        ItemStack stack = new ItemStack(Items.IRON_SWORD);
        boolean gun = ModList.get().isLoaded("tacz");
        if (gun) {
            var type = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
            var builder = type.getMethod("create").invoke(null);
            builder = type.getMethod("setId", ResourceLocation.class).invoke(builder, ResourceLocation.fromNamespaceAndPath("tacz", "ai_awp"));
            stack = (ItemStack) type.getMethod("build").invoke(builder);
        }
        var item = new ItemEntity(helper.getLevel(), start.x, start.y, start.z, stack);
        item.setDeltaMovement(Vec3.ZERO);
        var state = ItemPhysics.state(item);
        state.initializeOrientation(new Quaternionf());
        state.prepare(item);
        if (gun) helper.assertTrue(state.shape().y() > 1.2f, "the TACZ sniper did not use the long-gun collision size");
        helper.getLevel().addFreshEntity(item);
        var settled = new Quaternionf();
        var position = new org.joml.Vector3d();
        helper.runAtTickTime(75, () -> {
            helper.assertTrue(halfHeight(state) < .20 && state.sleeping(),
                    "the long item did not topple onto its side and go to sleep: half-height " + halfHeight(state)
                            + ", sleeping " + state.sleeping() + ", position " + item.position());
            settled.set(state.orientation(1));
            position.set(item.getX(), item.getY(), item.getZ());
        });
        for (int tick = 76; tick <= 115; tick++) helper.runAtTickTime(tick, () -> {
            float orientation = Math.abs(state.orientation(1).dot(settled));
            double travel = position.distanceSquared(item.getX(), item.getY(), item.getZ());
            helper.assertTrue(orientation > .999999 && travel < 1e-8,
                    "the long item rocked after settling, orientation " + orientation + ", travel squared " + travel
                            + ", velocity " + item.getDeltaMovement() + ", sleeping " + state.sleeping());
        });
        helper.runAtTickTime(116, () -> {
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.AIR);
            }
        });
        helper.runAtTickTime(127, () -> {
            helper.assertTrue(item.getY() < position.y - .12, "removing the floor did not wake the sleeping drop");
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "all_item_physics")
    public static void aDropAtAStairEdgeCannotRotateThroughTheStep(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        var step = new BlockPos(2, 1, 2);
        helper.setBlock(step, Blocks.STONE_BRICK_STAIRS);
        double floor = helper.absolutePos(step).getY();
        Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(step)).add(-.57, 1.1, 0);
        var item = new ItemEntity(helper.getLevel(), start.x, start.y, start.z, new ItemStack(Items.IRON_SWORD));
        item.setDeltaMovement(.08, -.22, 0);
        var state = ItemPhysics.state(item);
        state.initializeOrientation(new Quaternionf().rotateZ(-.55f).rotateX(.86f));
        state.prepare(item);
        helper.getLevel().addFreshEntity(item);
        BlockPos absolute = helper.absolutePos(step);
        var boxes = helper.getLevel().getBlockState(absolute).getCollisionShape(helper.getLevel(), absolute)
                .toAabbs().stream().map(box -> box.move(absolute)).toList();
        for (int tick = 2; tick <= 80; tick++) helper.runAtTickTime(tick, () -> {
            for (AABB box : boxes) {
                helper.assertTrue(!ItemVolume.intersects(state.shape(), item.position(), state.orientation(1), box.deflate(.015)),
                        "a rotating sword penetrated the stair: " + item.position());
            }
            helper.assertTrue(item.getY() >= floor - .001, "the sword fell through the floor");
        });
        helper.runAtTickTime(85, () -> {
            helper.assertTrue(state.sleeping(), "item kept moving at the staircase: " + item.position()
                    + ", velocity " + item.getDeltaMovement() + ", half-height " + halfHeight(state));
            helper.succeed();
        });
    }

    @GameTest(template = "cliff", timeoutTicks = 60, batch = "all_item_physics")
    public static void iceSlidesFartherThanStone(GameTestHelper helper) {
        // The 1.21.1 test runner encloses structures in barriers. Both surfaces need the entire slide.
        for (int x = 0; x < 16; x++) {
            helper.setBlock(new BlockPos(x, 0, 1), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 0, 3), Blocks.PACKED_ICE);
        }
        Vec3 stoneStart = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 1))).add(0, .22, 0);
        Vec3 iceStart = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 3))).add(0, .22, 0);
        var onStone = new ItemEntity(helper.getLevel(), stoneStart.x, stoneStart.y, stoneStart.z, new ItemStack(Items.STONE));
        var onIce = new ItemEntity(helper.getLevel(), iceStart.x, iceStart.y, iceStart.z, new ItemStack(Items.STONE));
        onStone.setDeltaMovement(.35, 0, 0);
        onIce.setDeltaMovement(.35, 0, 0);
        helper.getLevel().addFreshEntity(onStone);
        helper.getLevel().addFreshEntity(onIce);
        helper.runAtTickTime(35, () -> {
            double stoneDist = onStone.getX() - stoneStart.x;
            double iceDist = onIce.getX() - iceStart.x;
            helper.assertTrue(iceDist > stoneDist + .4,
                    "packed ice did not let item slide farther than stone: ice=" + iceDist + ", stone=" + stoneDist);
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void playerWalkingPushesDroppedItem(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 itemAt = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2))).add(0, .25, 0);
        var item = new ItemEntity(helper.getLevel(), itemAt.x, itemAt.y, itemAt.z, new ItemStack(Items.IRON_SWORD));
        item.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(item);
        var player = new net.neoforged.neoforge.common.util.FakePlayer(helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ItemPusher"));
        player.setPos(itemAt.x - .9, itemAt.y - .2, itemAt.z);
        helper.getLevel().players().add(player);
        helper.runAtTickTime(3, () -> player.setPos(itemAt.x - .35, itemAt.y - .2, itemAt.z));
        helper.runAtTickTime(4, () -> player.setPos(itemAt.x + .20, itemAt.y - .2, itemAt.z));
        helper.runAtTickTime(8, () -> {
            try {
                helper.assertTrue(item.getX() > itemAt.x + .12,
                        "walking player did not push the dropped item: x=" + item.getX() + " vs " + itemAt.x);
                helper.succeed();
            } finally {
                helper.getLevel().players().remove(player);
                player.discard();
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 60, batch = "all_item_physics")
    public static void playerSwordThrowFliesForwardWithoutStickingAndPlaysImpactSound(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        var level = helper.getLevel();
        var player = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "SwordThrower"));
        Vec3 origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 2)));
        player.setPos(origin.x, origin.y, origin.z);
        player.setYRot(-90);
        player.setXRot(0);
        level.players().add(player);
        int[] impactSounds = {0};
        java.util.function.Consumer<net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == level && event.getPosition().distanceToSqr(origin) < 64) {
                impactSounds[0]++;
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
        ItemEntity drop = null;
        try {
            drop = player.drop(new ItemStack(Items.IRON_SWORD), false, true);
            helper.assertTrue(drop != null, "player drop returned null");
            if (!drop.isAddedToLevel()) level.addFreshEntity(drop);
            ItemEntity thrown = drop;
            helper.runAtTickTime(4, () -> {
                helper.assertTrue(!player.getBoundingBox().intersects(thrown.getBoundingBox()),
                        "thrown iron sword stayed trapped in the player's body: " + thrown.position());
                helper.assertTrue(thrown.getX() > origin.x + 1.0 && thrown.getDeltaMovement().x > .22,
                        "thrown sword did not fly forward along look direction: x=" + thrown.getX()
                                + " vs " + origin.x + ", vx=" + thrown.getDeltaMovement().x);
            });
            helper.runAtTickTime(40, () -> {
                try {
                    helper.assertTrue(thrown.getX() > origin.x + 2.0,
                            "thrown sword fell at player's feet instead of throwing forward: x=" + thrown.getX()
                                    + " vs " + origin.x);
                    helper.assertTrue(impactSounds[0] > 0, "dropped iron sword played no impact sound on landing");
                    helper.succeed();
                } finally {
                    net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
                    level.players().remove(player);
                    player.discard();
                    thrown.discard();
                }
            });
        } catch (RuntimeException e) {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
            level.players().remove(player);
            player.discard();
            if (drop != null) drop.discard();
            throw e;
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 60, batch = "all_item_physics")
    public static void farCoordinatesPreserveItemPhysicsPrecision(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = new BlockPos(100_000, 200, -100_000);
        int cx = base.getX() >> 4, cz = base.getZ() >> 4;
        level.setChunkForced(cx, cz, true);
        ItemEntity item = null;
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                    for (int dy = 1; dy <= 4; dy++) {
                        level.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            Vec3 start = Vec3.atCenterOf(base.above(2));
            item = new ItemEntity(level, start.x, start.y, start.z, new ItemStack(Items.IRON_SWORD));
            item.setDeltaMovement(Vec3.ZERO);
            var state = ItemPhysics.state(item);
            state.initializeOrientation(new Quaternionf().rotateX(0.35f).rotateZ(0.25f));
            state.prepare(item);
            level.addFreshEntity(item);
            ItemEntity tracked = item;
            helper.runAtTickTime(50, () -> {
                try {
                    helper.assertTrue(state.sleeping() && tracked.getY() > base.getY() + 1.0 && tracked.getY() < base.getY() + 1.3
                                    && halfHeight(state) < .2,
                            "far-coordinate item failed to settle cleanly: y=" + tracked.getY()
                                    + ", sleeping=" + state.sleeping() + ", halfH=" + halfHeight(state));
                    helper.succeed();
                } finally {
                    tracked.discard();
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            level.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
                        }
                    }
                    level.setChunkForced(cx, cz, false);
                }
            });
        } catch (RuntimeException e) {
            if (item != null) item.discard();
            level.setChunkForced(cx, cz, false);
            throw e;
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void pickupRayUsesReachAndStopsAtBlocks(GameTestHelper helper) {
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        Vec3 eye = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        Vec3 target = eye.add(2, 0, 0);
        var drop = new ItemEntity(helper.getLevel(), target.x, target.y, target.z, new ItemStack(Items.APPLE));
        drop.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(drop);
        ItemPhysics.state(drop).prepare(drop);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
        helper.assertTrue(ItemPickup.aimedAt(player) == drop, "the look ray missed an accessible item");
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.STONE);
        helper.assertTrue(ItemPickup.aimedAt(player) == null, "pickup ray passed through a block");
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.AIR);
        drop.discard();
        // Creative and modded players can reach five blocks or more. Keep the entire shape out of range.
        var far = new ItemEntity(helper.getLevel(), eye.x + player.entityInteractionRange() + 1, eye.y, eye.z, new ItemStack(Items.APPLE));
        far.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(far);
        ItemPhysics.state(far).prepare(far);
        helper.assertTrue(ItemPickup.pickupBody(far) != null, "distant drop did not initialize");
        helper.assertTrue(ItemPickup.aimedAt(player) == null, "pickup ray exceeded reach");
        far.discard();
        player.discard();
        helper.succeed();
    }

    @GameTest(template = "empty5x5", batch = "item_pickup_ray")
    public static void ordinaryDropsStayAutomaticAndDoNotInterceptUse(GameTestHelper helper) {
        var oldScope = CorpseEquipmentOptions.PHYSICAL_DROPS.get();
        var oldPickup = CorpseEquipmentOptions.PICKUP.get();
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 eye = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        Vec3 at = eye.add(1, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
        var drop = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, new ItemStack(Items.DIAMOND, 2));
        try {
            helper.assertTrue(CorpseEquipmentOptions.PICKUP.getDefault() == CorpseEquipmentOptions.Pickup.AUTOMATIC,
                    "new configurations should collect automatically");
            CorpseEquipmentOptions.PICKUP.set(CorpseEquipmentOptions.Pickup.RIGHT_CLICK);
            CorpseEquipmentOptions.PHYSICAL_DROPS.set(CorpseEquipmentOptions.PhysicalDrops.RAGDOLL);
            drop.setNoPickUpDelay();
            drop.setDeltaMovement(Vec3.ZERO);
            helper.getLevel().addFreshEntity(drop);
            helper.assertTrue(ItemPickup.pickupBody(drop) == null && ItemPickup.aimedAt(player) == null,
                    "a vanilla drop intercepted Use");
            ItemPickup.pickUp(player);
            helper.assertTrue(!drop.isRemoved(), "manual pickup collected a vanilla drop");
            CorpseEquipmentOptions.PHYSICAL_DROPS.set(CorpseEquipmentOptions.PhysicalDrops.ALL);
            helper.assertTrue(ItemPickup.pickupBody(drop) == null, "uninitialized item blocked vanilla pickup");
            ItemPhysics.state(drop).prepare(drop);
            helper.assertTrue(ItemPickup.aimedAt(player) == drop, "simulated ordinary item not selectable in ALL mode");
            CorpseEquipmentOptions.PHYSICAL_DROPS.set(CorpseEquipmentOptions.PhysicalDrops.RAGDOLL);
            helper.assertTrue(ItemPickup.pickupBody(drop) == null && ItemPickup.aimedAt(player) == null,
                    "stale physics pose intercepted Use after scope change");
            ItemPhysics.state(drop).prepare(drop);
            drop.playerTouch(player);
            helper.assertTrue(drop.isRemoved() && player.getInventory().countItem(Items.DIAMOND) == 2,
                    "ordinary items no longer collect on contact");
        } finally {
            CorpseEquipmentOptions.PHYSICAL_DROPS.set(oldScope);
            CorpseEquipmentOptions.PICKUP.set(oldPickup);
            drop.discard();
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "item_pickup_ray")
    public static void physicalWeaponCanBePickedUpOnceWithMetadata(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var weapon = new ItemStack(Items.IRON_SWORD);
        weapon.setDamageValue(13);
        weapon.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Physical pickup"));
        var at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        helper.assertTrue(CorpseEquipment.dropPhysical(player, weapon, at, Vec3.ZERO), "physical drop was rejected");
        helper.runAfterDelay(4, () -> {
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(4),
                    item -> ItemStack.matches(item.getItem(), weapon));
            helper.assertTrue(drops.size() == 1, "physical drop disappeared or duplicated");
            var drop = drops.get(0);
            var state = ItemPhysics.state(drop);
            helper.assertTrue(state != null && state.active(), "physical drop did not initialize");
            Vec3 target = state.center(1);
            player.setPos(target.x + 2, target.y - player.getEyeHeight(), target.z);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
            drop.setNoPickUpDelay();
            var previous = CorpseEquipmentOptions.PICKUP.get();
            try {
                CorpseEquipmentOptions.PICKUP.set(CorpseEquipmentOptions.Pickup.RIGHT_CLICK);
                ItemPickup.pickUp(player);
                ItemPickup.pickUp(player);
                helper.assertTrue(drop.isRemoved() && player.getInventory().countItem(Items.IRON_SWORD) == 1,
                        "physical pickup failed or duplicated the weapon");
                helper.assertTrue(player.getInventory().items.stream().anyMatch(item -> ItemStack.matches(item, weapon)),
                        "physical pickup lost weapon metadata");
            } finally {
                CorpseEquipmentOptions.PICKUP.set(previous);
                player.discard();
                drop.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void manualPickupUsesTheVanillaInventoryTransfer(GameTestHelper helper) {
        var priorMode = CorpseEquipmentOptions.PICKUP.get();
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 eye = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 2, 2)));
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        Vec3 target = eye.add(2, 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
        var drop = new ItemEntity(helper.getLevel(), target.x, target.y, target.z, new ItemStack(Items.EMERALD, 3));
        drop.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(drop);
        try {
            ItemPhysics.state(drop).prepare(drop);
            CorpseEquipmentOptions.PICKUP.set(CorpseEquipmentOptions.Pickup.RIGHT_CLICK);
            drop.setPickUpDelay(5);
            ItemPickup.pickUp(player);
            helper.assertTrue(!drop.isRemoved(), "manual pickup ignored pickup delay");
            drop.setNoPickUpDelay();
            ItemPickup.pickUp(player);
            helper.assertTrue(drop.isRemoved() && player.getInventory().countItem(Items.EMERALD) == 3,
                    "manual pickup did not collect the aimed stack exactly once");
        } finally {
            CorpseEquipmentOptions.PICKUP.set(priorMode);
            drop.discard();
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void nearbyIdenticalPhysicalDropsMergeIntoOneStack(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 center = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        var spawned = new java.util.ArrayList<ItemEntity>(8);
        for (int i = 0; i < 8; i++) {
            double ox = ((i % 3) - 1) * 0.35;
            double oy = 0.25 + (i / 3) * 0.12;
            double oz = ((i / 3) - 1) * 0.30;
            var item = new ItemEntity(helper.getLevel(), center.x + ox, center.y + oy, center.z + oz,
                    new ItemStack(Items.COBBLESTONE, 1));
            item.setDeltaMovement(Vec3.ZERO);
            helper.getLevel().addFreshEntity(item);
            spawned.add(item);
        }
        AABB area = AABB.ofSize(center.add(0, 1.0, 0), 5.0, 4.0, 5.0);
        helper.runAtTickTime(20, () -> {
            try {
                var alive = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, net.minecraft.world.entity.Entity::isAlive);
                helper.assertTrue(alive.size() == 1 && alive.get(0).getItem().getCount() == 8,
                        "expected 1 merged stack of 8, found " + alive.size() + " items");
                helper.succeed();
            } finally {
                spawned.forEach(ItemEntity::discard);
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void differentItemsAndUnstackableToolsDoNotMerge(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 center = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        var spawned = new java.util.ArrayList<ItemEntity>(4);
        ItemStack[] stacks = {
                new ItemStack(Items.COBBLESTONE, 1),
                new ItemStack(Items.STONE, 1),
                new ItemStack(Items.IRON_SWORD, 1),
                new ItemStack(Items.IRON_SWORD, 1)
        };
        for (int i = 0; i < stacks.length; i++) {
            var item = new ItemEntity(helper.getLevel(), center.x + (i - 1.5) * 0.22, center.y + 0.25, center.z, stacks[i]);
            item.setDeltaMovement(Vec3.ZERO);
            helper.getLevel().addFreshEntity(item);
            spawned.add(item);
        }
        AABB area = AABB.ofSize(center.add(0, 1.0, 0), 5.0, 4.0, 5.0);
        helper.runAtTickTime(15, () -> {
            try {
                var alive = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, net.minecraft.world.entity.Entity::isAlive);
                helper.assertTrue(alive.size() == 4 && alive.stream().allMatch(e -> e.getItem().getCount() == 1),
                        "expected 4 unmerged items, found " + alive.size());
                helper.succeed();
            } finally {
                spawned.forEach(ItemEntity::discard);
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void partialStacksTopUpToMaxAndCondenseEntityCount(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 center = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        Vec3[] offsets = {
                new Vec3(-0.30, 0.25, 0),
                new Vec3(0.30, 0.25, 0),
                new Vec3(0, 0.25, 0.30)
        };
        var spawned = new java.util.ArrayList<ItemEntity>(3);
        for (Vec3 offset : offsets) {
            var item = new ItemEntity(helper.getLevel(), center.x + offset.x, center.y + offset.y, center.z + offset.z,
                    new ItemStack(Items.COBBLESTONE, 40));
            item.setDeltaMovement(Vec3.ZERO);
            helper.getLevel().addFreshEntity(item);
            spawned.add(item);
        }
        AABB area = AABB.ofSize(center.add(0, 1.0, 0), 5.0, 4.0, 5.0);
        helper.runAtTickTime(20, () -> {
            try {
                var alive = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, net.minecraft.world.entity.Entity::isAlive);
                int total = alive.stream().mapToInt(e -> e.getItem().getCount()).sum();
                int[] counts = alive.stream().mapToInt(e -> e.getItem().getCount()).sorted().toArray();
                helper.assertTrue(alive.size() == 2 && total == 120 && counts[0] == 56 && counts[1] == 64,
                        "expected 2 stacks [56, 64], found count=" + alive.size() + ", total=" + total);
                helper.succeed();
            } finally {
                spawned.forEach(ItemEntity::discard);
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void wallSeparatesIdenticalDropsFromMerging(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        for (int y = 1; y <= 2; y++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(2, y, z), Blocks.COBBLESTONE_WALL);
        }
        Vec3 wallOrigin = Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        var left = new ItemEntity(helper.getLevel(), wallOrigin.x - 0.02, wallOrigin.y + 0.25, wallOrigin.z + 0.5,
                new ItemStack(Items.COBBLESTONE, 1));
        var right = new ItemEntity(helper.getLevel(), wallOrigin.x + 1.02, wallOrigin.y + 0.25, wallOrigin.z + 0.5,
                new ItemStack(Items.COBBLESTONE, 1));
        left.setDeltaMovement(Vec3.ZERO);
        right.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(left);
        helper.getLevel().addFreshEntity(right);
        AABB area = AABB.ofSize(wallOrigin.add(0.5, 1.0, 0.5), 5.0, 4.0, 5.0);
        helper.runAtTickTime(20, () -> {
            try {
                var alive = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, net.minecraft.world.entity.Entity::isAlive);
                helper.assertTrue(alive.size() == 2 && alive.stream().allMatch(e -> e.getItem().getCount() == 1),
                        "wall-separated items should not merge, found " + alive.size() + " items");
                helper.succeed();
            } finally {
                left.discard();
                right.discard();
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "all_item_physics")
    public static void thinGlassPanePreventsCloseRangeMerge(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        for (int y = 1; y <= 2; y++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(2, y, z), Blocks.GLASS_PANE);
        }
        Vec3 paneOrigin = Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        var left = new ItemEntity(helper.getLevel(), paneOrigin.x + 0.34, paneOrigin.y + 0.25, paneOrigin.z + 0.5,
                new ItemStack(Items.APPLE, 1));
        var right = new ItemEntity(helper.getLevel(), paneOrigin.x + 0.66, paneOrigin.y + 0.25, paneOrigin.z + 0.5,
                new ItemStack(Items.APPLE, 1));
        left.setDeltaMovement(Vec3.ZERO);
        right.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(left);
        helper.getLevel().addFreshEntity(right);
        AABB area = AABB.ofSize(paneOrigin.add(0.5, 1.0, 0.5), 5.0, 4.0, 5.0);
        helper.runAtTickTime(20, () -> {
            try {
                var alive = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, net.minecraft.world.entity.Entity::isAlive);
                helper.assertTrue(alive.size() == 2 && alive.stream().allMatch(e -> e.getItem().getCount() == 1),
                        "glass pane should block close-range merge, found " + alive.size() + " items");
                helper.succeed();
            } finally {
                left.discard();
                right.discard();
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 80, batch = "all_item_physics")
    public static void regionSeamDoesNotBlockPhysicalMerge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = new BlockPos(512, 200, 0);
        int cx1 = 511 >> 4, cx2 = 512 >> 4, cz = 0;
        level.setChunkForced(cx1, cz, true);
        level.setChunkForced(cx2, cz, true);
        level.getChunk(cx1, cz);
        level.getChunk(cx2, cz);
        var spawned = new java.util.ArrayList<ItemEntity>(2);
        for (int dx = -2; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 1; dy <= 3; dy++) {
                    level.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
        helper.runAtTickTime(5, () -> {
            var left = new ItemEntity(level, 511.80, 201.25, 0.5, new ItemStack(Items.COBBLESTONE, 1));
            var right = new ItemEntity(level, 512.20, 201.25, 0.5, new ItemStack(Items.COBBLESTONE, 1));
            left.setDeltaMovement(Vec3.ZERO);
            right.setDeltaMovement(Vec3.ZERO);
            ItemPhysics.state(left).prepare(left);
            ItemPhysics.state(right).prepare(right);
            level.addFreshEntity(left);
            level.addFreshEntity(right);
            spawned.add(left);
            spawned.add(right);
        });
        helper.runAtTickTime(45, () -> {
            try {
                helper.assertTrue(spawned.size() == 2, "seam test items were not spawned");
                var left = spawned.get(0);
                var right = spawned.get(1);
                long aliveCount = spawned.stream().filter(ItemEntity::isAlive).count();
                int total = spawned.stream().filter(ItemEntity::isAlive).mapToInt(e -> e.getItem().getCount()).sum();
                helper.assertTrue(aliveCount == 1 && total == 2,
                        "region seam prevented merge: alive=" + aliveCount + ", total=" + total
                                + ", leftPos=" + left.position() + ", rightPos=" + right.position());
                helper.succeed();
            } finally {
                spawned.forEach(ItemEntity::discard);
                for (int dx = -2; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        level.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
                    }
                }
                level.setChunkForced(cx1, cz, false);
                level.setChunkForced(cx2, cz, false);
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "equipment_merge_age")
    public static void equipmentDoesNotRefreshAnOlderStacksExpiry(GameTestHelper h) {
        var owner = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
        for (int count : new int[]{2, 1}) {
            h.assertTrue(CorpseEquipment.dropPhysical(owner, new ItemStack(Items.IRON_INGOT, count),
                    owner.position().add(0, .3, 0), Vec3.ZERO), "could not release equipment");
        }
        var drops = h.getLevel().getEntitiesOfClass(dev.ragdoll.forge.entity.DroppedWeaponEntity.class,
                owner.getBoundingBox().inflate(2), drop -> drop.getItem().is(Items.IRON_INGOT));
        h.assertTrue(drops.size() == 2, "expected two equipment stacks");
        ItemEntity older = drops.get(0).getItem().getCount() == 2 ? drops.get(0) : drops.get(1);
        ItemEntity newer = drops.get(0) == older ? drops.get(1) : drops.get(0);
        h.assertTrue(ItemMerging.canMergePair(older, newer), "same-age drops should still stack");
        ((dev.ragdoll.forge.mixin.ItemEntityAccessor) older).activeragdoll$setAge(older.lifespan - 1);
        h.assertTrue(!ItemMerging.canMergePair(older, newer), "merging would refresh the older equipment");
        h.runAfterDelay(3, () -> {
            h.assertTrue(older.isRemoved() && newer.isAlive() && newer.getItem().getCount() == 1,
                    "the old stack did not expire independently");
            newer.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "item_merge_mixed")
    public static void ordinaryItemDoesNotMergeIntoDroppedWeaponEntity(GameTestHelper helper) {
        var priorMode = CorpseEquipmentOptions.PHYSICAL_DROPS.get();
        CorpseEquipmentOptions.PHYSICAL_DROPS.set(CorpseEquipmentOptions.PhysicalDrops.RAGDOLL);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Vec3 center = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        var plain = new ItemEntity(helper.getLevel(), center.x - 0.1, center.y + 0.25, center.z,
                new ItemStack(Items.IRON_INGOT, 1));
        var weapon = dev.ragdoll.forge.RagdollForge.DROPPED_WEAPON.get().create(helper.getLevel());
        helper.assertTrue(weapon != null, "failed to create DroppedWeaponEntity");
        weapon.setPos(center.x + 0.1, center.y + 0.25, center.z);
        weapon.setItem(new ItemStack(Items.IRON_INGOT, 1));
        plain.setDeltaMovement(Vec3.ZERO);
        weapon.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(plain);
        helper.getLevel().addFreshEntity(weapon);
        AABB area = AABB.ofSize(center.add(0, 1.0, 0), 5.0, 4.0, 5.0);
        helper.runAtTickTime(20, () -> {
            try {
                var alive = helper.getLevel().getEntitiesOfClass(ItemEntity.class, area, net.minecraft.world.entity.Entity::isAlive);
                helper.assertTrue(alive.size() == 2 && plain.isAlive() && weapon.isAlive(),
                        "vanilla item merged across physical DroppedWeaponEntity boundary: count=" + alive.size());
                helper.succeed();
            } finally {
                CorpseEquipmentOptions.PHYSICAL_DROPS.set(priorMode);
                plain.discard();
                weapon.discard();
            }
        });
    }
}
