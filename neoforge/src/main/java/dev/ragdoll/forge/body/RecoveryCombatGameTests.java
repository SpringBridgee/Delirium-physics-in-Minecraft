package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.compat.CombatStrike;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.Arrays;

@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecoveryCombatGameTests {
    @GameTest(template = "empty5x5", batch = "recovery_combat")
    public static void recoveryInterruptsNewAttacksOnly(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var level = h.getLevel();
        var mob = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        var victim = h.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        mob.setNoAi(true);
        victim.setNoAi(true);
        var airborne = new Arrow(level, mob, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
        try {
            h.assertTrue(level.addFreshEntity(airborne), "standing shot rejected");
            var host = BodyManager.ensure(mob, level);
            host.react();
            float initial = victim.getHealth();
            h.assertTrue(!mob.doHurtTarget(victim), "melee during recovery");
            h.assertTrue(!victim.hurt(level.damageSources().mobAttack(mob), 1), "queued hit during recovery");
            h.assertTrue(victim.getHealth() == initial, "unexpected damage");
            h.assertTrue(!level.addFreshEntity(new Arrow(level, mob, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null)), "new shot during recovery");
            h.assertTrue(victim.hurt(level.damageSources().arrow(airborne, mob), 1), "in-flight arrow lost");
            victim.invulnerableTime = 0;
            host.locomotion = true;
            h.assertTrue(mob.doHurtTarget(victim), "standing melee still blocked");
            h.succeed();
        } finally {
            airborne.discard();
            mob.discard();
            victim.discard();
        }
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template = "empty5x5", batch = "recovery_combat")
    public static void spearmanStopsQueuedThrust(GameTestHelper h) throws Exception {
        h.assertTrue(net.neoforged.fml.ModList.get().isLoaded("hundred_years_war"), "Missing integration for RecoveryCombatGameTests");
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", "spear_man"));
        var squad = new java.util.ArrayList<Mob>();
        try {
            for (int i = 0; i < 8; i++) {
                Mob soldier = (Mob) h.spawn(type, new BlockPos(i % 4, 1, i < 4 ? 1 : 3));
                squad.add(soldier);
                soldier.getClass().getMethod("setEquipment", int.class).invoke(soldier, 1);
            }
            for (int i = 0; i < squad.size(); i++) {
                Mob soldier = squad.get(i), opponent = squad.get(i ^ 4);
                soldier.getClass().getMethod("setHywTarget", net.minecraft.world.entity.LivingEntity.class)
                        .invoke(soldier, opponent);
                checkSoldier(h, soldier, opponent);
            }
            h.succeed();
        } finally {
            squad.forEach(Mob::discard);
        }
    }

    @GameTest(template = "empty5x5", batch = "recovery_combat")
    public static void vanillaMobsKeepPhysicalHeadPoseWithTarget(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        zombie.setBaby(false);
        var skeleton = h.spawn(EntityType.SKELETON, new BlockPos(3, 1, 1));
        var target = h.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(2, 1, 4));
        Mob[] mobs = {zombie, skeleton};
        for (Mob mob : mobs) {
            mob.setNoAi(true);
            mob.setOnGround(true);
            mob.setYBodyRot(0);
            mob.setTarget(target);
            var host = BodyManager.ensure(mob, h.getLevel());
            host.body.startWalking();
            host.locomotion = true;
        }
        h.runAfterDelay(14, () -> {
            try {
                for (Mob mob : mobs) {
                    h.assertTrue(mob.getTarget() == target && BodyManager.usesPhysicalWalking(mob),
                            "vanilla host lost its target or physics");
                    var body = BodyManager.ensure(mob, h.getLevel()).body;
                    double[] pose = body.renderState();
                    body.lookAlong(null);
                    h.assertTrue(Arrays.equals(pose, body.renderState()),
                            "soldier gaze overrode the physical head of " + mob.getType());
                }
                h.succeed();
            } finally {
                for (Mob mob : mobs) mob.discard();
                target.discard();
            }
        });
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template = "empty5x5", batch = "recovery_combat")
    public static void soldierGazeTracksOpponentAndReleasesOnHit(GameTestHelper h) throws Exception {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", "spear_man"));
        Mob mob = (Mob) h.spawn(type, new BlockPos(2, 1, 1));
        mob.setNoAi(true);
        mob.setOnGround(true);
        mob.setYBodyRot(0);
        var target = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 3));
        target.setBaby(false);
        mob.getClass().getMethod("setHywTarget", net.minecraft.world.entity.LivingEntity.class).invoke(mob, target);
        mob.getClass().getMethod("setForceAttackTarget", boolean.class).invoke(mob, true);
        var host = BodyManager.ensure(mob, h.getLevel());
        host.body.startWalking();
        host.locomotion = true;
        h.runAfterDelay(14, () -> {
            try {
                var body = host.body;
                double[] pose = body.renderState();
                double[] forward = M.rot(Arrays.copyOfRange(pose, 3, 7), new double[]{0, 0, -1});
                h.assertTrue(forward[2] > .9 && Math.abs(forward[1]) < .22, "gaze missed level opponent");
                h.assertTrue(Arrays.equals(pose, body.renderState()), "pose reads advanced the gaze");
                Vec3 head = HostEnvironment.vector(body.headMc());
                var hit = BodyManager.projectileContact(mob, head.add(0, 0, 1), head);
                h.assertTrue(hit != null && hit.part() == Skeleton.HEAD, "looking up lost the head hitbox");
                host.react();
                double[] released = body.renderState();
                body.lookAlong(null);
                h.assertTrue(!Arrays.equals(pose, released) && Arrays.equals(released, body.renderState()),
                        "a hit did not release the neck");
                h.succeed();
            } finally {
                mob.discard();
                target.discard();
            }
        });
    }

    @GameTest(templateNamespace = "activeragdoll_hyw", template = "empty5x5", batch = "recovery_combat")
    public static void armedSoldierSwingsWithoutPushingOrStoppingHisStride(GameTestHelper h) throws Exception {
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", "spear_man"));
        Mob soldier = (Mob) h.spawn(type, new BlockPos(2, 1, 0));
        var target = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 4));
        try {
            soldier.getClass().getMethod("setEquipment", int.class).invoke(soldier, 1);
            h.assertTrue(!soldier.getMainHandItem().isEmpty(), "spearman spawned unarmed");
            soldier.setOnGround(true);
            soldier.setYBodyRot(0);
            var host = BodyManager.ensure(soldier, h.getLevel());
            host.body.startWalking();
            host.body.walk(0, 1, 1);
            host.locomotion = host.walking = true;
            // The arm command acts on the next step. A chest push changes native velocities immediately.
            double[] before = host.body.saveBodyState();
            BodyManager.meleeAttack(soldier, target);
            h.assertTrue(host.attackSwingUntil > host.body.ticks, "armed strike lost its arm swing");
            h.assertTrue(host.locomotion && host.walking && host.attackBalanceUntil <= host.body.ticks,
                    "armed strike interrupted a walking soldier");
            h.assertTrue(Arrays.equals(before, host.body.saveBodyState()), "armed strike pushed the attacker");
        } finally {
            soldier.discard();
            target.discard();
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "activeragdoll_hyw_bc", template = "empty5x5", batch = "recovery_combat")
    public static void selectedSpearAttackPushesOverSeveralTicks(GameTestHelper h) throws Exception {
        checkSelectedSpearAttack(h, true);
    }

    @GameTest(templateNamespace = "activeragdoll_hyw_bc", template = "empty5x5", batch = "spear_push_disabled")
    public static void disabledSpearPushKeepsOrdinaryHit(GameTestHelper h) throws Exception {
        checkSelectedSpearAttack(h, false);
    }

    private static void checkSelectedSpearAttack(GameTestHelper h, boolean extraPush) throws Exception {
        var mods = net.neoforged.fml.ModList.get();
        h.assertTrue(mods.isLoaded("hundred_years_war") && mods.isLoaded("bettercombat"), "Missing integration for RecoveryCombatGameTests");
        var push = CompatOptions.Feature.SPEAR_PUSH.value();
        boolean previous = push.get();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", "spear_man"));
        Mob soldier = (Mob) h.spawn(type, new BlockPos(2, 1, 0));
        var victim = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        try {
            push.set(extraPush);
            victim.setBaby(false);
            victim.setOnGround(true);
            soldier.getClass().getMethod("setEquipment", int.class).invoke(soldier, 1);
            h.assertTrue(Boolean.TRUE.equals(soldier.getClass().getMethod("usingBetterCombat").invoke(soldier)),
                    "Soldier did not select a Better Combat attack");
            h.assertTrue(CombatStrike.current(soldier) == CombatStrike.SPEAR_THRUST, "soldier pike not recognized");
            var host = BodyManager.ensure(victim, h.getLevel());
            host.locomotion = true;
            host.body.startWalking();
            var contact = BodyManager.strikeContact(soldier, host.body);
            h.assertTrue(contact != null && contact.part() == Skeleton.BODY, "frontal thrust missed exposed torso");
            BodyManager.damageApplied(victim, h.getLevel().damageSources().mobAttack(soldier), 3);
            h.assertTrue(host.body.lastHit != null, "soldier thrust lost its ordinary impact");
            h.assertTrue(extraPush ? host.thrustTicks == 5 && host.thrustStep.z > .2 : host.thrustTicks == 0,
                    "unexpected soldier thrust with spearPush=" + extraPush);
            host.react();
            h.assertTrue(host.thrustTicks == 0, "previous thrust survived a new impact");

            var player = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
            player.setPos(soldier.position());
            player.setItemInHand(InteractionHand.MAIN_HAND, soldier.getMainHandItem().copy());
            player.getClass().getMethod("setComboCount", int.class).invoke(player, 0);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, HostEnvironment.vector(host.body.chestMc()));
            h.assertTrue(CombatStrike.current(player) == CombatStrike.SPEAR_THRUST, "player pike not recognized");
            BodyManager.damageApplied(victim, h.getLevel().damageSources().playerAttack(player), 3);
            h.assertTrue(host.thrustTicks == (extraPush ? 5 : 0), "unexpected player thrust with spearPush=" + extraPush);
            player.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            BodyManager.damageApplied(victim, h.getLevel().damageSources().playerAttack(player), 3);
            h.assertTrue(host.thrustTicks == 0, "ordinary player sword gained a spear push");
        } finally {
            push.set(previous);
            soldier.discard();
            victim.discard();
        }
        h.succeed();
    }

    private static void checkSoldier(GameTestHelper h, Mob soldier, Mob opponent) throws Exception {
        boolean usesBetterCombat = Boolean.TRUE.equals(soldier.getClass().getMethod("usingBetterCombat").invoke(soldier));
        var canFight = soldier.getClass().getMethod("canExecuteCombatLogic");
        h.assertTrue(Boolean.TRUE.equals(canFight.invoke(soldier)), "standing soldier disabled");
        var host = BodyManager.ensure(soldier, h.getLevel());
        h.assertTrue(host != null, "spearman did not get a physical body");
        host.locomotion = true;
        var state = soldier.getClass().getMethod("getBetterCombatState").invoke(soldier);
        var ticks = state.getClass().getField("upswingTicks");
        var delayed = state.getClass().getField("delayedUpswing");
        if (usesBetterCombat) {
            state.getClass().getField("attackStrengthTicker").setInt(state, 100);
            var api = Class.forName("ydmsama.hundred_years_war.main.utils.BetterCombatIntegration");
            var base = Class.forName("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity");
            var begin = api.getMethod("performBetterCombatAttack", base, net.minecraft.world.entity.LivingEntity.class);
            h.assertTrue(Boolean.TRUE.equals(begin.invoke(null, soldier, opponent)) && ticks.getInt(state) > 0,
                    "soldier did not start a real windup");
            delayed.set(state, (Runnable) () -> h.fail("delayed swing ran"));
            RagdollForge.LOG.info("[test] {} windup {} ticks, reach {}", soldier.getMainHandItem(),
                    ticks.getInt(state), soldier.getClass().getMethod("getAttackReach").invoke(soldier));
        }
        host.react();
        h.assertTrue(Boolean.FALSE.equals(canFight.invoke(soldier)), "soldier AI still attacks");
        float health = opponent.getHealth();
        h.assertTrue(!soldier.doHurtTarget(opponent) && opponent.getHealth() == health,
                "fallen soldier landed a spear thrust");
        if (usesBetterCombat) {
            h.assertTrue(ticks.getInt(state) == 0 && delayed.get(state) == null, "soldier thrust still queued");
        }
        host.locomotion = true;
        h.assertTrue(Boolean.TRUE.equals(canFight.invoke(soldier)), "soldier failed to resume");
    }
}
