package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * TACZ bullets that hit a body during a tick, applied together before the bodies step: a shotgun's
 * pellets arrive in the same tick and become one blast (GTA IV's TaskNMShotgun), and the two damage
 * calls TACZ makes per bullet (armour-piercing and not) count once.
 */
final class GunHits {
    private GunHits() {}

    /** One bullet: where it came from and where it was going (MC world), its damage, TACZ's headshot verdict. */
    record Pellet(double[] from, double[] dir, float damage, boolean headshot) {}

    static final class Batch {
        final Tacz.Profile profile;
        final List<Pellet> pellets = new ArrayList<>();
        final Set<Integer> bullets = new HashSet<>();
        /** These bullets killed the host: they land on its fresh corpse with their full push. */
        boolean killing;

        Batch(Tacz.Profile profile) { this.profile = profile; }

        float damage() {
            float d = 0;
            for (Pellet p : pellets) d += p.damage;
            return d;
        }
    }

    private static final Map<Entity, Batch> PENDING = new IdentityHashMap<>();

    /** True if this bullet is already counted on `target` this tick. */
    static boolean has(Entity target, Entity bullet) {
        Batch b = PENDING.get(target);
        return b != null && b.bullets.contains(bullet.getId());
    }

    /** A bullet that struck `target` (its damage already applied by vanilla / TACZ). */
    static void add(Entity target, Entity bullet, float damage, Vec3 fallbackFrom) {
        Batch batch = PENDING.computeIfAbsent(target, t -> new Batch(Tacz.profile(bullet)));
        if (!batch.bullets.add(bullet.getId())) {
            // TACZ's second damage call for the same bullet: just its share of the damage
            for (int i = batch.pellets.size() - 1; i >= 0; i--) {
                Pellet p = batch.pellets.get(i);
                batch.pellets.set(i, new Pellet(p.from, p.dir, p.damage + damage, p.headshot));
                break;
            }
            return;
        }
        Vec3 v = bullet.getDeltaMovement();
        if (v.lengthSqr() < 1e-6) {
            Vec3 at = target.getBoundingBox().getCenter();
            v = at.subtract(fallbackFrom != null ? fallbackFrom : bullet.position());
            if (v.lengthSqr() < 1e-6) v = new Vec3(0, 0, 1);
        }
        Vec3 dir = v.normalize();
        // start a little behind the bullet: at a high speed it may already be inside the body
        Vec3 from = bullet.position().subtract(dir.scale(1.5));
        batch.pellets.add(new Pellet(new double[]{from.x, from.y, from.z}, new double[]{dir.x, dir.y, dir.z},
                damage, Tacz.headshot(bullet)));
    }

    /** A host that died this tick hands its hits to its corpse. */
    static void transfer(Entity from, Entity to) {
        Batch b = PENDING.remove(from);
        if (b == null) return;
        b.killing = true;
        Batch into = PENDING.get(to);
        if (into == null) PENDING.put(to, b);
        else {
            into.killing = true;
            into.pellets.addAll(b.pellets);
            into.bullets.addAll(b.bullets);
        }
    }

    /** Everything collected since the last call. */
    static Map<Entity, Batch> drain(net.minecraft.server.level.ServerLevel level) {
        if (PENDING.isEmpty()) return Map.of();
        Map<Entity, Batch> out = new IdentityHashMap<>();
        var iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (entry.getKey().isRemoved()) { iterator.remove(); continue; }
            if (entry.getKey().level() == level) {
                out.put(entry.getKey(), entry.getValue());
                iterator.remove();
            }
        }
        return out;
    }
}
