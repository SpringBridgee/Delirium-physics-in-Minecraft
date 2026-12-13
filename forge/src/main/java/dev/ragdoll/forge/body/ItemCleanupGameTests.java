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
    public static void physicalItemsExpireAtCorpseLifetime(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var item = new ItemEntity(helper.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.STONE));
        var prior = dev.ragdoll.forge.CorpseEquipmentOptions.PHYSICAL_DROPS.get();
        try {
            dev.ragdoll.forge.CorpseEquipmentOptions.PHYSICAL_DROPS.set(dev.ragdoll.forge.CorpseEquipmentOptions.PhysicalDrops.ALL);
            ((ItemEntityAccessor)item).activeragdoll$setAge(RagdollEntity.CORPSE_LIFETIME - 1);
            item.tick();
            helper.assertTrue(item.isRemoved(), "physical item survived corpse lifetime");
            var shorter = new ItemEntity(helper.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.STONE));
            shorter.lifespan = 100;
            shorter.tick();
            helper.assertTrue(shorter.lifespan == 100, "shorter lifetime was extended");
            var loaded = new ItemEntity(helper.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.STONE));
            ((ItemEntityAccessor)loaded).activeragdoll$setAge(2400);
            loaded.tick();
            helper.assertTrue(loaded.isRemoved(), "existing old item survived cleanup");
            helper.succeed();
        } finally {
            dev.ragdoll.forge.CorpseEquipmentOptions.PHYSICAL_DROPS.set(prior);
        }
    }
}
