package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SwimmingPoseTest {
    @Test void strokePreservesBoneLengthsAcrossCyclesAndYaw() {
        for (double yaw : new double[]{0, 90, 180, -90}) {
            for (double phase = 0; phase < Math.PI * 2; phase += .1) {
                var pose = McRig.swimmingPose(new double[]{2, 3, 4}, yaw, phase);
                for (int b = 0; b < McRig.BONES; b++) {
                    for (double value : pose[b]) assertTrue(Double.isFinite(value));
                    int parent = McRig.PARENT[b];
                    if (parent < 0) continue;
                    assertEquals(distance(McRig.BIND[b], McRig.BIND[parent]),
                            distance(pose[b], pose[parent]), 1e-8);
                }
            }
        }
    }
    @Test void strokeMovesHandsAndKeepsHeadAboveHips() {
        var first = McRig.swimmingPose(new double[]{0, 0, .75}, 0, 0);
        var next = McRig.swimmingPose(new double[]{0, 0, .75}, 0, Math.PI / 2);
        assertTrue(distance(first[McRig.L_HAND], next[McRig.L_HAND]) > .2);
        assertTrue(first[McRig.HEAD_B][2] > first[McRig.HIPS][2]);
    }
    private static double distance(double[] a, double[] b) {
        return Math.sqrt(Math.pow(a[0]-b[0],2)+Math.pow(a[1]-b[1],2)+Math.pow(a[2]-b[2],2));
    }
}
