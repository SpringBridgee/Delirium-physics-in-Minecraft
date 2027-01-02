package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.CombatStrike;
import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;

/** One attack selection supplies both the physical reaction and the wound, before the combo advances. */
public record CombatHit(String kind, Vec3 sweep, CombatStrike strike) {
    public CombatHit(String kind) { this(kind, Vec3.ZERO, CombatStrike.NONE); }

    public static CombatHit from(DamageSource source) {
        var direct = source.getDirectEntity();
        if (Tacz.isBullet(direct)) return new CombatHit("gun");
        if (direct instanceof AbstractArrow) return new CombatHit("arrow");
        if (!(direct instanceof LivingEntity attacker)) return new CombatHit("blood");
        var attack = CombatStrike.select(attacker);
        var weapon = attack.weapon();
        if (weapon == null || weapon.isEmpty()) weapon = attacker.getMainHandItem();
        boolean blade = weapon.getItem() instanceof SwordItem || weapon.getItem() instanceof AxeItem
                || weapon.is(ItemTags.SWORDS) || weapon.is(ItemTags.AXES);
        CombatHit hit = melee(attack, blade, attacker.getYRot());
        if (hit.sweep.lengthSqr() > 0 && !dev.ragdoll.forge.CompatOptions.Feature.DIRECTIONAL_CUTS.enabled()) {
            return new CombatHit(hit.kind, Vec3.ZERO, hit.strike);
        }
        return hit;
    }

    public static CombatHit melee(CombatStrike.Selection attack, boolean blade, float yaw) {
        // BC reuses horizontal sword clips for blunt weapons. The clip describes motion, not the edge.
        if (attack.blunt()) return new CombatHit("blood", Vec3.ZERO, attack.strike());
        if (attack.stab()) return new CombatHit(blade ? "stab" : "blood", Vec3.ZERO, attack.strike());
        boolean cut = blade || attack.animation().contains("slash") || attack.animation().contains("swipe");
        return new CombatHit(cut ? "slash" : "blood", cut ? attack.sweep(yaw) : Vec3.ZERO, attack.strike());
    }
}
