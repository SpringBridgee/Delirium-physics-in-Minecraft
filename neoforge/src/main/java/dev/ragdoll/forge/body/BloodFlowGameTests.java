package dev.ragdoll.forge.body;

import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

import java.util.function.Consumer;

@GameTestHolder("activeragdoll_bloodflow")
@PrefixGameTestTemplate(false)
public final class BloodFlowGameTests {
    @GameTest(template = "empty5x5", batch = "mark_sync")
    public static void shotgunKeepsEveryWoundAndSendsOnlyTheFinalSnapshot(GameTestHelper h) {
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        mob.setBaby(false);
        var body = BodyManager.ensure(mob, h.getLevel()).body;
        var sent = new java.util.ArrayList<net.minecraft.nbt.CompoundTag>();
        Consumer<net.minecraft.world.entity.Entity> sync = owner -> sent.add(BloodMarks.data(owner));
        try (var marks = new BloodMarks.Batch(mob, sync)) {
            marks.add(-1, new double[3], 1, false, "gun", 0, 0);
        }
        h.assertTrue(sent.isEmpty(), "invalid hit triggered an empty snapshot");
        try (var marks = new BloodMarks.Batch(mob, sync)) {
            for (int i = 0; i < 40; i++) marks.add(Skeleton.BODY, new double[3], 1, false, "gun", 200, 0);
        }
        var first = sent.get(0).getList("Marks", Tag.TAG_COMPOUND);
        Vec3 at = HostEnvironment.vector(body.chestMc());
        Vec3 dir = new Vec3(0, 0, 1);
        var profile = new dev.ragdoll.forge.compat.Tacz.Profile("shotgun", "POWERFUL_WEAPON", 22, 400, 4, true);
        var pellet = new GunHits.Pellet(at.subtract(dir), dir, 1, false,
                new BodyManager.ProjectileContact(at, Skeleton.BODY, 0));
        try (var marks = new BloodMarks.Batch(mob, sync)) {
            GunImpact.apply(marks, body, new GunHits.Batch(profile, java.util.Collections.nCopies(8, pellet), false),
                    100, true, false);
            h.assertTrue(sent.size() == 1, "partial snapshot sent during the shot");
        }
        h.assertTrue(first.size() == 40 && sent.size() == 2, "wrong snapshot count or previous snapshot changed");
        var finalMarks = sent.get(1).getList("Marks", Tag.TAG_COMPOUND);
        h.assertTrue(finalMarks.size() == 48 && sent.get(1).equals(BloodMarks.data(mob)), "incomplete final snapshot");
        for (int i = 0; i < 40; i++) {
            h.assertTrue(first.get(i).equals(finalMarks.get(i)), "old mark changed");
        }
        for (int i = 40; i < 48; i++) {
            h.assertTrue(finalMarks.getCompound(i).getString("Kind").equals("gun"), "lost shotgun mark");
        }
        mob.discard();
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_bc", template = "empty5x5", batch = "blade_combo")
    public static void betterCombatSwordComboLeavesOppositeCutsThenAPuncture(GameTestHelper h) throws Exception {
        h.assertTrue(net.neoforged.fml.ModList.get().isLoaded("bettercombat"), "Missing integration for BloodFlowGameTests");
        var cuts = CompatOptions.Feature.DIRECTIONAL_CUTS.value();
        boolean saved = cuts.get();
        try {
            cuts.set(true);
            checkSwordCombo(h);
        } finally {
            cuts.set(saved);
        }
        h.succeed();
    }

    private static void checkSwordCombo(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        var target = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        target.setBaby(false);
        var body = BodyManager.ensure(target, level).body;
        var chest = HostEnvironment.vector(body.chestMc());
        player.moveTo(chest.x, chest.y - player.getEyeHeight(), chest.z - 2, 0, 0);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        var swing = level.damageSources().playerAttack(player);
        var combo = player.getClass().getMethod("setComboCount", int.class);
        for (int i = 0; i < 3; i++) {
            combo.invoke(player, i);
            var hit = CombatHit.from(swing);
            h.assertTrue(hit.strike() == dev.ragdoll.forge.compat.CombatStrike.SWING, "missing BC sword selection");
            h.assertTrue(hit.kind().equals(i == 2 ? "stab" : "slash"), "unexpected sword combo " + i + ": " + hit);
            h.assertTrue(Math.abs(hit.sweep().x - (i == 0 ? 1 : i == 1 ? -1 : 0)) < .01, "wrong sweep " + hit);
            BodyManager.applyHit(target, body, swing, 2, .8);
        }
        var marks = BloodMarks.data(target).getList("Marks", Tag.TAG_COMPOUND);
        h.assertTrue(marks.size() == 3, "expected three separate hits");
        var a = marks.getCompound(0).getByteArray("Sweep");
        var b = marks.getCompound(1).getByteArray("Sweep");
        h.assertTrue(a.length == 3 && b.length == 3 && a[0]*b[0] + a[1]*b[1] + a[2]*b[2] < -15000,
                "part-local slashes did not reverse");
        h.assertTrue(!marks.getCompound(2).contains("Sweep") && marks.getCompound(2).getString("Kind").equals("stab"),
                "stab drew a third slash");
        player.setMainArm(net.minecraft.world.entity.HumanoidArm.LEFT);
        combo.invoke(player, 0);
        h.assertTrue(CombatHit.from(swing).sweep().x < -.99, "left hand was not mirrored");
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.IRON_SWORD));
        combo.invoke(player, 1);
        h.assertTrue(CombatHit.from(swing).sweep().x > .99, "left-handed offhand did not reverse the mirror");
        player.setMainArm(net.minecraft.world.entity.HumanoidArm.RIGHT);
        var directed = CombatHit.from(swing);
        h.assertTrue(directed.sweep().x < -.99, "right-handed offhand did not mirror");

