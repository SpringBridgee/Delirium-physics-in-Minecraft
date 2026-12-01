package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class DismembermentOptions {
    public enum Mode { OFF, EXPLOSION_ONLY, ON }

    public static final ForgeConfigSpec SERVER = FeatureOptions.SERVER;
    public static final ForgeConfigSpec.EnumValue<Mode> MODE = FeatureOptions.DISMEMBERMENT_MODE;

    private DismembermentOptions() {}

    public static Mode mode() {
        return SERVER.isLoaded() ? (MODE.get() == Mode.OFF && FeatureOptions.DISMEMBERMENT.get() ? Mode.ON : MODE.get()) : Mode.OFF;
    }
}
