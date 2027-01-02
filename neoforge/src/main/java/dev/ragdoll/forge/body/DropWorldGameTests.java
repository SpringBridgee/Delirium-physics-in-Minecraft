package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@GameTestHolder("activeragdoll_equipment")
@PrefixGameTestTemplate(false)
public final class DropWorldGameTests {
    private DropWorldGameTests() {}

    @GameTest(template = "empty5x5", batch = "item_region_transfer")
    public static void oppositeTransfersAdvanceExactlyOnce(GameTestHelper h) {
        var level = h.getLevel();
        // The adjacent regions centred at 256 and 768 overlap. Handoffs occur
        // at 640 going east and 384 going west, not at the 512 region edge.
        ItemEntity east = RagdollForge.DROPPED_WEAPON.get().create(level);
        ItemEntity west = RagdollForge.DROPPED_WEAPON.get().create(level);
        h.assertTrue(east != null && west != null, "missing test drops");
        try {
            var eastTarget = place(h, east, 639.9, .35, 256);
            var westTarget = place(h, west, 384.1, -.35, 768);
            // Both destinations already exist. Either iteration order must be safe.
            DropWorld.tick(level);
            checkStep(h, east, eastTarget, 639.9, .35);
            checkStep(h, west, westTarget, 384.1, -.35);
        } finally {
            DropWorld.leave(east);
            DropWorld.leave(west);
            east.discard();
            west.discard();
        }
        h.succeed();
    }

    private static DropWorld place(GameTestHelper h, ItemEntity item, double x, double vx, double sourceX) {
        Vec3 pos = new Vec3(x, 210, 5);
        Vec3 velocity = new Vec3(vx, 0, 0);
        item.setItem(new ItemStack(Items.STONE));
        item.setPos(pos);
        item.setDeltaMovement(velocity);
        var state = ItemPhysics.state(item);
        state.prepare(item);
        DropWorld destination = state.world;
        h.assertTrue(destination != null, "missing native item world");
        destination.remove(item, state);
        // Restore the owning region of an item that previously crossed x=512.
        DropWorld source = DropWorld.get(h.getLevel(), new Vec3(sourceX, pos.y, pos.z));
        h.assertTrue(source != null && source != destination, "missing source region");
        h.assertTrue(source.add(item, state, new ItemPhysics.Pose(pos, new Quaternionf()), velocity, new Vector3f()),
                "failed to register crossing drop");
        state.world = source;
        return destination;
    }

    private static void checkStep(GameTestHelper h, ItemEntity item, DropWorld target, double x, double vx) {
        var state = ItemPhysics.state(item);
        h.assertTrue(state.world == target && target.items().get(item) == state, "drop did not migrate");
        h.assertTrue(Math.abs(state.center(0).x - x) < .001, "published more than one pose in a tick");
        double dx = item.getX() - x;
        h.assertTrue(Math.abs(dx - vx) < .01, "expected a single step, got dx=" + dx);
    }
}