        CompatOptions.Feature.DIRECTIONAL_CUTS.value().set(false);
        var plain = CombatHit.from(swing);
        h.assertTrue(plain.sweep().lengthSqr() == 0 && plain.strike() == directed.strike()
                        && Net.Burst.melee(plain.kind()) == Net.Burst.SLASH,
                "disabling direction changed the strike or removed slash mist");
        BodyManager.applyHit(target, body, swing, 2, .8);
        var after = BloodMarks.data(target).getList("Marks", Tag.TAG_COMPOUND);
        h.assertTrue(after.size() == 4 && !after.getCompound(3).contains("Sweep")
                        && after.getCompound(3).getString("Kind").equals("slash")
                        && java.util.Arrays.equals(a, after.getCompound(0).getByteArray("Sweep")),
                "direction toggle changed a past mark or wrote a new directional slash");
    }

    @GameTest(templateNamespace = "activeragdoll_hyw_bc", template = "empty5x5", batch = "blade_militia")
    public static void militiaUsesItsOwnBetterCombatSwordCombo(GameTestHelper h) throws Exception {
        var mods = net.neoforged.fml.ModList.get();
        h.assertTrue(mods.isLoaded("bettercombat") && mods.isLoaded("hundred_years_war"), "Missing integration for BloodFlowGameTests");
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("hundred_years_war", "militia"));
        var mob = (net.minecraft.world.entity.Mob) h.spawn(type, new BlockPos(2, 1, 2));
        mob.getClass().getMethod("setEquipment", int.class).invoke(mob, 1);
        mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        mob.setLeftHanded(false);
        mob.setYRot(90);
        var source = h.getLevel().damageSources().mobAttack(mob);
        var combo = mob.getClass().getMethod("setComboCount", int.class);
        combo.invoke(mob, 0);
        var first = CombatHit.from(source);
        combo.invoke(mob, 1);
        var second = CombatHit.from(source);
        h.assertTrue(first.sweep().z > .99 && second.sweep().z < -.99, "militia sweeps: " + first + ", " + second);
        h.succeed();
    }

    @GameTest(template = "empty5x5", batch = "blade_mist")
    public static void swordHitAndArrowFromSamePlayerUseDifferentMarks(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        var target = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        target.setBaby(false);
        target.setNoAi(true);
        try {
            var host = BodyManager.ensure(target, level);
            helper.assertTrue(host != null, "native body unavailable");
            var chest = HostEnvironment.vector(host.body.chestMc());
            player.moveTo(chest.x, chest.y - player.getEyeHeight(), chest.z - 2, 0, 0);
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            var swing = level.damageSources().playerAttack(player);
            BodyManager.applyHit(target, host.body, swing, 5, .8);
            var marks = BloodMarks.data(target).getList("Marks", Tag.TAG_COMPOUND);
            helper.assertTrue(marks.size() == 1 && marks.getCompound(0).getString("Kind").equals("slash"),
                    "sword hit missed the slash stamp");
            helper.assertTrue(Net.Burst.melee(CombatHit.from(swing).kind()) == Net.Burst.SLASH, "sword mist missing");
            var arrow = level.damageSources().arrow(new net.minecraft.world.entity.projectile.Arrow(level, player, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null), player);
            helper.assertTrue(CombatHit.from(arrow).kind().equals("arrow"), "sword in hand converted an arrow into a slash");
            player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            helper.assertTrue(Net.Burst.melee(CombatHit.from(swing).kind()) == Net.Burst.IMPACT, "punch used blade mist");
            helper.succeed();
        } finally {
            target.discard();
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void gunBloodStainsWornArmorWithoutEquippingItAgain(GameTestHelper helper) {
        var level = helper.getLevel();
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setNoAi(true);
        zombie.setSilent(false);
        helper.runAfterDelay(3, () -> {
            int[] equipSounds = {0};
            Consumer<PlayLevelSoundEvent.AtPosition> sound = event -> {
                if (event.getLevel() == level && event.getPosition().distanceToSqr(zombie.position()) < .01
                        && event.getSound() != null && event.getSound().value() == SoundEvents.ARMOR_EQUIP_LEATHER.value()) {
                    equipSounds[0]++;
                }
            };
            NeoForge.EVENT_BUS.addListener(sound);
            try {
                var armor = new ItemStack(Items.LEATHER_CHESTPLATE);
                armor.setDamageValue(12);
                zombie.setItemSlot(EquipmentSlot.CHEST, armor);
                helper.assertTrue(equipSounds[0] == 1, "putting on fresh armor should make one sound");
                var clean = armor.copy();
                BloodMarks.addSource(zombie, Skeleton.BODY, new double[]{0, -.25, -.125}, 1, false, "gun", 200);
                var point = BloodRunoff.start(Skeleton.BODY, new double[]{0, 5, -2});
                long until = level.getGameTime() + 200;
                for (int i = 0; i < 5; i++) BloodMarks.runoff(zombie, point, 1, until, 1);
                var equipped = zombie.getItemBySlot(EquipmentSlot.CHEST);
                helper.assertTrue(equipSounds[0] == 1, "updating blood stains replayed the armor equip sound");
                helper.assertTrue(equipped == armor && equipped.getDamageValue() == 12, "staining replaced or changed the armor");
                helper.assertTrue(zombie.equipmentHasChanged(clean, equipped), "vanilla equipment sync did not see the stain");
                var stains = BloodMarks.armorStains(equipped);
                helper.assertTrue(stains.size() == 2 && stains.getCompound(1).getFloat("Radius") > .85f,
                        "gun wound and growing runoff did not stain the armor");
                helper.succeed();
            } finally {
                NeoForge.EVENT_BUS.unregister(sound);
                zombie.discard();
            }
        });
    }

    @GameTest(template = "empty5x5")
    public static void distantDetachedLimbsDoNotExpandCorpseQueries(GameTestHelper helper) {
        var feet = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
        var corpse = RagdollForge.RAGDOLL.get().create(helper.getLevel());
        helper.assertTrue(corpse != null && corpse.initDummy(feet.x, feet.y, feet.z, 0), "native body unavailable");
        helper.getLevel().addFreshEntity(corpse);
        try {
            var body = corpse.physicsBody();
            if (!BodyManager.detachedContactsSupported()) {
                helper.succeed();
                return;
            }
            body.die();
            helper.assertTrue(body.severLimb(Skeleton.L_UARM), "arm did not sever");
            var pose = body.renderState();
            int upper = Skeleton.L_UARM * 7, lower = Skeleton.L_LARM * 7;
            pose[upper] += 4;
            pose[lower] += 4;
            corpse.receiveState(pose, body.severedMask());
            helper.assertTrue(corpse.getBoundingBox().maxX > feet.x + 3,
                    "a nearby detached arm lost its entity bounds");
            pose[upper] += 4000;
            pose[lower] += 4000;
            pose[upper + 1] -= 1000;
            pose[lower + 1] -= 1000;
            var bounded = BodyIO.bounds(pose, body.size(), body.severedMask());
            helper.assertTrue(bounded.getXsize() < 3 && bounded.getYsize() < 3,
                    "a distant arm inflated the corpse query across entity sections");
        } finally {
            corpse.discard();
        }
        helper.succeed();
    }
    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void highDamageLeavesLargerDenserContactMarksAndBlastWounds(GameTestHelper helper) {
        var level = helper.getLevel();
        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        zombie.setBaby(false);
        zombie.setNoAi(true);
        var host = BodyManager.ensure(zombie, level);
        helper.assertTrue(host != null, "native body unavailable");
        try {
            var body = host.body;
            Vec3 at = HostEnvironment.vector(body.chestMc());
            double[] pose = body.renderState();
            int offset = Skeleton.BODY * 7;
            double[] rotation = {pose[offset + 3], pose[offset + 4], pose[offset + 5], pose[offset + 6]};
            Vec3 normal = HostEnvironment.vector(M.rot(rotation, new double[]{0, 0, 1}));
            ImpactWounds.record(zombie, body, Skeleton.BODY, at, normal, 2, "impact");
            var light = BloodMarks.data(zombie).getList("Marks", Tag.TAG_COMPOUND);
            helper.assertTrue(light.size() == 1, "a light contact should leave a single bruise");
            ImpactWounds.record(zombie, body, Skeleton.BODY, at, normal, 23, "impact");
            var heavy = BloodMarks.data(zombie).getList("Marks", Tag.TAG_COMPOUND);
            helper.assertTrue(heavy.size() > 2 && heavy.getCompound(1).getFloat("Radius") > light.getCompound(0).getFloat("Radius"),
                    "the heavy impact did not increase area and density");
            for (int i = 0; i < heavy.size(); i++) {
                helper.assertTrue(heavy.getCompound(i).getInt("Part") == Skeleton.BODY
                        && heavy.getCompound(i).getDouble("Z") > 0, "contact blood appeared on the opposite face");
            }
            level.explode(null, at.x + .25, at.y, at.z, 1, Level.ExplosionInteraction.NONE);
            var marks = BloodMarks.data(zombie).getList("Marks", Tag.TAG_COMPOUND);
            boolean blastMark = false;
            for (int i = 0; i < marks.size(); i++) blastMark |= marks.getCompound(i).getString("Kind").equals("blast");
            helper.assertTrue(blastMark, "an actual explosion left no damage-dependent mark");
            helper.succeed();
        } finally {
            zombie.discard();
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 40)
    public static void skeletonScarsUseBoneMaterialAndRestoreBloodWhenEnabled(GameTestHelper helper) {
        var level = helper.getLevel();
        var mob = helper.spawn(EntityType.WITHER_SKELETON, new BlockPos(2, 1, 2));
        mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        var host = BodyManager.ensure(mob, level);
        helper.assertTrue(host != null, "native wither skeleton unavailable");
        var corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse != null, "corpse unavailable");
        // Each set writes the TOML file and wakes the asynchronous Forge config watcher.
        boolean oldSkeleton = BloodOptions.SKELETON_BLOOD.get();
        boolean oldRunoff = BloodOptions.CONTINUOUS_BLEEDING.get();
        try {
            if (BloodOptions.SKELETON_BLOOD.get()) BloodOptions.SKELETON_BLOOD.set(false);
            if (!BloodOptions.CONTINUOUS_BLEEDING.get()) BloodOptions.CONTINUOUS_BLEEDING.set(true);
            helper.assertTrue(ImpactMaterial.of(EntityType.SKELETON.create(level)) == ImpactMaterial.BONE
                    && ImpactMaterial.of(EntityType.STRAY.create(level)) == ImpactMaterial.STRAY_BONE
                    && ImpactMaterial.of(mob) == ImpactMaterial.WITHER_BONE, "wrong skeleton material");
            var point = BloodRunoff.world(BloodRunoff.start(Skeleton.BODY, new double[]{0, 4, -2}),
                    host.body.renderState(), host.body.size(), 0);
            var hit = new Wounds.Entry(Skeleton.BODY, point, new double[3], new double[3]);
            Bleeding.impact(mob, host.body, hit, 5, "arrow");
            helper.assertTrue(!mob.getPersistentData().contains(Bleeding.KEY), "a bone wound started a bleeding timer");
            helper.assertTrue(BloodMarks.data(mob).getList("Marks", Tag.TAG_COMPOUND).getCompound(0).getBoolean("Bone"),
                    "the wound did not record a bone scar");
            helper.assertTrue(BloodMarks.armorStains(mob.getItemBySlot(EquipmentSlot.CHEST))
                    .getCompound(0).getBoolean("Bone"), "the armor stain lost the bone material");
            corpse.captureSkinTexture(HostTypes.corpseTexture(mob));
            corpse.captureEquipment(mob);
            Bleeding.transfer(mob, corpse);
            helper.assertTrue(ImpactMaterial.of(corpse) == ImpactMaterial.WITHER_BONE
                    && BloodMarks.data(corpse).getList("Marks", Tag.TAG_COMPOUND).getCompound(0).getBoolean("Bone"),
                    "death lost the wither bone material or scar");
            if (!BloodOptions.SKELETON_BLOOD.get()) BloodOptions.SKELETON_BLOOD.set(true);
            Bleeding.impact(mob, host.body, hit, 5, "arrow");
            helper.assertTrue(ImpactMaterial.of(mob) == ImpactMaterial.BLOOD && mob.getPersistentData().contains(Bleeding.KEY)
                    && !BloodMarks.data(mob).getList("Marks", Tag.TAG_COMPOUND).getCompound(1).getBoolean("Bone"),
                    "the opt-in did not restore standard bleeding for new hits");
            if (BloodOptions.SKELETON_BLOOD.get()) BloodOptions.SKELETON_BLOOD.set(false);
            Bleeding.tick(mob, host.body);
            helper.assertTrue(!mob.getPersistentData().contains(Bleeding.KEY), "switching back kept a live bleeding timer");
            helper.succeed();
        } finally {
            if (BloodOptions.SKELETON_BLOOD.get() != oldSkeleton) BloodOptions.SKELETON_BLOOD.set(oldSkeleton);
            if (BloodOptions.CONTINUOUS_BLEEDING.get() != oldRunoff) BloodOptions.CONTINUOUS_BLEEDING.set(oldRunoff);
            corpse.discard();
            mob.discard();
        }
    }

    @GameTest(template="empty5x5",timeoutTicks=40)
    public static void corpseRunoffStainsClothingAndExpiresWithoutRemovingStains(GameTestHelper helper) {
        var level=helper.getLevel();
        var feet=helper.absoluteVec(new Vec3(2,1,2));
        var corpse=RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse.initDummy(feet.x,feet.y,feet.z,0),"native body unavailable");
        var body=corpse.physicsBody();
        body.die();corpse.initFromBody(body,true);
        corpse.setBloodEquipment(EquipmentSlot.CHEST,new ItemStack(Items.LEATHER_CHESTPLATE));
        corpse.setBloodEquipment(EquipmentSlot.LEGS,new ItemStack(Items.LEATHER_LEGGINGS));
        level.addFreshEntity(corpse);
        var setting = dev.ragdoll.forge.BloodOptions.CONTINUOUS_BLEEDING;
        boolean previous = setting.get();
        try {
            if (!previous) setting.set(true);
            var surface=BloodRunoff.start(Skeleton.BODY,new double[]{-2,2,-2});
            var hit=BloodRunoff.world(surface,body.renderState(),body.size(),0);
            for(int i=0;i<20;i++)
                Bleeding.impact(corpse,body,new Wounds.Entry(Skeleton.BODY,hit,new double[3],new double[3]),5,"arrow");
            helper.assertTrue(corpse.getPersistentData().getList(Bleeding.KEY,Tag.TAG_COMPOUND).size()==20,
                    "twentieth hit displaced an earlier bleeding wound");
            BloodMarks.runoff(corpse,surface,1,level.getGameTime()+300,1);
            var initial=corpse.getPersistentData().getList(BloodMarks.KEY,Tag.TAG_COMPOUND);
            int before=initial.size();float radius=initial.getCompound(before-1).getFloat("Radius");
            BloodMarks.runoff(corpse,surface,2,level.getGameTime()+300,1);
            helper.assertTrue(initial.size()==before && initial.getCompound(before-1).getFloat("Radius")>radius,
                    "neighbouring wounds did not combine into a growing stain");
            // Exercise a complete wound lifecycle with a fixed actual native pose, without wall-clock waiting.
            for(int tick=0;tick<Bleeding.duration(5)+2;tick++) {
                corpse.tickCount++;
                Bleeding.tick(corpse,body);
            }
            helper.assertTrue(!corpse.getPersistentData().contains(Bleeding.KEY),"bleeding did not stop");
            var marks=corpse.getPersistentData().getList(BloodMarks.KEY,Tag.TAG_COMPOUND);
            helper.assertTrue(marks.size()>4 && marks.size()<=BloodMarks.MAX,"missing or unbounded surface trail");
            var armor=BloodMarks.armorStains(corpse.equipment(EquipmentSlot.CHEST));
            helper.assertTrue(armor.size()>1,"runoff did not stain the worn chestplate");
            var leggings = BloodMarks.armorStains(corpse.equipment(EquipmentSlot.LEGS));
            helper.assertTrue(!leggings.isEmpty() && leggings.getCompound(0).getInt("Part") == Skeleton.R_THIGH,
                    "torso runoff did not stain the leggings");
            String stopped=marks.toString();
            for(int tick=0;tick<100;tick++){corpse.tickCount++;Bleeding.tick(corpse,body);}
            helper.assertTrue(stopped.equals(corpse.getPersistentData().getList(BloodMarks.KEY,Tag.TAG_COMPOUND).toString()),
                    "stopped wound changed its permanent stains");
            helper.succeed();
        } finally {
            if (setting.get() != previous) setting.set(previous);
            corpse.discard();
        }
    }
}
