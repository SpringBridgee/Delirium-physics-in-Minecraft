package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.CombatStrike;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

/** Run the soldier mod's actual windup, collision query and damage dispatch in a hostile formation. */
@GameTestHolder("activeragdoll_hyw_bc")
@PrefixGameTestTemplate(false)
public final class SpearTargetGameTests {
    @GameTest(template = "walkway", batch = "pike_targets")
    public static void thrustDoesNotSweepSurroundingSoldiers(GameTestHelper h) throws Exception {
        formation(h, "spear_man", 0, 1, true);
    }

    @GameTest(template = "walkway", batch = "pike_turn")
    public static void spearmanMustTurnBeforeHittingBehind(GameTestHelper h) throws Exception {
        formation(h, "english_spear_man", 180, 1, false);
    }

    @GameTest(template = "walkway", batch = "pike_flank")
    public static void sideTargetIsOutOfLine(GameTestHelper h) throws Exception {
        formation(h, "spear_man", 0, 3, false);
    }

    @GameTest(template = "walkway", batch = "pike_flank_turned")
    public static void turnedSpearmanCanHitNewTarget(GameTestHelper h) throws Exception {
        formation(h, "english_spear_man", -90, 3, true);
    }

    @SuppressWarnings("unchecked")
    private static void formation(GameTestHelper h, String id, float yaw, int focus, boolean connects) throws Exception {
        var base = Class.forName("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity");
        var api = Class.forName("ydmsama.hundred_years_war.main.utils.BetterCombatIntegration");
        var rel = Class.forName("ydmsama.hundred_years_war.main.utils.RelationSystem");
        var kind = Class.forName(rel.getName() + "$RelationType");
        var set = rel.getMethod("setRelation", UUID.class, UUID.class, kind);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        set.invoke(null, a, b, kind.getField("HOSTILE").get(null));
        set.invoke(null, b, a, kind.getField("HOSTILE").get(null));
        for (int x = 0; x < 9; x++) for (int z = 0; z < 10; z++)
            h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", id));
        List<Mob> soldiers = new ArrayList<>();
        try {
            for (int[] p : new int[][]{{4,4}, {4,6}, {2,4}, {6,4}, {4,2}, {4,8}}) {
                Mob unit = (Mob) h.spawn(type, new BlockPos(p[0], 1, p[1]));
                soldiers.add(unit);
                unit.removeFreeWill();
                unit.setOnGround(true);
                base.getMethod("setEquipment", int.class).invoke(unit, 1);
                base.getMethod("setOwnerUUID", UUID.class).invoke(unit, soldiers.size() == 1 ? a : b);
            }
            var soldier = soldiers.get(0);
            var target = soldiers.get(focus);
            base.getMethod("setHywTarget", LivingEntity.class).invoke(soldier, target);
            base.getMethod("setForceAttackTarget", boolean.class).invoke(soldier, true);
            soldier.setYRot(yaw);
            soldier.setYBodyRot(yaw);
            soldier.setYHeadRot(yaw);
            h.assertTrue(CombatStrike.current(soldier) == CombatStrike.SPEAR_THRUST, "missing thrust for " + id);
            var state = base.getMethod("getBetterCombatState").invoke(soldier);
            state.getClass().getField("attackStrengthTicker").setInt(state, 100);
            var begin = api.getMethod("performBetterCombatAttack", base, LivingEntity.class);
            h.assertTrue((boolean) begin.invoke(null, soldier, target), "windup failed");
            var field = state.getClass().getField("customDamageApplicator");
            var damage = (BiConsumer<Mob, Entity>) field.get(state);
            List<Integer> attempts = new ArrayList<>();
            field.set(state, (BiConsumer<Mob, Entity>) (attacker, victim) -> {
                attempts.add(soldiers.indexOf(victim));
                damage.accept(attacker, victim);
            });
            var ticks = state.getClass().getField("upswingTicks");
            var tick = api.getMethod("onEntityTickStart", base);
            for (int i = 0; i < 40 && ticks.getInt(state) > 0; i++) tick.invoke(null, soldier);
            h.assertTrue(ticks.getInt(state) == 0 && field.get(state) == null, "windup did not resolve");
            h.assertTrue(attempts.equals(connects ? List.of(focus) : List.of()),
                    "dispatched hits (1 south, 2 west, 3 east, 4 north, 5 beyond): " + attempts);
            h.succeed();
        } finally {
            soldiers.forEach(Mob::discard);
        }
    }
}
