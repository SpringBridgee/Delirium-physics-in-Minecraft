package dev.ragdoll.forge.test;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.forge.DismembermentOptions.Mode;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.body.Dismemberment;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DismembermentGameTests {
    private static final String EXPLOSION_BATCH = "dismemberment_explosions";
    private static final String SETTINGS_BATCH = "dismemberment_settings";
    private static Mode previous;

    @BeforeBatch(batch = EXPLOSION_BATCH)
    public static void enableExplosions(ServerLevel level) {
        previous = DismembermentOptions.mode();
        DismembermentOptions.MODE.set(Mode.EXPLOSION_ONLY);
    }

    @AfterBatch(batch = EXPLOSION_BATCH)
    public static void restoreMode(ServerLevel level) {
        DismembermentOptions.MODE.set(previous);
    }

    @GameTest(template = "empty5x5", batch = EXPLOSION_BATCH, timeoutTicks = 100)
    public static void tntSeversAnExistingCorpse(GameTestHelper helper) {
        helper.assertTrue(BodyManager.detachedContactsSupported(), "SDK with detached contacts is required");
        var zombie = RagdollGameTests.zombieOnFloor(helper);
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.OBSIDIAN);
        }
        zombie.kill();
        helper.runAfterDelay(16, () -> {
            RagdollEntity corpse = corpse(helper, zombie.getUUID());
            helper.assertTrue(corpse != null && mask(corpse) == 0, "expected an intact corpse before TNT");
            Vec3 at = corpse.position().add(0, 0.1, 0);
            var tnt = new PrimedTnt(helper.getLevel(), at.x, at.y, at.z, null);
            tnt.setFuse(1);
            tnt.setDeltaMovement(Vec3.ZERO);
            helper.getLevel().addFreshEntity(tnt);
            helper.runAfterDelay(6, () -> {
                helper.assertTrue(Integer.bitCount(mask(corpse)) == 2, "TNT did not sever exactly one limb");
                helper.succeed();
            });
        });
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = EXPLOSION_BATCH, timeoutTicks = 90)
    public static void taczRpg7SeversOnDetonation(GameTestHelper helper) throws ReflectiveOperationException {
        checkTacz(helper, "rpg7");
    }

    @GameTest(templateNamespace = "activeragdoll_tacz", template = "empty5x5", batch = EXPLOSION_BATCH, timeoutTicks = 90)
    public static void taczM320SeversOnDetonation(GameTestHelper helper) throws ReflectiveOperationException {
        checkTacz(helper, "m320");
    }

    private static void checkTacz(GameTestHelper helper, String gun) throws ReflectiveOperationException {
        helper.assertTrue(BodyManager.detachedContactsSupported(), "SDK with detached contacts is required");
        helper.assertTrue(Tacz.loaded(), "Missing integration for DismembermentGameTests");
        var zombie = RagdollGameTests.zombieOnFloor(helper);
        var shooter = RagdollGameTests.range(helper);
        Vec3 target = zombie.position().add(0, 1.3, 0);
        Entity projectile = RagdollGameTests.fireTacz(helper, shooter, gun, target.add(0, 0, -1.8), target);
        helper.assertTrue(Tacz.isExplosive(projectile), gun + " did not spawn an explosive projectile");
        helper.succeedWhen(() -> {
            Entity affected = zombie.isAlive() ? zombie : corpse(helper, zombie.getUUID());
            helper.assertTrue(affected != null && Integer.bitCount(mask(affected)) == 2,
                    gun + " did not sever exactly one limb");
        });
    }

    @GameTest(template = "empty5x5", batch = SETTINGS_BATCH, timeoutTicks = 60)
    public static void switchingOffPreservesSavedCuts(GameTestHelper helper) {
        helper.assertTrue(BodyManager.detachedContactsSupported(), "SDK with detached contacts is required");
        var zombie = RagdollGameTests.zombieOnFloor(helper);
        Mode original = DismembermentOptions.mode();
        var explosions = DismembermentOptions.setting(DismembermentOptions.Trigger.EXPLOSION);
        var originalExplosions = explosions.get();
        RagdollEntity restored;
        int severed;
        try {
            // Exercise legacy OFF without the independent explosion override.
            explosions.set(DismembermentOptions.Override.DEFAULT);
            DismembermentOptions.MODE.set(Mode.OFF);
            helper.assertTrue(!Dismemberment.cut(zombie, 2), "off accepted a new cut");
            Vec3 at = zombie.position().add(0.25, 1, 0);
            helper.getLevel().explode(null, at.x, at.y, at.z, 2, Level.ExplosionInteraction.NONE);
            Entity affected = zombie.isAlive() ? zombie : corpse(helper, zombie.getUUID());
            helper.assertTrue(affected != null && mask(affected) == 0, "off accepted an explosion cut");
            if (!zombie.isAlive()) zombie = RagdollGameTests.zombieOnFloor(helper);
            DismembermentOptions.MODE.set(Mode.EXPLOSION_ONLY);
            helper.assertTrue(!Dismemberment.cut(zombie, 2), "explosions-only accepted a manual cut");
            DismembermentOptions.MODE.set(Mode.ON);
            helper.assertTrue(Dismemberment.cut(zombie, 2), "on rejected a manual cut");
            zombie.kill();
            RagdollEntity corpse = corpse(helper, zombie.getUUID());
            helper.assertTrue(corpse != null && mask(corpse) == (3 << 2), "death lost the cut");
            severed = mask(corpse);
            CompoundTag saved = new CompoundTag();
            helper.assertTrue(corpse.save(saved), "corpse did not save to NBT");
            corpse.discard();
            DismembermentOptions.MODE.set(Mode.OFF);
            restored = (RagdollEntity) EntityType.loadEntityRecursive(saved, helper.getLevel(), entity -> entity);
            helper.assertTrue(restored != null, "saved corpse could not be loaded");
            helper.getLevel().addFreshEntity(restored);
            restored.tick();
        } finally {
            DismembermentOptions.MODE.set(original);
            explosions.set(originalExplosions);
        }
        helper.assertTrue(restored.physicsBody() != null && restored.physicsBody().severedMask() == severed,
                "reloading a corpse with cuts disabled lost the cut");
        helper.succeed();
    }

    private static final String SWORD_BATCH = "dismemberment_swords";
    private static Mode previousSwordMode;
    private static DismembermentOptions.Override previousBladeSetting;
    private static boolean previousContact;

    @BeforeBatch(batch = SWORD_BATCH)
    public static void prepareSwordSettings(ServerLevel level) {
        previousSwordMode = DismembermentOptions.mode();
        previousContact = AnimationOptions.MELEE_CONTACT.get();
        var blades = DismembermentOptions.setting(DismembermentOptions.Trigger.BLADE);
        previousBladeSetting = blades.get();
        blades.set(DismembermentOptions.Override.DEFAULT);
    }

    @AfterBatch(batch = SWORD_BATCH)
    public static void restoreSwordSettings(ServerLevel level) {
        DismembermentOptions.MODE.set(previousSwordMode);
        DismembermentOptions.setting(DismembermentOptions.Trigger.BLADE).set(previousBladeSetting);
        AnimationOptions.MELEE_CONTACT.set(previousContact);
    }

    @GameTest(template = "empty5x5", batch = SWORD_BATCH, timeoutTicks = 60)
    public static void swordCutsOnlyInOnMode(GameTestHelper helper) {
        helper.assertTrue(BodyManager.detachedContactsSupported(), "SDK with detached contacts is required");
        AnimationOptions.MELEE_CONTACT.set(false);
        var attacker = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(2, 1, 0));
        attacker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        for (Mode mode : Mode.values()) {
            DismembermentOptions.MODE.set(mode);
            var zombie = RagdollGameTests.zombieOnFloor(helper);
            zombie.setBaby(false);
            Vec3 head = zombie.position().add(0, 1.75, 0);
            attacker.lookAt(EntityAnchorArgument.Anchor.EYES, head);
            helper.assertTrue(zombie.hurt(helper.getLevel().damageSources().mobAttack(attacker), 25),
                    "the sword did not deal damage");
            checkSwordCorpse(helper, zombie.getUUID(), mode == Mode.ON, "classic sword in " + mode);
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", batch = SWORD_BATCH, timeoutTicks = 60)
    public static void bladeContactRequiresTransverseNeckCut(GameTestHelper helper) {
        helper.assertTrue(BodyManager.detachedContactsSupported(), "SDK with detached contacts is required");
        AnimationOptions.MELEE_CONTACT.set(true);
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        for (Mode mode : Mode.values()) {
            DismembermentOptions.MODE.set(mode);
            for (boolean slash : new boolean[]{false, true}) {
                var zombie = RagdollGameTests.zombieOnFloor(helper);
                zombie.setBaby(false);
                zombie.setYBodyRot(0);
                // Same neck hit for both swings. Only the crouched sword travels across the neck.
                var neck = zombie.position().add(0, 1.54, 0);
                player.setShiftKeyDown(slash);
                player.setPos(neck.x, neck.y - player.getEyeHeight(), neck.z - 1.5);
                player.lookAt(EntityAnchorArgument.Anchor.EYES, neck);
                helper.assertTrue(zombie.hurt(helper.getLevel().damageSources().playerAttack(player), 25),
                        "player sword did not deal damage");
                checkSwordCorpse(helper, zombie.getUUID(), mode == Mode.ON && slash,
                        (slash ? "horizontal" : "vertical") + " sword in " + mode);
            }
        }
        helper.succeed();
    }

    private static void checkSwordCorpse(GameTestHelper helper, UUID source, boolean decapitated, String hit) {
        RagdollEntity corpse = corpse(helper, source);
        helper.assertTrue(corpse != null, hit + " left no corpse");
        int expected = decapitated ? 1 : 0;
        helper.assertTrue(mask(corpse) == expected, hit + " yielded severed mask " + mask(corpse));
        helper.assertTrue(corpse.physicsBody() != null && corpse.physicsBody().severedMask() == expected,
                hit + " did not preserve the detached parts on the physical corpse");
        corpse.discard();
    }

    @GameTest(template = "empty5x5", batch = SETTINGS_BATCH, timeoutTicks = 60)
    public static void failedRestorePreservesTheCorpseSnapshot(GameTestHelper helper) {
        helper.assertTrue(BodyManager.detachedContactsSupported(), "SDK with detached contacts is required");
        var zombie = RagdollGameTests.zombieOnFloor(helper);
        zombie.kill();
        RagdollEntity corpse = corpse(helper, zombie.getUUID());
        helper.assertTrue(corpse != null, "zombie left no corpse");
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(corpse.save(saved), "corpse did not save");
        corpse.discard();
        var unresolved = new net.minecraft.nbt.ListTag();
        unresolved.add(net.minecraft.nbt.DoubleTag.valueOf(1));
        saved.put("BodyState", unresolved);
        var restored = (RagdollEntity) EntityType.loadEntityRecursive(saved, helper.getLevel(), entity -> entity);
        helper.assertTrue(restored != null, "saved corpse did not load");
        helper.getLevel().addFreshEntity(restored);

        helper.runAfterDelay(6, () -> {
            CompoundTag later = new CompoundTag();
            helper.assertTrue(restored.save(later), "failed native restore discarded the corpse");
            helper.assertTrue(unresolved.equals(later.get("BodyState")), "failed native restore lost the snapshot");
            helper.assertTrue(saved.getInt("CorpseAge") == later.getInt("CorpseAge"), "pending corpse aged");
            restored.discard();
            helper.succeed();
        });
    }

    private static int mask(Entity entity) {
        return entity.getPersistentData().getInt(Dismemberment.KEY);
    }

    private static RagdollEntity corpse(GameTestHelper helper, UUID source) {
        AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(9);
        return helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, entity ->
                        entity.isCorpse() && entity.getPersistentData().hasUUID("RagdollSource")
                                && entity.getPersistentData().getUUID("RagdollSource").equals(source))
                .stream().findFirst().orElse(null);
    }
}
