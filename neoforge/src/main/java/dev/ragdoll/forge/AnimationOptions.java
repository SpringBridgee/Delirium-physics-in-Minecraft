package dev.ragdoll.forge;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class AnimationOptions {
    public enum TurnStyle { PHYSICAL, COORDINATED }

    public static final ModConfigSpec SERVER;
    public static final ModConfigSpec.BooleanValue ENABLED, LIMB_INJURIES, MELEE_CONTACT;
    public static final ModConfigSpec.EnumValue<TurnStyle> TURN_STYLE;

    static {
        var builder = new ModConfigSpec.Builder();
        ENABLED = builder.comment("Experimental: use animation until impact, fall or vehicle interaction. Default retains physical walking.")
                .define("animatedLocomotion", false);
        TURN_STYLE = builder.comment("PHYSICAL turns by stepping and applying a yaw impulse. COORDINATED rotates the physical pose together.")
                .defineEnum("turnStyle", TurnStyle.COORDINATED);
        LIMB_INJURIES = builder.comment("Localized injuries weaken arms, release held equipment and shorten the injured leg stride.")
                .define("limbInjuries", true);
        MELEE_CONTACT = builder.comment("Experimental weapon contact for melee attacks, parries and hit reactions. Disabled by default.")
                .define("meleeContact", false);
        SERVER = builder.build();
    }

    private AnimationOptions() {}

    public static boolean physicalTurning() {
        return SERVER.isLoaded() && TURN_STYLE.get() == TurnStyle.PHYSICAL;
    }

    public static boolean meleeContact() {
        return SERVER.isLoaded() && MELEE_CONTACT.get();
    }
}
