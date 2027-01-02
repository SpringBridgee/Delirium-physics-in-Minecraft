package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.nm.NmBody;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Apply one shot using the same pre-impulse pose for all its contacts. */
final class GunImpact {
    private GunImpact() {}

    /** The killing bullets' whole push (N s) per block/s the corpse is carried off with, and the most. */
    private static final double KILL_KICK_NS_PER_SPEED = 50, KILL_KICK_MAX = 5;

    static void apply(BloodMarks.Batch marks, NmBody body, GunHits.Batch batch, double health,
                      boolean living, boolean slim) {
        Entity target = marks.owner;
        Tacz.Profile gun = batch.profile();
        double[] state = body.renderState();
        double[] hips = body.hipsMc();
        List<double[]> rays = new ArrayList<>();
        for (GunHits.Pellet pellet : batch.pellets()) {
            Vec3 direction = pellet.direction();
            Vec3 from;
            if (pellet.contact() != null) {
                var hit = pellet.contact();
                from = hit.position().subtract(direction.scale(0.04));
                if (living && target instanceof Mob mob && hit.gunPose() != null
                        && pellet.damage() > 0) {
                    BodyManager.captureGunRelease(mob, hit.gunPose(), direction, pellet.damage());
                }
            } else {
                // Damage supplied by other mods may lack a selected collision. Start near the body along the original ray.
                double along = HostEnvironment.vector(hips).subtract(pellet.from()).dot(direction);
                from = pellet.from().add(direction.scale(along - 2));
            }
            rays.add(new double[]{from.x, from.y, from.z, direction.x, direction.y, direction.z});
        }
        boolean dead = body.phase == NmBody.Phase.DEAD;
        if (gun.shotgun() && rays.size() > 1) {
            // GTA IV's shotgun task pushes each pellet itself; its force is tuned to this body's size. A corpse takes
            // no task (the pellets go one by one, as shots on the dead), so each pellet pushes for itself.
            double force = Mth.clamp(20 + 6 * rays.size(), 40, 90);
            double perPellet = dead ? gun.pushFor(batch.damage() / rays.size()) : 0;
            body.gunShotgun(rays, health, perPellet, gun.set(), force, living);
        } else {
            for (int i = 0; i < rays.size(); i++) {
                double[] r = rays.get(i);
                body.gunShot(new double[]{r[0], r[1], r[2]}, new double[]{r[3], r[4], r[5]}, health,
                        gun.pushFor(batch.pellets().get(i).damage()), gun.set(), gun.force(), living);
            }
        }
        if (dead && batch.killing()) {
            // Pushes at points fling only the struck limbs of a limp body: the blow that killed it carries it all.
            double total = 0;
            double[] dir = new double[3];
            for (int i = 0; i < rays.size(); i++) {
                total += gun.pushFor(batch.pellets().get(i).damage());
                for (int k = 0; k < 3; k++) dir[k] += rays.get(i)[3 + k];
            }
            double flat = Math.hypot(dir[0], dir[2]);
            if (flat > 1e-6) {
                double speed = Math.min(KILL_KICK_MAX, total / KILL_KICK_NS_PER_SPEED);
                body.kick(new double[]{dir[0] / flat * speed, speed * 0.15, dir[2] / flat * speed});
            }
        }
        double strength = gun.shotgun() ? 0.35 : 0.8;
        for (int i = 0; i < rays.size(); i++) {
            GunHits.Pellet pellet = batch.pellets().get(i);
            Vec3 direction = pellet.direction();
            var contact = pellet.contact();
            if (contact != null) {
                Bleeding.gunHit(marks, body, state, contact.part(), HostEnvironment.xyz(contact.position()), pellet.damage(), contact.localY());
                Vec3 at = contact.position().subtract(direction.scale(0.04));
                Wounds.bleed(target, HostEnvironment.xyz(at), HostEnvironment.xyz(direction), strength);
            } else {
                double[] r = rays.get(i);
                double[] from = {r[0], r[1], r[2]};
                double[] ray = HostEnvironment.xyz(direction);
                Wounds.Entry mark = Wounds.entry(state, from, ray, 12, body.size(), slim);
                if (mark != null) Bleeding.gunHit(marks, body, state, mark.part(), mark.world(), pellet.damage(), mark.local()[1]);
                // Spray previously used the full silhouette even on slim skeletons.
                var spray = slim ? Wounds.entry(state, from, ray, 12, body.size()) : mark;
                Wounds.bleed(target, Wounds.sprayPoint(spray, ray, body.lastHit), ray, strength);
            }
        }
        if (DEBUG_GUNS) {
            for (int i = 0; i < rays.size(); i++) {
                double[] r = rays.get(i);
                Wounds.Entry e = Wounds.entry(state, new double[]{r[0], r[1], r[2]}, new double[]{r[3], r[4], r[5]}, 12, body.size());
                double[] hipsNow = body.hipsMc();
                RagdollForge.LOG.info("[guns] {} pellet {}/{}: dmg {} headshot {} from {} blocks, body entry {}, last hit {}, hips {}, health {}, phase {}, fallen {}",
                        gun.type(), i + 1, rays.size(), batch.pellets().get(i).damage(), batch.pellets().get(i).headshot(),
                        String.format("%.1f", Math.sqrt(Math.pow(r[0] - hipsNow[0], 2) + Math.pow(r[1] - hipsNow[1], 2) + Math.pow(r[2] - hipsNow[2], 2))),
                        e == null ? "none" : "box " + e.part() + " at " + fmt(e.world()), fmt(body.lastHit), fmt(hipsNow),
                        String.format("%.0f", health), body.phase, body.fallen());
            }
        }
    }

    static final boolean DEBUG_GUNS = Boolean.getBoolean("activeragdoll.debugGuns");

    private static String fmt(double[] v) {
        return v == null ? "null" : String.format("(%.2f, %.2f, %.2f)", v[0], v[1], v[2]);
    }
}
