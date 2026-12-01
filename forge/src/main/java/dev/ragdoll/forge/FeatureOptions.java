package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

/** Server experimental features and client-only cosmetic preferences. */
public final class FeatureOptions {
    public static final ForgeConfigSpec SERVER, CLIENT;
    public static final ForgeConfigSpec.BooleanValue DISMEMBERMENT, ANIMATED_LOCOMOTION, NEARBY_SPLASHES;
    public static final ForgeConfigSpec.IntValue SPLASH_BUDGET;
    public static final ForgeConfigSpec.BooleanValue GROUND_BLOOD, BODY_BLOOD, ARMOR_BLOOD, WOUNDS;
    public static final ForgeConfigSpec.EnumValue<DismembermentOptions.Mode> DISMEMBERMENT_MODE;
    static {
        ForgeConfigSpec.Builder server = new ForgeConfigSpec.Builder();
        DISMEMBERMENT = server.comment("Enable new limb cuts. Existing detached limbs always restore.").define("dismemberment", false);
        DISMEMBERMENT_MODE = server.defineEnum("dismembermentMode", DismembermentOptions.Mode.OFF);
        ANIMATED_LOCOMOTION = server.comment("Experimental animation locomotion. Keep disabled until handoff validation is complete.").define("animatedLocomotion", false);
        NEARBY_SPLASHES = server.comment("Allow cosmetic blood rays to stain nearby entities.").define("nearbySplashes", false);
        SPLASH_BUDGET = server.defineInRange("splashBurstsPerTick", 4, 0, 12);
        SERVER = server.build();
        ForgeConfigSpec.Builder client = new ForgeConfigSpec.Builder();
        GROUND_BLOOD=client.define("groundBlood", true);
        BODY_BLOOD=client.define("bodyBlood", true);
        ARMOR_BLOOD=client.define("armorBlood", true);
        WOUNDS=client.define("woundDecals", true);
        CLIENT=client.build();
    }
    public static boolean enabled(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        return value.get();
    }
    private FeatureOptions() {}
}
