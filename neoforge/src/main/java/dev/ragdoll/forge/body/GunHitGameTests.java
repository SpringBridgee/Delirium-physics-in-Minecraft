package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GunHitGameTests {
    private static final Tacz.Profile RIFLE = new Tacz.Profile("rifle", "*", 45, 600, 8, false);
    private static final Tacz.Profile SHOTGUN = new Tacz.Profile("shotgun", "*", 22, 400, 4, true);
    private static final Tacz.Weapon AK = new Tacz.Weapon(ResourceLocation.fromNamespaceAndPath("tacz", "ak47"), RIFLE);
    private static final Tacz.Weapon FIRST_SHOTGUN = new Tacz.Weapon(ResourceLocation.fromNamespaceAndPath("tacz", "first"), SHOTGUN);
    private static final Tacz.Weapon SECOND_SHOTGUN = new Tacz.Weapon(ResourceLocation.fromNamespaceAndPath("tacz", "second"), SHOTGUN);

    private GunHitGameTests() {}

    @GameTest(template = "empty5x5", batch = "gun_queue")
    public static void interleavedGunHitsKeepTheirProjectileAndWeapon(GameTestHelper helper) {
        Level level = helper.getLevel();
        var target = EntityType.ZOMBIE.create(level);
        var corpse = EntityType.ZOMBIE.create(level);
        var shooter = EntityType.ZOMBIE.create(level);
        var secondShooter = EntityType.ZOMBIE.create(level);
        var rifle = projectile(level);
        var contact = new BodyManager.ProjectileContact(new Vec3(1, 2, 3), 4, -.5);
        GunHits hits = new GunHits();
        hits.add(target, rifle, shooter, 2, null, AK, false, contact);
        hits.add(target, projectile(level), shooter, 4, null, FIRST_SHOTGUN, false, null);
        hits.add(target, projectile(level), shooter, 6, null, FIRST_SHOTGUN, false, null);
        hits.add(target, projectile(level), secondShooter, 7, null, FIRST_SHOTGUN, false, null);
        hits.add(target, projectile(level), shooter, 8, null, SECOND_SHOTGUN, false, null);
        hits.add(target, rifle, shooter, 3, null, AK, false, null);
        hits.transfer(target, corpse, rifle);

        var queued = hits.drain(level);
        helper.assertTrue(!queued.containsKey(target) && queued.containsKey(corpse), "corpse did not inherit the hits");
        var batches = queued.get(corpse).batches();
        helper.assertTrue(batches.size() == 4, "gun models or shooters were combined");
        var first = batches.get(0);
        helper.assertTrue(first.profile() == RIFLE && first.pellets().size() == 1 && first.damage() == 5,
                "the rifle's second damage component changed another projectile");
        helper.assertTrue(first.pellets().get(0).contact() == contact, "the selected contact was lost");
        helper.assertTrue(first.killing() && batches.stream().filter(GunHits.Batch::killing).count() == 1,
                "whole-body momentum must come from the lethal shot");
        helper.assertTrue(batches.get(1).profile() == SHOTGUN && batches.get(1).pellets().size() == 2
                && batches.get(1).damage() == 10 && batches.get(2).damage() == 7 && batches.get(3).damage() == 8,
                "shotgun pellets did not group by shooter and gun");

        var profiles = CompatOptions.Feature.GUN_PROFILES.value();
        boolean saved = profiles.get();
        try {
            profiles.set(false);
            var generic = AK.forImpact();
            helper.assertTrue(generic.id().equals(AK.id()) && generic.profile().type().equals("other")
                            && generic.profile().pushFor(8) != RIFLE.pushFor(8),
                    "disabled rifle lost its identity or still used its own impulse");
            helper.assertTrue(FIRST_SHOTGUN.forImpact() == FIRST_SHOTGUN,
                    "disabling gun profiles replaced a grouped shotgun reaction");
            profiles.set(true);
            helper.assertTrue(AK.forImpact().profile() == RIFLE && first.damage() == 5,
                    "re-enabling profiles lost the original weapon or damage");
        } finally {
            profiles.set(saved);
        }
        helper.succeed();
    }

    @GameTest(template = "empty5x5", batch = "gun_queue")
    public static void eachDimensionDrainsOnlyItsOwnHits(GameTestHelper helper) {
        var level = helper.getLevel();
        var nether = level.getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "the regression requires a second dimension");
        var overworldMob = EntityType.ZOMBIE.create(level);
        var netherMob = EntityType.ZOMBIE.create(nether);
        GunHits hits = new GunHits();
        hits.add(overworldMob, projectile(level), null, 2, null, AK, false, null);
        hits.add(netherMob, projectile(nether), null, 3, null, AK, false, null);
        var overworldHits = hits.drain(level);
        var netherHits = hits.drain(nether);
        helper.assertTrue(overworldHits.size() == 1 && overworldHits.containsKey(overworldMob),
                "draining the Overworld included another dimension");
        helper.assertTrue(netherHits.size() == 1 && netherHits.containsKey(netherMob),
                "draining the Overworld discarded Nether hits");
        helper.assertTrue(hits.drain(level).isEmpty() && hits.drain(nether).isEmpty(), "some hits were drained twice");
        helper.succeed();
    }

    private static Arrow projectile(Level level) {
        Arrow arrow = new Arrow(level, 0, 0, 0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
        arrow.setDeltaMovement(0, 0, 2);
        return arrow;
    }
}
