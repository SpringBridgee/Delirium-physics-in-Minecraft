package dev.ragdoll.forge.body;

import dev.ragdoll.nm.ImpactReactions;
import dev.ragdoll.nm.NmBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import java.util.List;

/** One short, interruptible physical reaction per living host. */
final class ImpactContacts {
    private static final double HARD_BUMP = 4.8; // Faster than a player's normal walk.
    private ImpactReactions current;
    private int until, bumpReady, wallReady;

    boolean active() {
        return current != null;
    }

    ImpactReactions current() {
        return current;
    }

    private static boolean available(BodyManager.Host h) {
        var mob = h.mob;
        var b = h.body;
        return h.impactOnFoot() && h.attackBalanceUntil <= b.ticks
                && !h.reachingForWound() && h.attackSwingUntil == 0 && h.thrustTicks == 0
                && h.vehicle == null && h.handSupport == null && !h.bracing && !h.burning
                && mob.isAlive() && mob.onGround() && !mob.isPassenger() && !mob.onClimbable()
                && !mob.isInWater() && !mob.isInLava() && !mob.isOnFire() && !mob.swinging
                && !mob.isUsingItem() && Duels.current(mob) == BladeMotion.STOP && !b.showingHumanoidGun()
                && !TerminalInjury.active(mob) && !GravityGun.isHeld(mob)
                && b.phase == NmBody.Phase.ACTIVE && b.severedMask() == 0 && !b.floating()
                && !b.usingStepSupport() && !b.navigationLanding() && !b.taskRunning();
    }

    /** The native body-to-body report excludes the player's moving box. Use only a
     * direct sprint into the trunk, not an outstretched hand brushing a passer-by. */
    void bump(BodyManager.Host h, List<double[]> players) {
        if (active() || h.body.ticks < bumpReady || h.mob.hurtTime > 0) return;
        double speed = h.body.pendingBodyClosingSpeed();
        if (h.locomotion && speed < 6.5) speed = 0;
        var mob = h.mob;
        for (double[] p : players) {
            double pace = Math.hypot(p[6], p[8]);
            if (pace < HARD_BUMP) continue;
            double dx = mob.getX() - p[0], dz = mob.getZ() - p[2];
            double distance = Math.hypot(dx, dz);
            if (distance < .001 || distance > mob.getBbWidth() * .5 + p[3] + .06
                    || Math.abs(mob.getY(.5) - p[1]) > p[4]) continue;
            double toward = (dx * p[6] + dz * p[8]) / distance;
            if (toward < .85 * pace) continue;
            double movingAway = ((mob.getX() - h.lastFeet.x) * dx + (mob.getZ() - h.lastFeet.z) * dz) * 20 / distance;
            speed = Math.max(speed, toward - movingAway);
        }
        bump(h, speed);
    }

    void bump(BodyManager.Host h, double speed) {
        var b = h.body;
        if (speed < HARD_BUMP || active() || b.ticks < bumpReady || !available(h)
                || !b.balancing() || !b.uprightAt(h.mob.getY())) return;
        if (h.locomotion) h.reactFromWalk();
        current = ImpactReactions.stumble(b);
        until = b.ticks + current.ticks;
        bumpReady = b.ticks + 24;
    }

    boolean canHitWall(BodyManager.Host h, NmBody.StaticImpact hit) {
        var b = h.body;
        // Individual feet swing faster than a walking pelvis. Ignore low contacts and
        // require a hard side hit to interrupt navigation.
        if (hit.approachSpeed() < (h.locomotion ? 6 : 3) || Math.abs(hit.normal()[1]) > .25
                || b.ticks < wallReady || !available(h) || b.fallen()) return false;
        double floor = h.mob.getY(), size = b.size().body;
        return hit.point()[1] >= floor + .38 * size && b.hipsMc()[1] >= floor + .45 * size;
    }

    void wall(ServerLevel level, BodyManager.Host h, NmBody.StaticImpact hit) {
        if (!canHitWall(h, hit)) return;
        var b = h.body;
        double floor = h.mob.getY(), size = b.size().body;

        // Sample a narrow column just inside the contacted face. A second block above
        // a waist-high hit makes it a solid wall, even when the lower block took the hit.
        var inside = HostEnvironment.vector(hit.point()).subtract(HostEnvironment.vector(hit.normal()).scale(.06));
        var column = new AABB(inside.x - .04, floor + .5 * size, inside.z - .04,
                inside.x + .04, floor + 1.8 * size, inside.z + .04);
        double top = floor;
        for (var shape : level.getBlockCollisions(h.mob, column)) {
            for (var box : shape.toAabbs()) if (box.intersects(column)) top = Math.max(top, box.maxY);
        }
        if (top < floor + .58 * size) return;
        if (h.locomotion) h.reactFromWalk();
        else cancel(b);
        current = ImpactReactions.wall(b, hit, top);
        if (current == null) return;
        until = b.ticks + current.ticks;
        wallReady = b.ticks + 20;
    }

    void tick(BodyManager.Host h) {
        if (!active()) return;
        if (h.body.ticks >= until || h.locomotion || !available(h)) {
            cancel(h.body);
        } else if (h.body.fallen()) {
            // The SDK samples the transition at the start of the following step.
            // Give it that step to react with its arms, then let catchFall take over.
            until = Math.min(until, h.body.ticks + 2);
        }
    }

    void cancel(NmBody body) {
        if (current == null) return;
        var reaction = current;
        current = null;
        reaction.stop(body);
    }
}
