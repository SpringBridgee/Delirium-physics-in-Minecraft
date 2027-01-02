package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.forge.test.RagdollGameTests;
import dev.ragdoll.nm.McRig;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3f;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public class GunAimGameTests {
    @GameTest(templateNamespace = "activeragdoll_hyw", template = "empty5x5", batch = "commanded_aim")
    public static void stoppingPursuitKeepsRifleLevel(GameTestHelper h) throws ReflectiveOperationException {
        h.assertTrue(ModList.get().isLoaded("hundred_years_war") && ModList.get().isLoaded("tacz"), "Missing integration for GunAimGameTests");
        String ns = "ydmsama.hundred_years_war.main.entity.";
        var base = Class.forName(ns + "entities.BaseCombatEntity");
        var armed = Class.forName(ns + "entities.BaseTaczCombatEntity");
        var type = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("hundred_years_war", "tacz_mercenary"));
        Mob mob = (Mob) h.spawn(type, new BlockPos(2, 1, 1));
        mob.removeFreeWill();
        var target = h.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(2, 1, 4));
        mob.setItemSlot(EquipmentSlot.MAINHAND, RagdollGameTests.testGun("ak47"));
        mob.setYRot(0);
        mob.setYHeadRot(0);
        mob.setYBodyRot(0);
        mob.setXRot(0);
        mob.setOnGround(true);
        var goal = Class.forName(ns + "goals.MoveToBlockGoal").getConstructor(base, double.class, UUID.class)
                .newInstance(mob, 1., UUID.randomUUID());
        var command = Class.forName(ns + "goals.PrioritizedGoal").getConstructor(int.class, Goal.class).newInstance(3, goal);
        var field = base.getDeclaredField("currentCommandedGoal");
        field.setAccessible(true);
        field.set(mob, command);
        var shouldAim = armed.getDeclaredMethod("shouldAimGun");
        shouldAim.setAccessible(true);
        var aiming = Class.forName("ydmsama.hundred_years_war.main.utils.TaczIntegration")
                .getMethod("setNpcAiming", LivingEntity.class, boolean.class);
        base.getMethod("setHywTarget", LivingEntity.class).invoke(mob, target);
        for (boolean pursue : new boolean[]{true, false, true}) {
            base.getMethod("setMoveAttackPursuitReachability", LivingEntity.class, boolean.class).invoke(mob, target, pursue);
            h.assertTrue((boolean) shouldAim.invoke(mob) && HundredYearsWar.target(mob) == target, "lost HYW aim target");
            aiming.invoke(null, mob, true);
            if (!pursue) h.assertTrue(mob.getTarget() == null && !mob.isAggressive(), "still pursuing vanilla target");
            var gait = AnimationFrames.gait(mob);
            var origin = new double[]{mob.getX(), mob.getY(), mob.getZ()};
            var frame = AnimationFrames.sample(mob, origin, 1, gait);
            var gun = HumanoidGun.raised(mob, McRig.renderState(frame, origin, HostTypes.size(mob)));
            var direction = new Vector3f(0, 0, -1).rotate(gun.rotation());
            double pitch = Math.toDegrees(Math.asin(direction.y));
            h.assertTrue(gait.gunReady() && Math.abs(pitch) < 1, "rifle pitch " + pitch + ", pursuing " + pursue);
        }
        h.succeed();
    }
}
