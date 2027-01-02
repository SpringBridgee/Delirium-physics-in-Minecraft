package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.test.RagdollGameTests;
import dev.ragdoll.forge.CorpseEquipmentOptions;
import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class CorpseEquipmentGameTests {
    private static double previousChance;
    @net.minecraft.gametest.framework.BeforeBatch(batch="defaultBatch")
    public static void keepHandsForLootTests(net.minecraft.server.level.ServerLevel level) {
        previousChance=dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.get();
        dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.set(0d);
    }
    @net.minecraft.gametest.framework.AfterBatch(batch="defaultBatch")
    public static void restoreChance(net.minecraft.server.level.ServerLevel level) {
        dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.set(previousChance);
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "ordinary_gun_grip")
    public static void disabledGunPosesKeepHandDisarm(GameTestHelper h) throws Exception {
        var setting = CompatOptions.Feature.GUN_POSES.value();
        boolean previous = setting.get();
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        var target = h.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 1, 4));
        try {
            mob.setBaby(false);
            mob.setLeftHanded(true);
            mob.setTarget(target);
            var rifle = RagdollGameTests.testGun("ak47");
            mob.setItemInHand(InteractionHand.MAIN_HAND, rifle);
            var origin = new double[]{mob.getX(), mob.getY(), mob.getZ()};
            setting.set(true);
            var raised = AnimationFrames.sample(mob, origin, 1);
            h.assertTrue(BodyManager.rangedTarget(mob) != null, "gunner did not aim");
            setting.set(false);
            h.assertTrue(HumanoidGun.holding(mob) && BodyManager.rangedTarget(mob) == null,
                    "gun recognition and pose selection must be independent");
            h.assertTrue(!java.util.Arrays.deepEquals(raised, AnimationFrames.sample(mob, origin, 1)),
                    "animated gunner kept the dedicated aim pose");
            var body = BodyManager.ensure(mob, h.getLevel()).body;
            double[] pose = body.renderState();
            var held = HumanoidGun.held(mob, pose, false, true);
            var grip = CorpseEquipment.grip(pose, Skeleton.L_LARM, true, body.size().part(Skeleton.L_LARM));
            h.assertTrue(held != null && held.grip().distanceToSqr(grip) < 1e-8, "lost ordinary left grip");
            BodyManager.captureGunRelease(mob, held, new Vec3(0, 0, 1), 3);
            var release = BodyManager.gunRelease(mob);
            h.assertTrue(release != null && release.impulse().z > 0, "lost projectile impulse");
            LimbInjuries.hit(mob, Skeleton.L_LARM, .5f, -.7);
            LimbInjuries.update(mob, body);
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(3),
                    drop -> ItemStack.matches(drop.getItem(), rifle));
            h.assertTrue(mob.getMainHandItem().isEmpty() && drops.size() == 1, "injured hand failed to drop one rifle");
        } finally {
            setting.set(previous);
            mob.discard();
            target.discard();
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void leftHandedZombieDropsRifleOnceOnSupportHandHit(GameTestHelper h) throws Exception {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("tacz"), "Missing integration for CorpseEquipmentGameTests");
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setLeftHanded(true);
        var rifle = RagdollGameTests.testGun("ak47");
        rifle.setHoverName(Component.literal("Grip test"));
        mob.setItemInHand(InteractionHand.MAIN_HAND, rifle);
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        h.assertTrue(HumanoidGun.holding(mob), "unrecognized TaCZ gun");
        LimbInjuries.hit(mob, Skeleton.R_LARM, .5f, -7.0 / 16);
        LimbInjuries.update(mob, body);
        h.assertTrue(HumanoidGun.holding(mob), "elbow graze disarmed the zombie");
        for (int i = 0; i < 2; i++) {
            LimbInjuries.hit(mob, Skeleton.R_LARM, .5f, -11.0 / 16);
            LimbInjuries.update(mob, body);
        }
        var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(3),
                drop -> ItemStack.matches(drop.getItem(), rifle));
        h.assertTrue(mob.getMainHandItem().isEmpty() && drops.size() == 1, "expected one intact rifle");
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void pistolNeedsOnlyTheTriggerHand(GameTestHelper h) throws Exception {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("tacz"), "Missing integration for CorpseEquipmentGameTests");
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setLeftHanded(false);
        mob.setItemInHand(InteractionHand.MAIN_HAND, RagdollGameTests.testGun("glock_17"));
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        body.aimHumanoidGunAt(new double[]{mob.getX(), mob.getEyeY(), mob.getZ() + 6}, false, true, 0);
        h.assertTrue(body.showingHumanoidGun(), "missing raised pistol pose");
        var before = HumanoidGun.raised(mob, body.renderState());
        LimbInjuries.hit(mob, Skeleton.L_LARM, .5f, -.7);
        LimbInjuries.update(mob, body);
        var after = HumanoidGun.raised(mob, body.renderState());
        h.assertTrue(Math.abs(before.rotation().dot(after.rotation())) > .999999f, "injured offhand steered pistol");
        h.assertTrue(HumanoidGun.holding(mob), "pistol slipped from an uninjured trigger hand");
        LimbInjuries.hit(mob, Skeleton.R_LARM, .5f, -.7);
        LimbInjuries.update(mob, body);
        h.assertTrue(mob.getMainHandItem().isEmpty(), "wounded hand retained the pistol");
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void summonedSkeletonKeepsLeftGripAfterEquipmentChange(GameTestHelper h) throws Exception {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("tacz"), "Missing integration for CorpseEquipmentGameTests");
        var level = h.getLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2)));
        var source = level.getServer().createCommandSourceStack().withLevel(level)
                .withPosition(at.add(0, 0, -5)).withSuppressedOutput();
        level.getServer().getCommands().performPrefixedCommand(source, """
                summon skeleton ~ ~ ~5 {Tags:["gun1"],LeftHanded:1b,PersistenceRequired:1b,HandItems:[{id:"tacz:modern_kinetic_gun",Count:1b,tag:{GunId:"tacz:ak47",GunFireMode:"AUTO",GunCurrentAmmoCount:30,HasBulletInBarrel:1b}},{}]}
                """.strip());
        var mobs = level.getEntitiesOfClass(net.minecraft.world.entity.monster.Skeleton.class,
                AABB.ofSize(at, 2, 3, 2), mob -> mob.getTags().contains("gun1"));
        h.assertTrue(mobs.size() == 1, "test summon failed");
        var mob = mobs.get(0);
        h.assertTrue(mob.isLeftHanded(), "join reset the summoned skeleton to right-handed");
        h.assertTrue(HumanoidGun.holding(mob), "missing summoned rifle");
        var pistol = RagdollGameTests.testGun("glock_17");
        h.runAfterDelay(6, () -> {
            h.assertTrue(mob.isLeftHanded(), "equipment change reset the summoned skeleton to right-handed");
            h.assertTrue(HumanoidGun.holding(mob), "summoned rifle lost");
            mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        });
        h.runAfterDelay(8, () -> mob.setItemInHand(InteractionHand.MAIN_HAND, pistol));
        h.runAfterDelay(10, () -> {
            h.assertTrue(mob.isLeftHanded() && HumanoidGun.pistol(mob), "re-equipping a gun changed handedness");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void skeletonRiflePreservesItsModelRotationOnRelease(GameTestHelper h) throws Exception {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("tacz"), "Missing integration for CorpseEquipmentGameTests");
        var mob = h.spawnWithNoFreeWill(EntityType.SKELETON, new BlockPos(2, 1, 2));
        var rifle = RagdollGameTests.testGun("ak47");
        mob.setItemInHand(InteractionHand.MAIN_HAND, rifle);
        mob.setLeftHanded(true);
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        body.aimHumanoidGunAt(new double[]{mob.getX() + 2, mob.getEyeY() + 1, mob.getZ() + 6}, true, false, -.25);
        h.assertTrue(HumanoidGun.holding(mob) && body.showingHumanoidGun(), "missing skeleton rifle pose");
        var before = HumanoidGun.raised(mob, body.renderState());
        LimbInjuries.hit(mob, Skeleton.R_LARM, .5f, -.7);
        LimbInjuries.update(mob, body);
        var drops = h.getLevel().getEntitiesOfClass(DroppedWeaponEntity.class, mob.getBoundingBox().inflate(2),
                drop -> ItemStack.matches(drop.getItem(), rifle));
        h.assertTrue(mob.getMainHandItem().isEmpty() && drops.size() == 1, "skeleton did not drop exactly one rifle");
        var drop = drops.get(0);
        var rotation = drop.initialOrientation().rotateX((float) (Math.PI / 2));
        h.assertTrue(drop.leftHand(), "lost left-hand presentation");
        h.assertTrue(Math.abs(rotation.dot(before.rotation())) > .999999f,
                "held and dropped rifle rotations diverged");
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void pillagerSupportForearmWoundDoesNotTipRifle(GameTestHelper h) throws Exception {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("tacz"), "Missing integration for CorpseEquipmentGameTests");
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
        mob.setLeftHanded(false);
        mob.setItemInHand(InteractionHand.MAIN_HAND, RagdollGameTests.testGun("ak47"));
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        body.aimHumanoidGunAt(new double[]{mob.getX(), mob.getEyeY(), mob.getZ() + 6}, false, false, -.25);
        var before = HumanoidGun.raised(mob, body.renderState());
        LimbInjuries.hit(mob, Skeleton.L_LARM, 3.5f, -7.0 / 16);
        h.assertTrue(LimbInjuries.update(mob, body) && HumanoidGun.holding(mob), "expected a wounded rifle carrier");
        var after = HumanoidGun.raised(mob, body.renderState());
        h.assertTrue(Math.abs(before.rotation().dot(after.rotation())) > .999999f, "sagging arm tilted the rifle");
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = "zombie_grip")
    public static void pillagerUsesServerGunReadinessWithoutLocalTarget(GameTestHelper h) throws Exception {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("tacz"), "Missing integration for CorpseEquipmentGameTests");
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
        mob.setItemInHand(InteractionHand.MAIN_HAND, RagdollGameTests.testGun("ak47"));
        mob.setAggressive(false);
        double[] origin = {mob.getX(), mob.getY(), mob.getZ()};
        var idle = AnimationFrames.gait(mob);
        mob.setTarget(h.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3, 1, 3)));
        var aiming = AnimationFrames.gait(mob);
        h.assertTrue(!idle.gunReady() && aiming.gunReady(), "target change did not update gait");
        var expected = AnimationFrames.sample(mob, origin, 1, aiming);
        mob.setTarget(null);
        mob.setAggressive(false);
        var observed = AnimationFrames.sample(mob, origin, 1, aiming);
        h.assertTrue(java.util.Arrays.deepEquals(expected, observed), "local AI target changed streamed aim");
        h.assertTrue(!java.util.Arrays.deepEquals(observed, AnimationFrames.sample(mob, origin, 1, idle)),
                "pillager ignored aim state");
        h.succeed();
    }

    @GameTest(template="empty5x5", timeoutTicks=40)
    public static void injuredGripUsesOnlyTheRemainingHand(GameTestHelper h) {
        var mob = h.spawn(EntityType.ZOMBIE, new BlockPos(2,1,2));
        mob.setNoAi(true);
        mob.setLeftHanded(false);
        mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var body = BodyManager.ensure(mob,h.getLevel()).body;
        LimbInjuries.hit(mob, dev.ragdoll.physics.Skeleton.R_UARM, mob.getMaxHealth());
        LimbInjuries.update(mob, body);
        h.assertTrue(mob.isLeftHanded() && mob.getMainHandItem().isEmpty(), "injured right hand retained weapon");
        h.assertTrue(mob.equipItemIfPossible(new ItemStack(Items.BOW)).isEmpty(), "one arm picked up a bow");
        h.assertTrue(!mob.equipItemIfPossible(new ItemStack(Items.IRON_SWORD)).isEmpty(), "healthy left hand could not equip sword");
        h.assertTrue(mob.equipItemIfPossible(new ItemStack(Items.DIAMOND_SWORD)).isEmpty(), "occupied hand picked up another weapon");
        LimbInjuries.hit(mob, dev.ragdoll.physics.Skeleton.L_UARM, mob.getMaxHealth());
        LimbInjuries.update(mob, body);
        h.assertTrue(mob.getMainHandItem().isEmpty() && mob.equipItemIfPossible(new ItemStack(Items.IRON_SWORD)).isEmpty(),
                "two injured arms could still hold a sword");
        h.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "disarm_transfer")
    public static void repeatedArmHitsReleaseOnlyOneCopy(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setLeftHanded(false);
        var weapon = new ItemStack(Items.IRON_SWORD);
        weapon.getOrCreateTag().putBoolean("DisarmTransferTest", true);
        mob.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        var level = helper.getLevel();
        var body = BodyManager.ensure(mob, level).body;
        int arm = dev.ragdoll.physics.Skeleton.R_UARM;
        boolean[] reentered = {false};
        java.util.function.Consumer<EntityJoinLevelEvent> listener = event -> {
            if (event.getLevel() != level || reentered[0]
                    || !(event.getEntity() instanceof ItemEntity drop)
                    || !ItemStack.isSameItemSameTags(drop.getItem(), weapon)) return;
            reentered[0] = true;
            LimbInjuries.hit(mob, arm, mob.getMaxHealth());
            LimbInjuries.update(mob, body);
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            LimbInjuries.hit(mob, arm, mob.getMaxHealth());
            LimbInjuries.update(mob, body);
            LimbInjuries.hit(mob, arm, mob.getMaxHealth());
            LimbInjuries.update(mob, body);
            var drops = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(3),
                    drop -> ItemStack.isSameItemSameTags(drop.getItem(), weapon));
            helper.assertTrue(reentered[0] && drops.size() == 1 && drops.get(0).getItem().getCount() == 1,
                    "the disarmed stack must transfer exactly once");
            helper.assertTrue(mob.getMainHandItem().isEmpty(), "the zombie still holds the dropped weapon");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "disarm_transfer")
    public static void rejectedInjuryDropPreservesWeaponForRetry(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setLeftHanded(false);
        var weapon = new ItemStack(Items.IRON_SWORD);
        weapon.setDamageValue(17);
        weapon.setHoverName(Component.literal("Injury rollback"));
        mob.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        var body = BodyManager.ensure(mob, helper.getLevel()).body;
        java.util.function.Consumer<EntityJoinLevelEvent> reject = event -> {
            if (event.getEntity() instanceof ItemEntity item && ItemStack.matches(item.getItem(), weapon)) event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(reject);
        try {
            CorpseEquipment.releaseMobHand(mob, body, InteractionHand.MAIN_HAND, false, null);
            helper.assertTrue(ItemStack.matches(mob.getMainHandItem(), weapon), "rejected spawn lost the weapon");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(reject);
        }
        CorpseEquipment.releaseMobHand(mob, body, InteractionHand.MAIN_HAND, false, null);
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(4),
                item -> ItemStack.matches(item.getItem(), weapon));
        helper.assertTrue(mob.getMainHandItem().isEmpty() && drops.size() == 1,
                "retry did not transfer exactly one weapon with its metadata");
        helper.succeed();
    }

    @GameTest(template="empty5x5", timeoutTicks=40)
    public static void injuredArmsCannotAttackOrRaiseShieldAndRecoverPickup(GameTestHelper h) {
        var mob=h.spawnWithNoFreeWill(EntityType.ZOMBIE,new BlockPos(2,1,2));
        mob.setLeftHanded(false);
        var target=h.spawnWithNoFreeWill(EntityType.COW,new BlockPos(3,1,2));
        var body=BodyManager.ensure(mob,h.getLevel()).body;
        mob.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.SHIELD));
        mob.startUsingItem(InteractionHand.OFF_HAND);
        LimbInjuries.hit(mob,dev.ragdoll.physics.Skeleton.L_UARM,mob.getMaxHealth());
        LimbInjuries.update(mob,body);
        h.assertTrue(!mob.isUsingItem() && !mob.isBlocking(),"injured shield arm kept blocking");
        mob.setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.SHIELD));
        mob.startUsingItem(InteractionHand.OFF_HAND);
        h.assertTrue(!mob.isUsingItem(),"injured arm raised a replacement shield");
        h.assertTrue(!LimbInjuries.blocksMelee(mob),"healthy arm lost unarmed attack");
        LimbInjuries.hit(mob,dev.ragdoll.physics.Skeleton.R_UARM,mob.getMaxHealth());
        LimbInjuries.update(mob,body);
        float health=target.getHealth();
        h.assertTrue(!mob.doHurtTarget(target) && target.getHealth()==health,"two injured arms still dealt melee damage");
        h.assertTrue(mob.equipItemIfPossible(new ItemStack(Items.IRON_SWORD)).isEmpty(),"injured arm picked up sword");
        mob.getPersistentData().remove("RagdollRightArmUntil");
        mob.getPersistentData().remove("RagdollLeftArmUntil");
        LimbInjuries.update(mob,body);
        h.assertTrue(!LimbInjuries.blocksMelee(mob),"recovered arms remained blocked");
        h.assertTrue(!mob.equipItemIfPossible(new ItemStack(Items.IRON_SWORD)).isEmpty(),"recovered hand could not equip sword");
        h.succeed();
    }

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static RagdollEntity killEquipped(GameTestHelper h, float chance) {
        for(int x=0;x<5;x++)for(int z=0;z<5;z++)h.setBlock(new BlockPos(x,0,z),Blocks.STONE);
        var mob=h.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));
        mob.setNoAi(true);mob.setPersistenceRequired();
        var items=new net.minecraft.world.item.Item[]{Items.IRON_SWORD,Items.SHIELD,Items.IRON_HELMET,
                Items.IRON_CHESTPLATE,Items.IRON_LEGGINGS,Items.IRON_BOOTS};
        for(int i=0;i<SLOTS.length;i++) {
            var stack=new ItemStack(items[i]);stack.setDamageValue(7);
            stack.setHoverName(Component.literal("corpse-equipment-"+i));
            stack.enchant(Enchantments.UNBREAKING,2);
            stack.getOrCreateTag().putString("BloodTest","preserved");
            mob.setItemSlot(SLOTS[i],stack);mob.setDropChance(SLOTS[i],chance);
        }
        mob.kill();
        var corpses=h.getLevel().getEntities(RagdollForge.RAGDOLL.get(),c ->
                c.getPersistentData().hasUUID("RagdollSource")
                        && c.getPersistentData().getUUID("RagdollSource").equals(mob.getUUID()));
        h.assertTrue(corpses.size()==1,"death must create exactly one corpse");
        var corpse=corpses.get(0);
        for(int i=0;i<SLOTS.length;i++) {
            var stack=corpse.equipment(SLOTS[i]);
            h.assertTrue(!stack.isEmpty() && stack.getDamageValue()==7 && stack.isEnchanted()
                    && "preserved".equals(stack.getOrCreateTag().getString("BloodTest")),"equipment changed during death");
            h.assertTrue(mob.getItemBySlot(SLOTS[i]).isEmpty(),"host retained duplicate equipment");
        }
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,corpse.getBoundingBox().inflate(3),
                item -> item.getItem().hasCustomHoverName()).isEmpty(),"equipment dropped before looting");
        return corpse;
    }

    private static net.minecraft.world.entity.player.Player aim(GameTestHelper h,RagdollEntity corpse) {
        var player=h.makeMockPlayer();player.getAbilities().instabuild=false;
        double[] pose=corpse.physicsBody().renderState();
        var hit=Wounds.nearest(pose,corpse.position().add(0,1,3),5,corpse.size(),p -> true);
        h.assertTrue(hit!=null,"no physical target");
        var at=new Vec3(hit.world()[0],hit.world()[1],hit.world()[2]);
        player.setPos(at.x,at.y-player.getEyeHeight(),at.z+1.5);
        player.lookAt(EntityAnchorArgument.Anchor.EYES,at);
        return player;
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void guaranteedDropsRemainOnCorpseAndCanBeTakenExactlyOnce(GameTestHelper h) {
        var corpse=killEquipped(h,2);
        try {
            var player=aim(h,corpse);
            for(int i=0;i<8;i++)corpse.interactAt(player,Vec3.ZERO,InteractionHand.MAIN_HAND);
            for(var slot:SLOTS)h.assertTrue(corpse.equipment(slot).isEmpty(),"slot still occupied after looting");
            int count=0;
            for(var stack:player.getInventory().items)if(stack.hasCustomHoverName()) {
                count+=stack.getCount();
                h.assertTrue(stack.getDamageValue()==7 && stack.isEnchanted()
                        && "preserved".equals(stack.getOrCreateTag().getString("BloodTest")),"loot lost original metadata");
            }
            h.assertTrue(count==6,"looting duplicated or lost equipment");
            h.succeed();
        } finally {corpse.discard();}
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void expiredEquipmentCanBeClearedWithCorpse(GameTestHelper h) {
        var prior=dev.ragdoll.forge.CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get();
        var corpse=killEquipped(h,0);
        try {
            dev.ragdoll.forge.CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(dev.ragdoll.forge.CorpseEquipmentOptions.ExpiredEquipment.CLEAR);
            var area=corpse.getBoundingBox().inflate(4);
            h.assertTrue(corpse.expireEquipment(),"cleanup failed");
            for(var slot:SLOTS)h.assertTrue(corpse.equipment(slot).isEmpty(),"cleanup retained equipment");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,area,item -> item.getItem().hasCustomHoverName()).isEmpty(),
                    "clear policy spawned equipment");
            h.succeed();
        } finally {
            dev.ragdoll.forge.CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(prior);
            corpse.discard();
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40, batch = "manual_equipment_cleanup")
    public static void manualClearDropsUnexpiredEquipment(GameTestHelper h) {
        var old = CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get();
        var level = h.getLevel();
        var mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
        ItemStack helmet = new ItemStack(Items.DIAMOND_HELMET);
        helmet.setHoverName(Component.literal("manual-clear-" + mob.getId()));
        mob.setItemSlot(EquipmentSlot.HEAD, helmet);
        try {
            CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(CorpseEquipmentOptions.ExpiredEquipment.CLEAR);
            mob.kill();
            var corpse = corpseOf(h, mob);
            var server = level.getServer();
            int removed = server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withLevel(level).withPermission(4), "ragdoll clear");
            h.assertTrue(removed > 0 && corpse.isRemoved(), "manual cleanup left the corpse");
            var drops = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(5),
                    item -> ItemStack.matches(item.getItem(), helmet));
            h.assertTrue(drops.size() == 1, "manual cleanup must preserve the helmet exactly once");
            drops.forEach(ItemEntity::discard);
            h.succeed();
        } finally {
            CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(old);
        }
    }

    private static RagdollEntity corpseOf(GameTestHelper h, Mob owner) {
        var bodies = h.getLevel().getEntities(RagdollForge.RAGDOLL.get(), corpse ->
                corpse.getPersistentData().hasUUID("RagdollSource")
                        && owner.getUUID().equals(corpse.getPersistentData().getUUID("RagdollSource")));
        h.assertTrue(bodies.size() == 1, "expected exactly one corpse");
        return bodies.get(0);
    }

    private static Mob shieldBearer(GameTestHelper h) throws ReflectiveOperationException {
        var type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(
                new net.minecraft.resources.ResourceLocation("hundred_years_war", "shieldman"));
        h.assertTrue(type != null, "Hundred Years War is missing shieldman");
        Mob mob = (Mob) h.spawn(type, new BlockPos(2, 1, 2));
        mob.removeFreeWill();
        mob.setLeftHanded(false);
        mob.getClass().getMethod("setEquipment", int.class).invoke(mob, 0);
        h.assertTrue(mob.getMainHandItem().is(Items.STONE_SWORD) && mob.getOffhandItem().is(Items.SHIELD),
                "shieldman must start with sword and shield");
        return mob;
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template = "empty5x5", timeoutTicks = 50, batch = "hyw_switch_arm")
    public static void changingMainArmTransfersOneShield(GameTestHelper h) throws ReflectiveOperationException {
        h.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("hundred_years_war"), "Missing integration for CorpseEquipmentGameTests");
        Mob mob = shieldBearer(h);
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        LimbInjuries.hit(mob, Skeleton.R_UARM, mob.getMaxHealth());
        for (int i = 0; i < 2; i++) {
            LimbInjuries.update(mob, body);
            h.assertTrue(mob.isLeftHanded() && mob.getMainHandItem().is(Items.SHIELD)
                    && mob.getOffhandItem().isEmpty(), "visible shield did not move to the remaining arm");
            h.assertTrue(HundredYearsWar.stowedEquipment(mob, EquipmentSlot.OFFHAND).isEmpty()
                    && HundredYearsWar.stowedEquipment(mob, EquipmentSlot.MAINHAND).is(Items.SHIELD),
                    "intrinsic loadout did not follow the visible shield");
        }
        h.runAfterDelay(4, () -> {
            mob.kill();
            var corpse = corpseOf(h, mob);
            h.assertTrue(corpse.equipment(EquipmentSlot.MAINHAND).is(Items.SHIELD)
                    && corpse.equipment(EquipmentSlot.OFFHAND).isEmpty(), "incorrect shield transfer on death");
            var player = aim(h, corpse);
            for (int i = 0; i < 8; i++) corpse.interactAt(player, Vec3.ZERO, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getInventory().countItem(Items.SHIELD) == 1
                    && h.getLevel().getEntitiesOfClass(ItemEntity.class, corpse.getBoundingBox().inflate(5),
                    item -> item.getItem().is(Items.SHIELD)).isEmpty(), "lost or duplicated a shield after looting");
            corpse.discard();
            h.succeed();
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 50, batch = "cancelled_release_death")
    public static void rejectedReleaseGoesToTheNewCorpse(GameTestHelper h) throws ReflectiveOperationException {
        releaseDuringDeath(h, true, false);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 50, batch = "accepted_release_death")
    public static void successfulReleaseDoesNotAlsoGoToTheCorpse(GameTestHelper h) throws ReflectiveOperationException {
        releaseDuringDeath(h, false, false);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 50, batch = "vanishing_release_death")
    public static void rejectedCursedReleaseVanishesOnDeath(GameTestHelper h) throws ReflectiveOperationException {
        releaseDuringDeath(h, true, true);
    }

    private static void releaseDuringDeath(GameTestHelper h, boolean reject, boolean vanishing)
            throws ReflectiveOperationException {
        var level = h.getLevel();
        Mob mob;
        if (!vanishing && net.minecraftforge.fml.ModList.get().isLoaded("hundred_years_war")) {
            mob = shieldBearer(h);
        } else {
            mob = h.spawnWithNoFreeWill(EntityType.PILLAGER, new BlockPos(2, 1, 2));
            mob.setLeftHanded(false);
            var sword = new ItemStack(Items.STONE_SWORD);
            if (vanishing) sword.enchant(Enchantments.VANISHING_CURSE, 1);
            mob.setItemSlot(EquipmentSlot.MAINHAND, sword);
        }
        var body = BodyManager.ensure(mob, level).body;
        var area = mob.getBoundingBox().inflate(6);
        boolean[] entered = {false};
        java.util.function.Consumer<EntityJoinLevelEvent> listener = event -> {
            if (!entered[0] && event.getLevel() == level && event.getEntity() instanceof ItemEntity item
                    && area.contains(item.position()) && item.getItem().is(Items.STONE_SWORD)) {
                entered[0] = true;
                if (reject) event.setCanceled(true);
                mob.kill();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            LimbInjuries.hit(mob, Skeleton.R_UARM, mob.getMaxHealth());
            LimbInjuries.update(mob, body);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        h.assertTrue(entered[0] && !mob.isAlive(), "death callback was not reached");
        var corpse = corpseOf(h, mob);
        h.runAfterDelay(25, () -> {
            var drops = level.getEntitiesOfClass(ItemEntity.class, area, item -> item.getItem().is(Items.STONE_SWORD));
            int held = corpse.equipment(EquipmentSlot.MAINHAND).is(Items.STONE_SWORD) ? 1 : 0;
            h.assertTrue(held == (reject && !vanishing ? 1 : 0) && drops.size() == (reject ? 0 : 1),
                    "wrong number of swords on corpse and ground after host removal");
            drops.forEach(ItemEntity::discard);
            corpse.discard();
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="equipment_expiry_retry")
    public static void zeroChanceEquipmentPersistsAndUnclaimedItemsDropAtExpiry(GameTestHelper h) {
        // A CLEAR test in the default batch also writes this setting. Keep the whole
        // two-tick retry under one policy, including Forge's config reload callbacks.
        var previous = CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get();
        var release = CorpseEquipmentOptions.RELEASE_CHANCE.get();
        try {
            CorpseEquipmentOptions.RELEASE_CHANCE.set(0d);
            CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(CorpseEquipmentOptions.ExpiredEquipment.DROP);
            checkEquipmentRetry(h);
        } finally {
            CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(previous);
            CorpseEquipmentOptions.RELEASE_CHANCE.set(release);
        }
    }

    private static void checkEquipmentRetry(GameTestHelper h) {
        var corpse=killEquipped(h,0);
        var saved=new CompoundTag();corpse.saveWithoutId(saved);corpse.discard();
        saved.putInt("CorpseAge",RagdollEntity.CORPSE_LIFETIME);
        var restored=RagdollForge.RAGDOLL.get().create(h.getLevel());
        restored.load(saved);
        h.assertTrue(h.getLevel().addFreshEntity(restored), "saved corpse not admitted to the level");
        for(var slot:SLOTS)h.assertTrue(!restored.equipment(slot).isEmpty(),"saved equipment lost");
        var area=restored.getBoundingBox().inflate(4);
        int[] rejected = {0};
        java.util.function.Consumer<net.minecraftforge.event.entity.EntityJoinLevelEvent> cancelDrop = event -> {
            if (event.getLevel() == h.getLevel() && event.getEntity() instanceof ItemEntity drop
                    && drop.getItem().hasCustomHoverName() && area.contains(drop.position())) {
                rejected[0]++;
                event.setCanceled(true);
            }
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(cancelDrop);
        try {
            restored.tick();
            h.assertTrue(rejected[0] == SLOTS.length, "expected six rejected spawns, got " + rejected[0]
                    + " with expiry mode " + CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get());
            h.assertTrue(!restored.isRemoved(), "a corpse with rejected equipment drops expired");
            for (var slot : SLOTS) h.assertTrue(!restored.equipment(slot).isEmpty(), "a rejected drop lost one slot");
        } finally {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(cancelDrop);
        }
        restored.tick();
        h.assertTrue(restored.isRemoved(),"corpse did not expire");
        var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,area,item -> item.getItem().hasCustomHoverName());
        h.assertTrue(drops.size()==6,"expiry lost or duplicated equipment");
        restored.dropRemainingEquipment();
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,area,item -> item.getItem().hasCustomHoverName()).size()==6,
                "repeated cleanup duplicated equipment");
        drops.forEach(ItemEntity::discard);h.succeed();
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void fullInventoryDropsLootAndWallsAndOffhandPreventTaking(GameTestHelper h) {
        var corpse=killEquipped(h,0);
        try {
            var player=aim(h,corpse);
            player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.LEAD));
            corpse.interactAt(player,Vec3.ZERO,InteractionHand.MAIN_HAND);
            h.assertTrue(occupied(corpse)==6 && !corpse.leadData().isEmpty(),"lead interaction stripped equipment");
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);player.setShiftKeyDown(true);
            corpse.interactAt(player,Vec3.ZERO,InteractionHand.MAIN_HAND);
            h.assertTrue(occupied(corpse)==6 && corpse.leadData().isEmpty(),"release interaction stripped equipment");
            player.setShiftKeyDown(false);
            for(int i=0;i<player.getInventory().items.size();i++)player.getInventory().items.set(i,new ItemStack(Items.COBBLESTONE,64));
            int before=occupied(corpse);
            corpse.interactAt(player,Vec3.ZERO,InteractionHand.OFF_HAND);
            h.assertTrue(occupied(corpse)==before,"offhand looted twice");
            var eye=player.getEyePosition();
            var wall=BlockPos.containing(eye.add(player.getLookAngle().scale(.5)));
            h.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            corpse.interactAt(player,Vec3.ZERO,InteractionHand.MAIN_HAND);
            h.assertTrue(occupied(corpse)==before,"looted through solid wall");
            h.getLevel().removeBlock(wall,false);
            corpse.interactAt(player,Vec3.ZERO,InteractionHand.MAIN_HAND);
            h.assertTrue(occupied(corpse)==before-1,"full inventory blocked looting");
            var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(player.position(),player.position()).inflate(3),
                    item -> item.getItem().hasCustomHoverName());
            h.assertTrue(drops.size()==1,"full inventory lost or duplicated loot");
            drops.forEach(ItemEntity::discard);h.succeed();
        } finally {corpse.discard();}
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void handsReleaseAtGripOnceWhileArmorStays(GameTestHelper h) {
        var corpse=killEquipped(h,0);
        try {
            dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.set(1d);
            corpse.getPersistentData().remove("RagdollHandsRolled");
            CorpseEquipment.releaseOnDeath(corpse);
            double[] before = corpse.physicsBody().renderState();
            double[] after = before.clone();
            Vec3 gripMovement = new Vec3(.52, -.12, .18);
            for (int i = 0; i < after.length; i += 7) {
                after[i] += gripMovement.x;
                after[i + 1] += gripMovement.y;
                after[i + 2] += gripMovement.z;
            }
            for (int i = 1; i < CorpseEquipment.RELEASE_DELAY; i++) {
                CorpseEquipment.tickHandRelease(corpse, before, after);
                h.assertTrue(!corpse.equipment(EquipmentSlot.MAINHAND).isEmpty()
                        && !corpse.equipment(EquipmentSlot.OFFHAND).isEmpty(), "weapon released before its delay");
            }
            CorpseEquipment.tickHandRelease(corpse, before, after);
            h.assertTrue(corpse.equipment(EquipmentSlot.MAINHAND).isEmpty()
                    && corpse.equipment(EquipmentSlot.OFFHAND).isEmpty(),"hands did not release");
            for(var slot:new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET})
                h.assertTrue(!corpse.equipment(slot).isEmpty(),"armor released with hands");
            var drops=h.getLevel().getEntitiesOfClass(ItemEntity.class,corpse.getBoundingBox().inflate(3),
                    item -> item.getItem().hasCustomHoverName());
            h.assertTrue(drops.size()==2,"incorrect released stack count");
            for(var item:drops) {
                h.assertTrue(item instanceof dev.ragdoll.forge.entity.DroppedWeaponEntity,"release used floating vanilla item");
                var pickupCopy=item.copy();
                h.assertTrue(pickupCopy instanceof dev.ragdoll.forge.entity.DroppedWeaponEntity
                        && pickupCopy.getType()==item.getType() && ItemStack.matches(pickupCopy.getItem(),item.getItem()),
                        "pickup animation copy lost renderer-compatible entity class");
                pickupCopy.getItem().shrink(1);
                h.assertTrue(!item.getItem().isEmpty(),"pickup copy shares mutable item stack");
                var tag=new CompoundTag();item.save(tag);
                var loaded=net.minecraft.world.entity.EntityType.loadEntityRecursive(tag,h.getLevel(),e -> e);
                h.assertTrue(loaded instanceof dev.ragdoll.forge.entity.DroppedWeaponEntity
                        && ItemStack.matches(((ItemEntity)loaded).getItem(),item.getItem()),"weapon model entity failed persistence");
                loaded.discard();
            }
            for(var drop:drops) {
                h.assertTrue(drop.getItem().getDamageValue()==7 && drop.getItem().isEnchanted(),"release changed metadata");
                boolean left=drop.getItem().is(Items.SHIELD);
                int part=left?dev.ragdoll.physics.Skeleton.L_LARM:dev.ragdoll.physics.Skeleton.R_LARM;
                double scale=corpse.size().part(part);
                var grip = CorpseEquipment.grip(after, part, left, scale);
                h.assertTrue(drop.position().distanceToSqr(grip) < 1e-10, "drop did not start at hand");
                h.assertTrue(drop.getDeltaMovement().distanceToSqr(gripMovement) < 1e-10, "release lost hand speed");
            }
            CorpseEquipment.releaseOnDeath(corpse);
            CorpseEquipment.tickHandRelease(corpse, before, after);
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,corpse.getBoundingBox().inflate(3),
                    item -> item.getItem().hasCustomHoverName()).size()==2,"repeat release duplicated weapons");
            drops.forEach(ItemEntity::discard);h.succeed();
        } finally {dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.set(0d);corpse.discard();}
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template = "empty5x5", timeoutTicks = 50, batch = "hyw_death_drop")
    public static void disarmedSoldierDropsItsDefaultGunBeforeDeath(GameTestHelper helper) throws Exception {
        helper.assertTrue(net.minecraftforge.fml.ModList.get().isLoaded("hundred_years_war"), "Missing integration for CorpseEquipmentGameTests");
        var type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(
                new net.minecraft.resources.ResourceLocation("hundred_years_war", "tacz_mercenary"));
        helper.assertTrue(type != null && type != net.minecraft.world.entity.EntityType.PIG, "Missing HYW mercenary");
        var mob = (net.minecraft.world.entity.Mob) helper.spawn(type, new BlockPos(2, 1, 2));
        mob.removeFreeWill();
        var level = helper.getLevel();
        var clazz = Class.forName("ydmsama.hundred_years_war.main.entity.entities.BaseTaczCombatEntity");
        var restore = clazz.getDeclaredMethod("restoreVisibleTaczMainhandIfMissing");
        restore.setAccessible(true);
        mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        restore.invoke(mob);
        ItemStack gun = mob.getMainHandItem().copy();
        var hyw = dev.ragdoll.forge.compat.HundredYearsWar.stowedEquipment(mob, EquipmentSlot.MAINHAND);
        helper.assertTrue(!gun.isEmpty() && !hyw.isEmpty(), "the fixture lacked its default gun");
        var body = BodyManager.ensure(mob, level).body;
        LimbInjuries.hit(mob, dev.ragdoll.physics.Skeleton.R_UARM, mob.getMaxHealth());
        LimbInjuries.hit(mob, dev.ragdoll.physics.Skeleton.L_UARM, mob.getMaxHealth());
        LimbInjuries.update(mob, body);
        helper.assertTrue(mob.getMainHandItem().isEmpty(), "the soldier was not disarmed");
        helper.assertTrue(dev.ragdoll.forge.compat.HundredYearsWar.stowedEquipment(mob, EquipmentSlot.MAINHAND).isEmpty(),
                "disarmed weapon remained in the internal loadout");
        var immediate = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(4),
                item -> item.getItem().is(gun.getItem()));
        helper.assertTrue(immediate.size() == 1 && immediate.get(0) instanceof dev.ragdoll.forge.entity.DroppedWeaponEntity,
                "injury did not immediately create one physical gun");
        helper.assertTrue(!dev.ragdoll.forge.compat.HundredYearsWar.intrinsicEquipment(mob, immediate.get(0).getItem()),
                "dropped gun retained the intrinsic ownership marker");
        mob.getPersistentData().remove("RagdollRightArmUntil");
        mob.getPersistentData().remove("RagdollLeftArmUntil");
        LimbInjuries.update(mob, body);
        restore.invoke(mob);
        helper.assertTrue(mob.getMainHandItem().isEmpty(), "recovered soldier recreated its dropped default gun");
        var armor = new java.util.EnumMap<EquipmentSlot, ItemStack>(EquipmentSlot.class);
        for (var slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.ARMOR) continue;
            var equipped = mob.getItemBySlot(slot);
            if (equipped.isEmpty()) equipped = dev.ragdoll.forge.compat.HundredYearsWar.stowedEquipment(mob, slot);
            armor.put(slot, dev.ragdoll.forge.compat.HundredYearsWar.copyEquipmentLoot(mob, equipped));
        }
        double chance = dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.get();
        try {
            dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.set(1d);
            mob.kill();
        } finally {
            dev.ragdoll.forge.CorpseEquipmentOptions.RELEASE_CHANCE.set(chance);
        }
        var corpses = level.getEntities(RagdollForge.RAGDOLL.get(),
                corpse -> corpse.getPersistentData().hasUUID("RagdollSource")
                        && mob.getUUID().equals(corpse.getPersistentData().getUUID("RagdollSource")));
        helper.assertTrue(corpses.size() == 1 && corpses.get(0).equipment(EquipmentSlot.MAINHAND).isEmpty(),
                "death duplicated the already dropped gun");
        helper.assertTrue(dev.ragdoll.forge.compat.HundredYearsWar.stowedEquipment(mob, EquipmentSlot.MAINHAND).isEmpty(),
                "Hundred Years War can still drop a copy of the transferred gun");
        for (var entry : armor.entrySet()) {
            helper.assertTrue(ItemStack.matches(corpses.get(0).equipment(entry.getKey()), entry.getValue()),
                    "corpse lost or altered soldier armor: " + entry.getKey());
            helper.assertTrue(dev.ragdoll.forge.compat.HundredYearsWar.stowedEquipment(mob, entry.getKey()).isEmpty(),
                    "soldier retained duplicate internal armor: " + entry.getKey());
        }
        helper.succeedWhen(() -> {
            var drops = level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(4),
                    item -> item.getItem().is(gun.getItem()));
            helper.assertTrue(drops.size() == 1 && drops.get(0) instanceof dev.ragdoll.forge.entity.DroppedWeaponEntity,
                    "the default gun must become exactly one physical drop");
        });
    }

    private static int occupied(RagdollEntity corpse) {
        int count=0;for(var slot:SLOTS)if(!corpse.equipment(slot).isEmpty())count++;return count;
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void cancelledDeathAndFailedCorpseSpawnPreserveVanillaOwnership(GameTestHelper h) {
        var level=h.getLevel();
        var mob=h.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));mob.setNoAi(true);
        mob.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.DIAMOND_SWORD));
        mob.setDropChance(EquipmentSlot.MAINHAND,2);
        java.util.function.Consumer<net.minecraftforge.event.entity.living.LivingDeathEvent> cancelDeath=event -> {
            if(event.getEntity()==mob)event.setCanceled(true);
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(cancelDeath);
        try {
            mob.kill();
            h.assertTrue(mob.getMainHandItem().is(Items.DIAMOND_SWORD),"cancelled death removed equipment");
            h.assertTrue(!mob.getPersistentData().getBoolean("RagdollCorpseCreated"),"cancelled death created corpse");
        } finally {net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(cancelDeath);}
        java.util.function.Consumer<net.minecraftforge.event.entity.EntityJoinLevelEvent> cancelCorpse=event -> {
            if(event.getEntity() instanceof RagdollEntity corpse
                    && corpse.getPersistentData().hasUUID("RagdollSource")
                    && corpse.getPersistentData().getUUID("RagdollSource").equals(mob.getUUID()))event.setCanceled(true);
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(cancelCorpse);
        try {
            mob.setHealth(20);mob.invulnerableTime=0;mob.kill();
            h.assertTrue(!mob.getPersistentData().getBoolean("RagdollCorpseCreated"),"failed corpse took ownership");
            var drops=level.getEntitiesOfClass(ItemEntity.class,mob.getBoundingBox().inflate(3),
                    item -> item.getItem().is(Items.DIAMOND_SWORD));
            h.assertTrue(drops.size()==1,"failed corpse normal drops="+drops.size()+", health="+mob.getHealth());
            drops.forEach(ItemEntity::discard);
        } finally {net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(cancelCorpse);mob.discard();}
        h.succeed();
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void vanishingCurseStillRemovesEquipment(GameTestHelper h) {
        var mob=h.spawn(EntityType.ZOMBIE,new BlockPos(2,1,2));mob.setNoAi(true);
        var cursed=new ItemStack(Items.DIAMOND_HELMET);cursed.enchant(Enchantments.VANISHING_CURSE,1);
        mob.setItemSlot(EquipmentSlot.HEAD,cursed);mob.setDropChance(EquipmentSlot.HEAD,2);
        mob.kill();
        var corpses=h.getLevel().getEntities(RagdollForge.RAGDOLL.get(),c ->
                c.getPersistentData().hasUUID("RagdollSource")
                        && c.getPersistentData().getUUID("RagdollSource").equals(mob.getUUID()));
        h.assertTrue(corpses.size()==1 && corpses.get(0).equipment(EquipmentSlot.HEAD).isEmpty(),"vanishing equipment survived");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class,mob.getBoundingBox().inflate(3),
                item -> item.getItem().is(Items.DIAMOND_HELMET)).isEmpty(),"vanishing equipment dropped");
        corpses.forEach(RagdollEntity::discard);h.succeed();
    }
}
