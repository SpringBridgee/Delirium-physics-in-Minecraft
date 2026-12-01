package dev.ragdoll.nm;
import dev.ragdoll.pose.M;
import java.util.*;
import org.junit.jupiter.api.Test;
import static dev.ragdoll.nm.NmBodyTest.*;
class UpstreamRecoveryTest {
    @Test
    void corpseKickDoesNotPullDetachedArm() {
        NmBody b = stand(0);
        try {
            run(b, 20, 0);
            b.severLimb(2);
            b.die();
            BodyContacts.Part[] before = b.contactParts();
            b.kick(new double[]{2, 0.3, 0});
            BodyContacts.Part[] after = b.contactParts();
            int detached = nm().map[McRig.PART_BONE[2]];
            org.junit.jupiter.api.Assertions.assertEquals(before[detached].linear.x, after[detached].linear.x, 1e-5);
            org.junit.jupiter.api.Assertions.assertFalse(b.readyToGetUp(64, 0));
            org.junit.jupiter.api.Assertions.assertFalse(b.taskRunning());
        } finally { b.destroy(); }
    }
    @Test
    void crowdContactsStillPushWithoutTakingOverWalking() {
        NmBody a = stand(0), b = NmBody.takeOver(nm(), new double[]{0.85, 64, 0.5}, 0, 0, 0, 0, new double[3], floor());
        try {
            b.startWalking();
            BodyContacts.resolve(List.of(a, b));
            if (!a.hasPendingBodyContact() || !b.hasPendingBodyContact()) {
                throw new AssertionError("the close bodies did not register physical contact");
            }
            if (a.hasPendingBodyImpact() || b.hasPendingBodyImpact()) {
                throw new AssertionError("ordinary crowd contact interrupted navigation");
            }
        } finally {
            a.destroy();
            b.destroy();
        }
    }
    @Test
    void groundedTwitchingDoesNotBlockGetUp() {
        NmBody b = stand(0);
        try {
            run(b, 20, 0);
            b.shove(null, new double[]{0, 0, 240}, null);
            run(b, 65, 0);
            if (b.uprightAt(64)) throw new AssertionError("test body did not fall");
            int wait = 20;
            boolean ready = false;
            for (int i = 0; i < 70; i++) {
                b.tick();
                // Keep changing the facing of the motion, as when a grounded body's limbs keep kicking.
                double[] v = b.motionMc();
                b.kick(new double[]{(i % 2 == 0 ? 1.1 : -1.1) - v[0], -v[1], -v[2]});
                if (b.movingSlowly(0.75)) throw new AssertionError("test body isn't twitching");
                if (!b.readyToGetUp(64, wait)) continue;
                if (i < wait) throw new AssertionError("body rose without its recovery wait");
                ready = true;
                break;
            }
            if (!ready) throw new AssertionError("movement in place blocked get-up indefinitely");
            double[] hips = b.hipsMc();
            b.startGetUp(new double[]{hips[0], 64, hips[2]});
            run(b, 44, 0);
            if (!b.getUpDone()) throw new AssertionError("a grounded body could not finish the get-up");
        } finally {
            b.destroy();
        }
    }
    @Test
    void hitNearEndOfGetUpStaggersWithoutWeakLegs() {
        for (int direction : new int[]{-1, 1}) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                b.shove(null, new double[]{0, 0, direction * 250}, null);
                run(b, 45, 0);
                if (!b.fallen()) throw new AssertionError("test body stayed standing");
                double[] hips = b.hipsMc();
                b.startGetUp(new double[]{hips[0], 64, hips[2]}, 0);
                run(b, 34, 0); // 34 of 36 ticks
                if (!b.interruptGetUpForHit()) throw new AssertionError("upright get-up did not resume balance: " + line(b));
                double[] chest = b.chestMc();
                b.shot(M.add(chest, new double[]{3, 0, 0}), new double[]{-1, 0, 0}, 160, 42, true);
                double x = b.hipsMc()[0], travel = 0;
                for (int i = 0; i < 26; i++) {
                    run(b, 1, 0);
                    travel = Math.max(travel, x - b.hipsMc()[0]);
                    if (b.fallen()) throw new AssertionError("light hit collapsed the standing legs: " + line(b));
                }
                if (travel < 0.08 || !b.uprightAt(64)) throw new AssertionError("hit did not produce an upright stagger");
            } finally {
                b.destroy();
            }
        }
    }
    @Test
    void killingShotgunBlastThrowsTheCorpse() {
        double[] pushes = {0, 22, 22};
        double[] kicks = {0, 0, 2.9};
        double[] moved = new double[pushes.length];
        for (int mode = 0; mode < pushes.length; mode++) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                double[] h0 = b.hipsMc();
                b.die();
                List<double[]> pellets = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    double dy = 0.25 + 0.08 * (i % 4), dz = (i / 4 - 0.5) * 0.12;
                    pellets.add(new double[]{h0[0] - 3, h0[1] + dy, h0[2] + dz, 1, 0, 0});
                }
                b.gunShotgun(pellets, 0, pushes[mode], "POWERFUL_WEAPON", 68, false);
                if (kicks[mode] > 0) b.kick(new double[]{kicks[mode], kicks[mode] * 0.15, 0});
                run(b, 25, 0);
                double[] h = b.hipsMc();
                moved[mode] = h[0] - h0[0];
                System.out.printf("[shotgun kill] push %.0f/pellet kick %.1f: moved %.2f along the shot, fallen %s%n",
                        pushes[mode], kicks[mode], moved[mode], b.fallen());
            } finally {
                b.destroy();
            }
        }
        if (moved[2] < moved[0] + 1.0) throw new AssertionError("the killing blast doesn't carry the corpse off");
    }
    @Test
    void aCorpseKeepsItsMomentumWithoutRestartingLivingTasks() {
        NmBody body = stand(0);
        try {
            body.startWalking();
            for (int i = 0; i < 24; i++) {
                body.walk(0, 1, 1.35);
                body.tick(false);
            }
            body.die();
            if (body.turningOnTheSpot() || body.taskRunning()) {
                throw new AssertionError("the kill left living controls active");
            }
            double[] before = body.hipsMc();
            run(body, 45, 0);
            double[] settled = body.hipsMc();
            if (settled[2] <= before[2] + 0.08 || settled[1] > 64.5 || body.balancing()) {
                throw new AssertionError("the body did not fall passively from its walking pose: " + line(body));
            }
            double[] chest = body.chestMc();
            body.gunShot(M.add(chest, new double[]{0, 0, -3}), new double[]{0, 0, 1}, 0, 65,
                    "POWERFUL_WEAPON", 600, false);
            if (body.taskRunning()) throw new AssertionError("the gunshot restarted a living task on the corpse");
            body.explosion(M.add(chest, new double[]{-1.5, 0, 0}), 5, 15);
            if (body.taskRunning()) throw new AssertionError("the blast restarted a living task on the corpse");
            run(body, 15, 0);
            if (body.hipsMc()[0] - settled[0] < 0.3) throw new AssertionError("the limp corpse lost the blast impulse");
        } finally {
            body.destroy();
        }
    }
}
