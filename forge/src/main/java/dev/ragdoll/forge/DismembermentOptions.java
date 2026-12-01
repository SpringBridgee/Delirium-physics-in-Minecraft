package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class DismembermentOptions {
    public enum Mode { OFF, EXPLOSION_ONLY, ON }

    public static final ForgeConfigSpec SERVER;
    public static final ForgeConfigSpec.EnumValue<Mode> MODE;

    static {
        var builder = new ForgeConfigSpec.Builder();
        MODE = builder.comment("Allow new cuts. Saved cuts are restored in all modes.")
                .defineEnum("dismembermentMode", Mode.OFF);
        SERVER = builder.build();
    }

    private DismembermentOptions() {}

    public static Mode mode() {
        return SERVER.isLoaded() ? MODE.get() : Mode.OFF;
    }
}
