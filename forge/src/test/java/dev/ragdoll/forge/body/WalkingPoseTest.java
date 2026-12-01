package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class WalkingPoseTest {
    @Test void kneesBendForwardAtEveryFacingAndNeverHyperextend() {
        for (double yaw : new double[]{0, 45, 90, 180, -90}) {
            for (int step = 0; step < 120; step++) {
                double phase = step * Math.PI / 60;
                var pose = McRig.walkingPose(new double[]{0, 0, .75}, yaw, phase, 1);
                double[] forward = {Math.sin(Math.toRadians(-yaw)), -Math.cos(Math.toRadians(yaw)), 0};
                for (int thigh : new int[]{McRig.L_UPLEG, McRig.R_UPLEG}) {
                    double[] upper = M.sub(position(pose[thigh + 1]), position(pose[thigh]));
                    double[] lower = M.sub(position(pose[thigh + 2]), position(pose[thigh + 1]));
                    double[] axis = M.norm(M.add(upper, lower));
                    double[] bend = M.sub(upper, M.mul(axis, M.dot(upper, axis)));
                    assertTrue(M.dot(bend, forward) >= -1e-9, "knee bent backwards");
                    assertEquals(M.len(M.sub(McRig.BIND[thigh + 1], McRig.BIND[thigh])), M.len(upper), 1e-9);
                    assertEquals(M.len(M.sub(McRig.BIND[thigh + 2], McRig.BIND[thigh + 1])), M.len(lower), 1e-9);
                }
            }
        }
    }

    @Test void stationaryPoseDoesNotDependOnTheStoppedPhase() {
        var idle = McRig.bipedPose(new double[]{0, 0, .75}, 30, 0, 0, 0);
        for (double phase : new double[]{0, .5, Math.PI, 5}) {
            var pose = McRig.walkingPose(new double[]{0, 0, .75}, 30, phase, 0);
            for (int bone = 0; bone < McRig.BONES; bone++) assertArrayEquals(idle[bone], pose[bone], 1e-9);
        }
    }

    @Test void strideWrapsContinuously() {
        var start = McRig.walkingPose(new double[]{0, 0, .75}, 70, 0, .8);
        var end = McRig.walkingPose(new double[]{0, 0, .75}, 70, 2 * Math.PI, .8);
        for (int bone = 0; bone < McRig.BONES; bone++) assertArrayEquals(start[bone], end[bone], 1e-9);
    }

    private static double[] position(double[] frame) { return Arrays.copyOf(frame, 3); }
}
