package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

/** Optional integrations can be configured before the corresponding mods are installed. */
public final class CompatOptions {
    private CompatOptions() {}

    public static final ForgeConfigSpec CLIENT, SERVER;

    public enum Feature {
        BETTER_COMBAT_POSES(true, "betterCombatPoses", "Follow Better Combat arm and weapon tracks on supported mobs."),
        SMOOTH_TRANSITIONS(true, "smoothTransitions", "Blend upper-body poses when a melee action starts or ends."),
        DIRECTIONAL_CUTS(false, "directionalCuts", "Use the Better Combat swing direction for new slash marks and mist."),
        SPEAR_PUSH(false, "spearPush", "Apply an extra horizontal push on Better Combat spear and pike thrusts."),
        SOLDIER_GAZE(false, "soldierGaze", "Let Hundred Years War soldiers look at their melee opponent."),
        GUN_POSES(false, "gunPoses", "Use dedicated TaCZ holding, aiming and swimming poses for humanoid mobs."),
        GUN_PROFILES(false, "gunProfiles", "Use TaCZ weapon-specific hit reactions for single projectiles. Preserve pellet groups.");

        public final boolean client;
        private final String key, comment;

        Feature(boolean client, String key, String comment) {
            this.client = client;
            this.key = key;
            this.comment = comment;
        }

        public ForgeConfigSpec spec() { return client ? CLIENT : SERVER; }
        public ForgeConfigSpec.BooleanValue value() { return VALUES.get(this); }
        public boolean enabled() { return !spec().isLoaded() || value().get(); }
    }

    private static final java.util.EnumMap<Feature, ForgeConfigSpec.BooleanValue> VALUES =
            new java.util.EnumMap<>(Feature.class);
    static {
        var client = new ForgeConfigSpec.Builder();
        var server = new ForgeConfigSpec.Builder();
        for (Feature feature : Feature.values()) {
            VALUES.put(feature, (feature.client ? client : server).comment(feature.comment).define(feature.key, true));
        }
        CLIENT = client.build();
        SERVER = server.build();
    }

    public static boolean betterCombatPoses() { return Feature.BETTER_COMBAT_POSES.enabled(); }
    public static boolean smoothTransitions() { return Feature.SMOOTH_TRANSITIONS.enabled(); }
    public static boolean gunPoses() { return Feature.GUN_POSES.enabled(); }
    public static boolean spearPush() { return Feature.SPEAR_PUSH.enabled(); }
}
