package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CorpseEquipmentOptions {
    public enum PhysicalDrops { RAGDOLL, ALL }
    public enum Pickup { AUTOMATIC, RIGHT_CLICK }
    public enum ExpiredEquipment { CLEAR, DROP }

    public static final ForgeConfigSpec SERVER;
    public static final ForgeConfigSpec.DoubleValue RELEASE_CHANCE;
    public static final ForgeConfigSpec.EnumValue<PhysicalDrops> PHYSICAL_DROPS;
    public static final ForgeConfigSpec.EnumValue<Pickup> PICKUP;
    public static final ForgeConfigSpec.EnumValue<ExpiredEquipment> EXPIRED_EQUIPMENT;
    static {
        var builder = new ForgeConfigSpec.Builder();
        RELEASE_CHANCE = builder.comment("Chance for each held stack to slip from the hand shortly after death. 0 keeps both hands.")
                .defineInRange("heldItemReleaseChance", .92, 0, 1);
        PHYSICAL_DROPS = builder.comment("Simulate equipment released by ragdolls, or all dropped items.")
                .defineEnum("physicalDrops", PhysicalDrops.RAGDOLL);
        PICKUP = builder.comment("Collect items by touch, or by looking at an item and pressing Use.")
                .defineEnum("pickup", Pickup.AUTOMATIC);
        EXPIRED_EQUIPMENT = builder.comment("What remains on a corpse when it expires: clear it with the corpse, or drop it.")
                .defineEnum("expiredEquipment", ExpiredEquipment.CLEAR);
        SERVER = builder.build();
    }
    private CorpseEquipmentOptions() {}

    public static PhysicalDrops physicalDrops() {
        return SERVER.isLoaded() ? PHYSICAL_DROPS.get() : PhysicalDrops.RAGDOLL;
    }

    public static boolean rightClickPickup() {
        return SERVER.isLoaded() && PICKUP.get() == Pickup.RIGHT_CLICK;
    }
}
