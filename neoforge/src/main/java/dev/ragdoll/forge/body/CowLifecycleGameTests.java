package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.CowBodyEntity;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class CowLifecycleGameTests {
    private CowLifecycleGameTests() {}

    @GameTest(template = "empty5x5", batch = "cow_registration")
    public static void rejectedCowDoesNotDisableOtherCows(GameTestHelper h) {
        var first = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 2));
        var second = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 1, 2));
        first.setBaby(false);
        second.setBaby(false);
        var level = h.getLevel();
        int[] rejected = {0};
        Consumer<EntityJoinLevelEvent> listener = event -> {
            if (event.getLevel() == level && event.getEntity() instanceof CowBodyEntity body
                    && body.distanceToSqr(first) < body.distanceToSqr(second)) {
                rejected[0]++;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            for (int i = 0; i < 2; i++) {
                CowBodyEntity.shoveNear(level, first.position(), Vec3.ZERO, 0, first.position());
            }
            h.assertTrue(rejected[0] == 1, "rejected cow was continuously reallocated");
            h.assertTrue(CowBodyEntity.attached(first) == null, "rejected body was registered");
            h.assertTrue(CowBodyEntity.attached(second) != null, "one failure disabled unrelated cows");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            var attached = CowBodyEntity.attached(second);
            if (attached != null) attached.discard();
            first.discard();
            second.discard();
        }
        h.succeed();
    }
}
