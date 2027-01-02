package dev.ragdoll.forge.body;

import dev.ragdoll.forge.body.BodyManager.Host;
import dev.ragdoll.nm.NmBody;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Per-host transition from a physical reaction back to Minecraft navigation. */
final class HostRecovery {
    private static final int STILL_TICKS = 35;
    private static final int HEALTHY_WAIT = 32, WOUNDED_WAIT = 56;
    private record Route(BlockPos destination, LivingEntity target, double speed) {}

    private Route interrupted;
    private Vec3 feet;
    private int stableTicks;

    Vec3 feet() { return feet; }

    void rememberRoute(Mob mob) {
        var path = mob.getNavigation().getPath();
        interrupted = path == null || path.isDone() ? null
                : new Route(path.getTarget(), mob.getTarget(), mob.getMoveControl().getSpeedModifier());
    }

    /** A second hit invalidates the rise location, but may still resume the same chase. */
    void interrupt() {
        feet = null;
        stableTicks = 0;
    }

    void tick(ServerLevel level, Host h, Vec3 hips, boolean carriedByCurrent) {
        Mob mob = h.mob;
        NmBody body = h.body;
        if (TerminalInjury.active(mob) || h.impacts.active()) return;
        if (body.severedMask() != 0) {
            recoverWithMissingLimb(level, h, hips);
            return;
        }
        if (body.phase == NmBody.Phase.GETUP) {
            if (body.getUpDone()) finishRise(h);
            return;
        }
        if (h.locomotion || !h.canRecover() || h.handSupport != null) {
            body.resetGetUpWait();
            return;
        }
        Vec3 spot = HostEnvironment.standingSpot(level, mob, hips);
        if (spot == null) {
            stableTicks = 0;
            body.resetGetUpWait();
            return;
        }
        int recovering = body.ticks - h.reactionTick;
        boolean upright = body.uprightAt(spot.y);
        int wait = (int) Math.round(Mth.lerp(body.healthRatio(), WOUNDED_WAIT, HEALTHY_WAIT));
        boolean readyToRise = body.readyToGetUp(spot.y, wait, carriedByCurrent);
        boolean stable = upright && body.balancing()
                && (body.settledStanding() || !body.taskRunning() && body.movingSlowly(1.0));
        stableTicks = stable ? stableTicks + 1 : 0;
        if (recovering >= 8 && stableTicks >= 4) {
            mob.setPos(spot.x, spot.y, spot.z);
            mob.setOnGround(true);
            h.locomotion = true;
            BodyManager.setStepAssist(mob, true);
            resumeRoute(mob);
        } else if (readyToRise) {
            LivingEntity target = mob.getTarget();
            Vec3 toward = target != null && target.isAlive() ? target.position().subtract(spot) : Vec3.ZERO;
            float facing = toward.horizontalDistanceSqr() < 0.25 ? Float.NaN
                    : (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
            feet = spot;
            body.startGetUp(HostEnvironment.xyz(spot), facing);
        } else if (upright && recovering >= STILL_TICKS && !body.taskRunning()
                && !body.balancing() && body.movingSlowly(.75)) {
            body.resumeWalking();
        }
    }

    private void finishRise(Host h) {
        Vec3 spot = feet;
        float yaw = h.body.getUpMcYaw();
        boolean bracing = h.body.bracingRise();
        h.body.finishGetUpAndBalance();
        interrupt();
        h.reactionTick = h.body.ticks;
        // Preserve the displacement of a hit. The next steps will find a new standing spot.
        if (bracing || spot == null) return;
        Mob mob = h.mob;
        mob.setPos(spot.x, spot.y, spot.z);
        mob.setYRot(yaw);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setDeltaMovement(0, -.08, 0);
        mob.setOnGround(true);
    }

    private void resumeRoute(Mob mob) {
        Route route = interrupted;
        interrupted = null;
        if (route == null || !mob.getNavigation().isDone() || mob.getTarget() != route.target
                || route.target != null && !route.target.isAlive()) return;
        var path = mob.getNavigation().createPath(route.destination, 0);
        if (path != null) mob.getNavigation().moveTo(path, route.speed);
    }

    private static void recoverWithMissingLimb(ServerLevel level, Host h, Vec3 hips) {
        Mob mob = h.mob;
        NmBody body = h.body;
        int elapsed = body.ticks - h.reactionTick;
        var target = mob.getTarget();
        boolean legsMissing = body.legsSevered();
        if (legsMissing && target != null && target.isAlive() && mob.hurtTime == 0 && h.canRecover()
                && mob.onGround() && !mob.isInWater() && elapsed > 25) {
            Vec3 direction = target.position().subtract(hips).multiply(1, 0, 1);
            Vec3 ahead = hips.add(direction.normalize().scale(.35));
            if (direction.horizontalDistanceSqr() > 1.5 && mob.hasLineOfSight(target)
                    && HostEnvironment.safeWalk(level, mob, new Vec3(ahead.x, mob.getY(), ahead.z))) {
                body.crawl(direction.x, direction.z);
                return;
            }
        }
        body.stopCrawling();
        if (!legsMissing && !h.locomotion && h.canRecover() && mob.hurtTime == 0
                && elapsed >= 20 && body.uprightAt(mob.getY()) && !body.fallen()) {
            body.resumeWalking();
            h.locomotion = true;
        }
    }
}
