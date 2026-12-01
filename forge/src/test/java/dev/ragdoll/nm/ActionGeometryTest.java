package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Tests the shared pose targets without loading the native physics runtime. */
class ActionGeometryTest {
    @Test void bothGetUpClipsKeepBonesConnectedAndClearTheGround() {
        for (boolean prone : new boolean[]{false, true})
        for (double yaw : new double[]{0, .7, Math.PI, -1.2}) {
            double[][] previous = null;
            for (int step = 0; step <= 400; step++) {
                var pose = McRig.getUpPose(prone, step / 400.0, new double[]{12, -9}, 5, yaw);
                connected(pose);
                for (int bone = 0; bone < McRig.BONES; bone++) {
                    assertTrue(pose[bone][2] - McRig.THICK[bone] >= 5 - 1e-9);
                    if (previous != null) assertTrue(M.len(M.sub(p(pose[bone]), p(previous[bone]))) < .06,
                            "get-up position jumps at " + step);
                }
                previous = pose;
            }
        }
    }

    @Test void getUpEndsInAnUprightStandingPose() {
        for (boolean prone : new boolean[]{false, true}) {
            var pose = McRig.getUpPose(prone, 1, new double[]{0, 0}, 0, 0);
            var standing = McRig.bipedPose(p(pose[McRig.HIPS]), 0, 0, 0, 0);
            for (int bone = 0; bone < McRig.BONES; bone++) assertArrayEquals(standing[bone], pose[bone], 1e-9);
        }
    }

    @Test void restingReachingAndAimingKeepTheirJointsForExtremeTargets() {
        for (double yaw : new double[]{0, 45, 90, 180, -90})
        for (double phase : new double[]{0, .7, 2, 4}) {
            var base = McRig.walkingPose(new double[]{0, 0, .75}, yaw, phase, .8);
            connected(McRig.restingArms(base));
            for (double[] aim : new double[][]{{0, -1, 0}, {0, 1, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, .6}, {0, 0, 0}}) {
                for (var pose : new double[][][]{McRig.reachingArms(base, aim), McRig.aimingArms(base, aim)}) {
                    connected(pose);
                    for (int shoulder : new int[]{McRig.L_ARM, McRig.R_ARM})
                        assertArrayEquals(p(base[shoulder]), p(pose[shoulder]), 1e-9);
                    for (int bone = McRig.L_UPLEG; bone < McRig.BONES; bone++)
                        assertArrayEquals(base[bone], pose[bone], 0);
                }
            }
        }
    }

    @Test void stairTargetsHaveForwardKneesAndFixedBoneLengths() {
        for (float yaw : new float[]{0, 45, 90, 180, -90})
        for (double height : new double[]{-.3, 0, .3}) {
            double[] hips = {0, 0, .75};
            double[] rotation = McRig.qz(McRig.nmYaw(yaw));
            double[] left = M.rot(rotation, new double[]{.11875, -.22, .09375 + height});
            double[] right = M.rot(rotation, new double[]{-.11875, .16, .09375});
            var entry = McRig.bipedPose(hips, yaw, 0, 0, 0);
            for (double blend : new double[]{0, .25, .5, 1}) {
                var pose = McRig.stairPose(hips, yaw, left, right, .4, entry, blend);
                connected(pose);
                double[] forward = M.rot(rotation, new double[]{0, -1, 0});
                for (int thigh : new int[]{McRig.L_UPLEG, McRig.R_UPLEG}) {
                    double[] upper = M.sub(p(pose[thigh + 1]), p(pose[thigh]));
                    double[] axis = M.norm(M.sub(p(pose[thigh + 2]), p(pose[thigh])));
                    assertTrue(M.dot(M.sub(upper, M.mul(axis, M.dot(upper, axis))), forward) > 0);
                }
            }
        }
    }

    private static void connected(double[][] pose) {
        for (int bone = 0; bone < McRig.BONES; bone++) {
            for (double value : pose[bone]) assertTrue(Double.isFinite(value));
            assertEquals(1, Arrays.stream(pose[bone], 3, 7).map(value -> value * value).sum(), 1e-8);
            int parent = McRig.PARENT[bone];
            if (parent < 0) continue;
            assertEquals(M.len(M.sub(McRig.BIND[bone], McRig.BIND[parent])),
                    M.len(M.sub(p(pose[bone]), p(pose[parent]))), 1e-8, "bone length " + bone);
        }
    }

    private static double[] p(double[] frame) { return Arrays.copyOf(frame, 3); }
}
