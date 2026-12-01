package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client appearance and server limits for cosmetic blood effects. */
public final class BloodOptions {
    public enum Style { DETAILED, PIXEL }

    public static final ForgeConfigSpec CLIENT, SERVER;
    public static final ForgeConfigSpec.BooleanValue GROUND_BLOOD, BODY_BLOOD, ARMOR_BLOOD, WOUNDS, NEARBY_SPLASHES;
    public static final ForgeConfigSpec.EnumValue<Style> STYLE;
    public static final ForgeConfigSpec.IntValue SPLASH_BUDGET;

    static {
        var client = new ForgeConfigSpec.Builder();
        GROUND_BLOOD = client.comment("Display falling blood droplets and ground stains.").define("groundBlood", true);
        BODY_BLOOD = client.comment("Display blood marks on entity skin.").define("bodyBlood", true);
        ARMOR_BLOOD = client.define("armorBlood", true);
        WOUNDS = client.define("woundTextures", true);
        STYLE = client.comment("Blood, armor stains and wound appearance. PIXEL uses blocky marks with gradual wound spreading.")
                .defineEnum("bloodStyle", Style.DETAILED);
        CLIENT = client.build();

        var server = new ForgeConfigSpec.Builder();
        NEARBY_SPLASHES = server.comment("Enable bounded cosmetic splash queries on nearby entities.").define("nearbySplashes", false);
        SPLASH_BUDGET = server.defineInRange("splashBurstsPerTick", 4, 0, 12);
        SERVER = server.build();
    }

    private BloodOptions() {}
}
