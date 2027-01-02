package dev.ragdoll.forge;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class DismembermentOptions {
    public enum Mode { OFF, EXPLOSION_ONLY, ON }
    public enum Override { DEFAULT, OFF, ON }
    public enum Trigger { EXPLOSION, BLADE, IMPACT }

    public static final ModConfigSpec SERVER;
    public static final ModConfigSpec.EnumValue<Mode> MODE;
    private static final ModConfigSpec.EnumValue<Override> EXPLOSIONS, BLADES, IMPACTS;

    static {
        var builder = new ModConfigSpec.Builder();
        MODE = builder.comment("Legacy settings for worlds without explicit trigger overrides.")
                .defineEnum("dismembermentMode", Mode.OFF);
        EXPLOSIONS = builder.comment("Explosions sever nearby exposed limbs. DEFAULT inherits the legacy setting.")
                .defineEnum("explosionDismemberment", Override.ON);
        BLADES = builder.comment("Sword and axe blows can sever the limb they hit. DEFAULT inherits the legacy setting.")
                .defineEnum("bladeDismemberment", Override.DEFAULT);
        IMPACTS = builder.comment("Extreme wall impacts and landings can sever a limb. DEFAULT is off.")
                .defineEnum("impactDismemberment", Override.ON);
        SERVER = builder.build();
    }

    private DismembermentOptions() {}

    public static Mode mode() {
        return SERVER.isLoaded() ? MODE.get() : Mode.OFF;
    }

    public static ModConfigSpec.EnumValue<Override> setting(Trigger trigger) {
        return switch (trigger) {
            case EXPLOSION -> EXPLOSIONS;
            case BLADE -> BLADES;
            case IMPACT -> IMPACTS;
        };
    }

    public static boolean enabled(Trigger trigger) {
        if (!SERVER.isLoaded()) return false;
        Override value = setting(trigger).get();
        if (value != Override.DEFAULT) return value == Override.ON;
        return switch (trigger) {
            case EXPLOSION -> mode() != Mode.OFF;
            case BLADE -> mode() == Mode.ON;
            case IMPACT -> false;
        };
    }
}
