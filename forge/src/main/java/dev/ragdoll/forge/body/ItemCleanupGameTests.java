package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.mixin.ItemEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_cleanup")
@PrefixGameTestTemplate(false)
public final class ItemCleanupGameTests {
    @GameTest(template = "empty5x5", timeoutTicks = 30)
    public static void cleanupOnlyAppliesToReleasedEquipment(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var item = new ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.STONE));
        var options = dev.ragdoll.forge.CorpseEquipmentOptions.PHYSICAL_DROPS;
        var prior = options.get();
        try {
            options.set(dev.ragdoll.forge.CorpseEquipmentOptions.PhysicalDrops.ALL);
            int lifespan = item.lifespan;
            ((ItemEntityAccessor) item).activeragdoll$setAge(2400);
            item.tick();
            helper.assertTrue(!item.isRemoved() && item.lifespan == lifespan, "global physics shortened an ordinary drop");
            var center = net.minecraft.world.phys.Vec3.atCenterOf(pos);
            helper.assertTrue(CorpseEquipment.dropPhysical(item, new ItemStack(Items.IRON_SWORD),
                    center, net.minecraft.world.phys.Vec3.ZERO), "equipment spawn failed");
            var drops = level.getEntitiesOfClass(DroppedWeaponEntity.class, new net.minecraft.world.phys.AABB(pos));
            helper.assertTrue(drops.size() == 1, "expected one equipment drop");
            ItemEntity drop = drops.get(0);
            ((ItemEntityAccessor) drop).activeragdoll$setAge(RagdollEntity.CORPSE_LIFETIME - 1);
            drop.tick();
            helper.assertTrue(drop.isRemoved(), "released equipment survived corpse lifetime");
            helper.succeed();
        } finally {
            item.discard();
            options.set(prior);
        }
    }
}
