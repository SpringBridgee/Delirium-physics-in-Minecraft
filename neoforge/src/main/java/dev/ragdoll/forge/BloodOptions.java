package dev.ragdoll.forge;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client appearance and server limits for cosmetic blood effects. */
public final class BloodOptions {
    public enum Style { DETAILED, PIXEL }

    public static final ModConfigSpec CLIENT, SERVER;
    public static final ModConfigSpec.BooleanValue GROUND_BLOOD, BLOOD_MIST, SUBTLE_BLOOD_MIST, BODY_BLOOD, ARMOR_BLOOD, WOUNDS, HURT_RED_TINT, NEARBY_SPLASHES;
    public static final ModConfigSpec.EnumValue<Style> STYLE;
    public static final ModConfigSpec.IntValue SPLASH_BUDGET, SKIN_OPACITY;
    public static final ModConfigSpec.BooleanValue PAUSE_SHORTCUT;
    public static final ModConfigSpec.BooleanValue CONTINUOUS_BLEEDING;
    public static final ModConfigSpec.BooleanValue SKELETON_BLOOD, WATER_BLOOD;

    static {
        var client = new ModConfigSpec.Builder();
        GROUND_BLOOD = client.comment("Display falling blood droplets and ground stains.").define("groundBlood", true);
        WATER_BLOOD = client.comment("Display spreading red surface patches when blood enters water. Requires groundBlood.")
                .define("waterBlood", true);
        BLOOD_MIST = client.comment("Display a brief blood mist at impacts.").define("bloodMist", true);
        SUBTLE_BLOOD_MIST = client.comment("Use smaller, sparser blood mist when bloodMist is enabled.")
                .define("subtleBloodMist", false);
        BODY_BLOOD = client.comment("Display blood marks on entity skin.").define("bodyBlood", true);
        ARMOR_BLOOD = client.define("armorBlood", true);
        WOUNDS = client.define("woundTextures", true);
        HURT_RED_TINT = client.comment("Tint ragdoll entities red when they take damage.").define("hurtRedTint", true);
        STYLE = client.comment("Blood, armor stains and wound appearance. PIXEL uses blocky marks with gradual wound spreading.")
                .defineEnum("bloodStyle", Style.PIXEL);
        SKIN_OPACITY = client.comment("Opacity multiplier for blood on humanoid skin, in percent. Does not affect armor or particles.")
                .defineInRange("skinBloodOpacity", 100, 0, 100);
        PAUSE_SHORTCUT = client.comment("Show a shortcut next to Options in the pause menu.")
                .define("pauseMenuShortcut", true);
        CLIENT = client.build();

        var server = new ModConfigSpec.Builder();
        NEARBY_SPLASHES = server.comment("Enable bounded cosmetic splash queries on nearby entities.").define("nearbySplashes", false);
        SPLASH_BUDGET = server.defineInRange("splashBurstsPerTick", 4, 0, 12);
        CONTINUOUS_BLEEDING = server.comment("Enable longer bleeding, gravity-driven surface trails and ground pools.")
                .define("continuousBleeding", true);
        SKELETON_BLOOD = server.comment("Give skeletons the standard blood effects. Off uses bone fragments and black impact marks.")
                .define("skeletonBlood", false);
        SERVER = server.build();
    }

    private BloodOptions() {}

    public static boolean hurtRedTint() {
        return !CLIENT.isLoaded() || HURT_RED_TINT.get();
    }
}
