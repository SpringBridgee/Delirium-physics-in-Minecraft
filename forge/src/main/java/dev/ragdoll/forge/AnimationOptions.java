package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class AnimationOptions {
    public enum TurnStyle { PHYSICAL, COORDINATED }

    public static final ForgeConfigSpec SERVER;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.EnumValue<TurnStyle> TURN_STYLE;

    static {
        var builder = new ForgeConfigSpec.Builder();
        ENABLED = builder.comment("Experimental: use animation until impact, fall or vehicle interaction. Default retains physical walking.")
                .define("animatedLocomotion", false);
        TURN_STYLE = builder.comment("PHYSICAL turns by stepping and applying a yaw impulse. COORDINATED rotates the physical pose together.")
                .defineEnum("turnStyle", TurnStyle.COORDINATED);
        SERVER = builder.build();
    }

    private AnimationOptions() {}

    public static boolean physicalTurning() {
        return SERVER.isLoaded() && TURN_STYLE.get() == TurnStyle.PHYSICAL;
    }
}
