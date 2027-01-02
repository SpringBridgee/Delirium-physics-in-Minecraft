package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TerminalInjuryGameTests {
    private static final BlockPos CENTRE = new BlockPos(2, 1, 2);

    @GameTest(template = "empty5x5", batch = "terminal_injury")
    public static void crossingUsesActualDamageAndCannotReroll(GameTestHelper h) {
        var level = h.getLevel();
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, CENTRE);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.setPos(mob.position().add(1, 0, 0));
        var hit = level.damageSources().playerAttack(player);
        Consumer<LivingDamageEvent.Pre> seedRoll = event -> {
            if (event.getEntity() == mob) favourableRoll(mob);
        };
        NeoForge.EVENT_BUS.addListener(seedRoll);
        try {
            h.assertTrue(!TerminalInjury.crossesThreshold(5, 20, 3)
                    && !TerminalInjury.crossesThreshold(0, 20, 9)
                    && TerminalInjury.crossesThreshold(4, 20, 1), "wrong quarter-health boundary");
            mob.setHealth(4);
            mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_ABSORPTION).setBaseValue(2);
            mob.setAbsorptionAmount(2);
            h.assertTrue(mob.hurt(hit, 3) && mob.getHealth() > 2 && mob.getHealth() < 4, "absorption setup failed");
            h.assertTrue(!TerminalInjury.active(mob), "absorption counted as health loss");
            // A rejected roll stays rejected, even when the mob remains below the threshold.
            mob.setHealth(4);
            mob.getRandom().setSeed(0); // first nextFloat is greater than .35
            TerminalInjury.hit(mob, hit, 2);
            h.assertTrue(!TerminalInjury.active(mob), "a low-health hit always started bleed-out");
            mob.setHealth(6);
            mob.setAbsorptionAmount(0);
            mob.invulnerableTime = 0;
            h.assertTrue(mob.hurt(hit, 3) && TerminalInjury.active(mob), "eligible crossing missed");
            TerminalInjury.clear(mob);
            favourableRoll(mob);
            TerminalInjury.hit(mob, hit, .25f);
            h.assertTrue(!TerminalInjury.active(mob), "a further hit below the threshold rolled again");
            h.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(seedRoll);
            mob.discard();
        }
    }

    @GameTest(template = "empty5x5", batch = "terminal_injury", timeoutTicks = 55)
    public static void woundedHostStaysDownAndLosesHealthSilently(GameTestHelper h) {
        for (int x = 0; x < 5; ++x) for (int z = 0; z < 5; ++z) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var mob = h.spawnWithNoFreeWill(EntityType.HUSK, CENTRE);
        mob.setBaby(false);
        mob.setOnGround(true);
        begin(h, mob, h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE));
        var host = BodyManager.ensure(mob, h.getLevel());
        BloodMarks.add(mob, Skeleton.BODY, new double[]{0, -.32, -.125}, 1, false);
        h.assertTrue(TerminalInjury.startPose(mob, host.body), "SDK rejected the local wound");
        h.runAfterDelay(28, () -> {
            try {
                h.assertTrue(host.terminalPose && !host.locomotion && !host.body.balancing()
                        && BodyManager.isRecoveringFromHit(mob), "terminal host resumed movement");
                h.assertTrue(mob.hurtTime == 0 && mob.getHealth() > 0 && mob.getHealth() < 4, "silent drain failed");
                h.assertTrue(!mob.doHurtTarget(h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE)), "terminal host attacked");
                h.succeed();
            } finally {
                mob.discard();
            }
        });
    }

    @GameTest(template = "empty5x5", batch = "terminal_injury")
    public static void reloadPreservesTimerAttributionAndSingleDeath(GameTestHelper h) {
        var level = h.getLevel();
        var attacker = h.spawnWithNoFreeWill(EntityType.VILLAGER, CENTRE.east());
        var original = EntityType.ZOMBIE.create(level);
        original.setNoAi(true);
        original.setPos(attacker.position().add(-1, 0, 0));
        begin(h, original, attacker);
        int saveAt = 6 * 20;
        for (int i = 0; i < saveAt; i++) TerminalInjury.advance(original, level);
        h.assertTrue(Math.abs(original.getHealth() - 2.4f) < .001 && original.hurtTime == 0,
                "expected 60% of the initial health and no hurt flash after six seconds");
        var mob = EntityType.ZOMBIE.create(level);
        mob.load(original.saveWithoutId(new CompoundTag()));
        h.assertTrue(level.addFreshEntity(mob) && TerminalInjury.active(mob), "missing restored injury");
        int[] counts = new int[3];
        Consumer<LivingDamageEvent.Pre> damage = event -> { if (event.getEntity() == mob) counts[0]++; };
        Consumer<LivingDeathEvent> death = event -> {
            if (event.getEntity() == mob && event.getSource().getEntity() == attacker && mob.getKillCredit() == attacker) counts[1]++;
        };
        Consumer<LivingDropsEvent> drops = event -> { if (event.getEntity() == mob) counts[2]++; };
        NeoForge.EVENT_BUS.addListener(damage);
        NeoForge.EVENT_BUS.addListener(death);
        NeoForge.EVENT_BUS.addListener(drops);
        try {
            mob.heal(10);
            for (int i = saveAt; i < TerminalInjury.DURATION - 1; i++) TerminalInjury.advance(mob, level);
            h.assertTrue(mob.isAlive() && TerminalInjury.active(mob), "healing cleared the timer or death came early");
            TerminalInjury.advance(mob, level);
            h.assertTrue(!mob.isAlive() && !TerminalInjury.active(mob) && counts[0] == 0 && counts[1] == 1 && counts[2] == 1,
                    "wrong damage/death/loot counts " + java.util.Arrays.toString(counts));
            var corpses = level.getEntitiesOfClass(RagdollEntity.class, mob.getBoundingBox().inflate(4),
                    corpse -> corpse.getPersistentData().hasUUID("RagdollSource")
                            && corpse.getPersistentData().getUUID("RagdollSource").equals(mob.getUUID()));
            h.assertTrue(corpses.size() == 1, "wrong corpse count " + corpses.size());
            corpses.forEach(RagdollEntity::discard);
            h.succeed();
        } finally {
            NeoForge.EVENT_BUS.unregister(damage);
            NeoForge.EVENT_BUS.unregister(death);
            NeoForge.EVENT_BUS.unregister(drops);
            mob.discard();
            attacker.discard();
        }
    }

    @GameTest(template = "empty5x5", batch = "terminal_injury")
    public static void deathCancellationAndTotemReleaseTheHost(GameTestHelper h) {
        var level = h.getLevel();
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, CENTRE);
        Consumer<LivingDeathEvent> cancel = event -> { if (event.getEntity() == mob) event.setCanceled(true); };
        NeoForge.EVENT_BUS.addListener(cancel);
        try {
            begin(h, mob, h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE));
            for (int i = 0; i < TerminalInjury.DURATION; i++) TerminalInjury.advance(mob, level);
            h.assertTrue(mob.isAlive() && !TerminalInjury.active(mob), "cancelled death left the host dying");
        } finally {
            NeoForge.EVENT_BUS.unregister(cancel);
        }
        try {
            begin(h, mob, h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE));
            mob.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            for (int i = 0; i < TerminalInjury.DURATION; i++) TerminalInjury.advance(mob, level);
            h.assertTrue(mob.isAlive() && mob.getOffhandItem().isEmpty() && !TerminalInjury.active(mob),
                    "totem was bypassed or the saved host is still dying");
            h.succeed();
        } finally {
            mob.discard();
        }
    }

    @GameTest(template = "empty5x5", batch = "terminal_injury")
    public static void actualFinishingArrowStillSticks(GameTestHelper h) {
        var level = h.getLevel();
        var mob = h.spawnWithNoFreeWill(EntityType.ZOMBIE, CENTRE);
        begin(h, mob, h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE));
        var attacker = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        var body = BodyManager.ensure(mob, level).body;
        var chest = HostEnvironment.vector(body.chestMc());
        var arrow = new Arrow(level, attacker, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
        arrow.setPos(chest.add(0, 0, -1));
        arrow.setDeltaMovement(0, 0, 2);
        try {
            mob.hurt(level.damageSources().arrow(arrow, attacker), 30);
            h.assertTrue(!mob.isAlive() && !TerminalInjury.active(mob), "lethal hit did not end the injury");
            var corpses = level.getEntitiesOfClass(RagdollEntity.class, mob.getBoundingBox().inflate(4),
                    corpse -> corpse.getPersistentData().hasUUID("RagdollSource")
                            && corpse.getPersistentData().getUUID("RagdollSource").equals(mob.getUUID()));
            h.assertTrue(corpses.size() == 1 && Wounds.has(corpses.get(0)), "a real finishing arrow was suppressed");
            corpses.forEach(RagdollEntity::discard);
            h.succeed();
        } finally {
            arrow.discard();
            mob.discard();
        }
    }

    private static void begin(GameTestHelper h, Mob mob, LivingEntity attacker) {
        mob.setHealth(4);
        favourableRoll(mob);
        TerminalInjury.hit(mob, h.getLevel().damageSources().mobAttack(attacker), 2);
        h.assertTrue(TerminalInjury.active(mob), "failed to enter terminal injury");
    }

    private static void favourableRoll(Mob mob) {
        var random = mob.getRandom();
        long seed = 4096;
        do random.setSeed(seed++); while (random.nextFloat() >= .35f);
        random.setSeed(seed - 1);
    }
}
