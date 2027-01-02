package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.body.CombatHit;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static dev.ragdoll.forge.compat.CombatStrike.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CombatStrikeTest {
    @Test void animationNamesUseStartingSideAndMirrorTheSelectedHand() {
        var right = new Selection(SWING, "sword", "bettercombat:one_handed_slash_horizontal_right", "HORIZONTAL_PLANE", false, null);
        var left = new Selection(SWING, "sword", "bettercombat:one_handed_slash_horizontal_left", "HORIZONTAL_PLANE", false, null);
        var mirror = new Selection(SWING, right.category(), right.animation(), right.shape(), true, null);
        assertEquals(1, right.sweep(0).x, .001);
        assertEquals(-1, left.sweep(0).x, .001);
        assertEquals(1, right.sweep(90).z, .001);
        assertEquals(1, mirror.sweep(35).dot(left.sweep(35)), .001);
        var chop = new Selection(SWING, "sword", "bettercombat:two_handed_slash_vertical_right", "VERTICAL_PLANE", false, null);
        assertEquals(.707, chop.sweep(0).x, .001);
        assertEquals(-.707, chop.sweep(0).y, .001);
        assertEquals(1, new Selection(SWING, "sword", "pack:slash_upward", "", false, null).sweep(0).y, .001);
        assertEquals(-1, new Selection(SWING, "sword", "bettercombat:one_handed_slam", "", false, null).sweep(0).y, .001);
        for (String name : new String[]{"one_handed_stab", "two_handed_stab_left", "unknown"})
            assertEquals(0, new Selection(SWING, "sword", name, "FORWARD_BOX", false, null).sweep(0).lengthSqr());
    }

    @Test void sharedSlashAnimationOnlyCutsWithAnEdgedWeapon() {
        String clip = "bettercombat:two_handed_slash_horizontal_right";
        for (String category : new String[]{"mace", "greathammer", "hammer", "warhammer", "club", "staff"}) {
            var hammer = new Selection(SWING, category, clip, "HORIZONTAL_PLANE", false, null);
            // Some hammers inherit SwordItem even though they have no blade.
            assertEquals(new CombatHit("blood", Vec3.ZERO, SWING), CombatHit.melee(hammer, true, 0), category);
        }
        for (String category : new String[]{"sword", "battlestaff"}) {
            var right = new Selection(SWING, category, clip, "HORIZONTAL_PLANE", false, null);
            var left = new Selection(SWING, category, clip, "HORIZONTAL_PLANE", true, null);
            var hit = CombatHit.melee(right, true, 0);
            assertEquals("slash", hit.kind());
            assertEquals(1, hit.sweep().x, .001);
            assertEquals(-1, CombatHit.melee(left, true, 0).sweep().x, .001);
        }
    }

    @Test void meleePreservesThrustAndVanillaFallbacks() {
        String stab = "bettercombat:two_handed_stab_right";
        for (String category : new String[]{"sword", "spear"}) {
            var attack = new Selection(classify(category, "FORWARD_BOX", stab), category, stab, "FORWARD_BOX", false, null);
            var strike = category.equals("spear") ? SPEAR_THRUST : SWING;
            assertEquals(new CombatHit("stab", Vec3.ZERO, strike), CombatHit.melee(attack, true, 0));
        }
        var vanilla = new Selection(NONE, "", "", "", false, null);
        assertEquals(new CombatHit("slash"), CombatHit.melee(vanilla, true, 0));
        assertEquals(new CombatHit("blood"), CombatHit.melee(vanilla, false, 0));
    }

    @Test void onlySelectedPolearmThrustAddsMomentum() {
        String stab = "bettercombat:two_handed_stab_right";
        assertEquals(SPEAR_THRUST, classify("spear", "FORWARD_BOX", stab));
        assertEquals(SPEAR_THRUST, classify("pike", "FORWARD_BOX", "pack:thrust"));
        assertEquals(SWING, classify("sword", "FORWARD_BOX", stab));
        assertEquals(SWING, classify("spear", "HORIZONTAL_PLANE", stab));
        assertEquals(SWING, classify("spear", "FORWARD_BOX", "pack:sweep"));
        assertEquals(SWING, classify(null, null, null));
    }
}
