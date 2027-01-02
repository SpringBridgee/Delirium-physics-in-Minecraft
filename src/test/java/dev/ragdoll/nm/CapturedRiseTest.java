package dev.ragdoll.nm;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;

import static dev.ragdoll.nm.McRig.*;
import static org.junit.jupiter.api.Assertions.*;

class CapturedRiseTest {
    @Test void allSixOpeningsMatchTheirOwnFallAtAnyHeading() {
        GetUpClips c = GetUpClips.bundled();
        assertNotNull(c);
        assertEquals(6, c.frames.length);
        for (int i = 0; i < c.frames.length; i++) {
            var first = c.frames[i][0];
            assertTrue(first[HEAD_B][2] < .8);
            for (double yaw : new double[]{0, 1.1, -2.8}) {
                var lay = GetUpClips.place(first, qz(yaw), new double[]{3, -2, .5});
                var chosen = c.start(lay, .5);
                assertEquals(i, chosen.clip(), c.name(i));
                double[] stand = {lay[0][0] + .2, lay[0][1] - .1, 1.25};
                double[][] last = c.anchored(chosen, c.duration[i], stand, yaw + Math.PI);
                for (int a = 0; a < 3; a++) assertEquals(stand[a], last[0][a], 1e-6);
                assertEquals(stand[2] + .875, last[HEAD_B][2], .001);
            }
        }
        // A prone and a supine chest. The side takes have opposite supporting shoulders.
        assertTrue(up(c.frames[0][0], new double[]{0,-1,0}) < -.75);
        assertTrue(up(c.frames[1][0], new double[]{0,-1,0}) > .75);
        assertTrue(up(c.frames[4][0], new double[]{1,0,0}) > .75);
        assertTrue(up(c.frames[5][0], new double[]{1,0,0}) < -.75);
    }

    private static double up(double[][] f, double[] axis) {
        var b = f[SPINE2];
        return M.rot(new double[]{b[3], b[4], b[5], b[6]}, axis)[2];
    }

    @Test void theRigKeepsItsProportionsAndEndsOverTheApprovedFloor() {
        var c = GetUpClips.bundled();
        assertNotNull(c);
        for (var take : c.frames) {
            var r = c.start(take[0], 0);
            double[] target = {take[0][0][0], take[0][0][1], .75};
            for (var size : BipedSize.values()) {
                double[][] prev = null;
                for (int j = 0; j <= 36; j++) {
                    var pose = c.anchored(r, c.duration[r.clip()] * j / 36, target, r.yaw());
                    groundPose(pose, 0, size);
                    for (int b = 1; b < BONES; b++) {
                        int parent = PARENT[b];
                        assertEquals(M.len(M.sub(BIND[b], BIND[parent])), M.len(M.sub(pose[b], pose[parent])), 1e-6);
                    }
                    if (prev != null) assertTrue(M.len(M.sub(prev[HIPS], pose[HIPS])) < .23, "sudden pelvis jump");
                    prev = pose;
                }
                assertEquals(.75, prev[HIPS][2], .001);
            }
        }
    }

    @Test void midRiseHitLeavesTheChestDynamicThenStepsAwayFromTheBlow() {
        for (int dir : new int[]{-1, 1}) {
            var b = NmBodyTest.stand(0);
            try {
                NmBodyTest.run(b, 20, 0);
                b.shove(null, new double[]{0, 0, dir * 250}, null);
                NmBodyTest.run(b, 45, 0);
                double[] hips = b.hipsMc();
                b.startGetUp(new double[]{hips[0], 64, hips[2]}, 0);
                b.tick();
                assertTrue(Math.abs(hips[1] - b.hipsMc()[1]) < .08, "jump on the opening frame");
                NmBodyTest.run(b, 4, 0);
                assertFalse(b.braceGetUpHit(new double[]{1,0,0}), "unsupported body braced");
                NmBodyTest.run(b, 13, 0);
                assertTrue(b.braceGetUpHit(new double[]{1.1,0,0}), b.getUpName());
                assertFalse(b.braceGetUpHit(new double[]{1.1,0,0}), "repeated hits locked the feet");
                b.shove(b.chestMc(), new double[]{10,-6,0}, null);
                for (int i = 0; i < 20 && !b.getUpDone(); i++) b.tick();
                assertTrue(b.getUpDone());
                double[] before = b.hipsMc();
                b.finishGetUpAndBalance();
                assertFalse(b.bracingRise());
                assertTrue(M.len(M.sub(before, b.hipsMc())) < .02, "lost the live pose");
                double step = 0;
                for (int j = 0; j < 26; j++) {
                    b.tick();
                    step = Math.max(step, b.hipsMc()[0] - before[0]);
                    assertFalse(b.fallen());
                }
                assertTrue(step > .12 && b.uprightAt(64), "failed to stagger");
            } finally {
                b.destroy();
            }
        }
    }

    @Test void missingFloorAndFollowUpHitsBreakLegSupport() {
        var b = NmBodyTest.stand(0);
        try {
            NmBodyTest.run(b, 20, 0);
            b.shove(null, new double[]{0, 0, 250}, null);
            NmBodyTest.run(b, 45, 0);
            double[] hips = b.hipsMc();
            b.startGetUp(new double[]{hips[0], 64, hips[2]}, 0);
            NmBodyTest.run(b, 18, 0);
            double[] push = {1.1, 0, 0};
            b.setTerrain(java.util.List.of(new double[]{-6, 60, -6, 6, 61, 6}));
            assertFalse(b.braceGetUpHit(push), "braced in mid-air");
            b.setTerrain(NmBodyTest.floor());
            assertTrue(b.braceGetUpHit(push), b.getUpName());
            b.shove(b.chestMc(), new double[]{10,-6,0}, null);
            b.tick();
            assertFalse(b.braceGetUpHit(push));
            b.interruptGetUpForHit();
            assertFalse(b.bracingRise());
            assertEquals(NmBody.Phase.ACTIVE, b.phase);
            b.shove(null, new double[]{180, 0, 0}, null);
            NmBodyTest.run(b, 12, 0);
            assertFalse(b.bracingRise());
            assertFalse(b.getUpDone());
        } finally {
            b.destroy();
        }
    }
}
