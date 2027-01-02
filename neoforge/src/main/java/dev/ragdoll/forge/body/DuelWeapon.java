package dev.ragdoll.forge.body;

import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

import static dev.ragdoll.forge.body.BladeMotion.*;

/** Length from the primary grip to the striking end in adult rig units. */
public enum DuelWeapon {
    NONE(0,false,1), SWORD(1.12,false,1), AXE(.92,false,1.38), TRIDENT(1.47,true,1.08),
    PIKE(1.88,true,1.17), LANCE(1.82,true,1.28), GLAIVE(1.52,true,1.34), GREAT_AXE(1.25,true,1.62);

    public final double length;
    public final boolean longGrip;

    final double inertia;

    DuelWeapon(double length,boolean longGrip,double inertia) {
        this.inertia=inertia;
        this.length=length;
        this.longGrip=longGrip;
    }

    public static DuelWeapon of(Item item) {
        // Optional mod. Pike and glaive both inherit SwordItem, while LanceItem is a plain Item.
        return switch (item.getClass().getName()) {
            case "ydmsama.hundred_years_war.main.item.PikeItem" -> PIKE;
            case "ydmsama.hundred_years_war.main.item.LanceItem" -> LANCE;
            case "ydmsama.hundred_years_war.main.item.LongHandledBladeItem" -> GLAIVE;
            case "ydmsama.hundred_years_war.main.item.BeastlordGreataxeItem" -> GREAT_AXE;
            default -> item instanceof TridentItem ? TRIDENT : item instanceof AxeItem ? AXE
                    : item instanceof SwordItem ? SWORD : NONE;
        };
    }

    BladeMotion attack(boolean counter) {
        return switch (this) {
            case NONE -> STOP;
            case AXE, GREAT_AXE -> CHOP;
            case PIKE, LANCE, TRIDENT -> SPEAR;
            case GLAIVE -> SLASH;
            case SWORD -> counter ? RIPOSTE : SWING;
        };
    }
}
