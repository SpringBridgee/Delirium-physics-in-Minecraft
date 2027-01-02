package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static dev.ragdoll.physics.Skeleton.*;
import static org.junit.jupiter.api.Assertions.*;

class AttackPoseTest {
    private static final PoseSource REST = (part, delta, p, q) -> {
        p[0] = 500000;
        p[1] = 70;
        p[2] = -500000;
        q.identity();
    };

    private static Vector3f modelPoint(PoseSource pose, int part, double... point) {
        double[] p = new double[3];
        Quaternionf q = new Quaternionf();
        pose.lerpPart(part, 0, p, q);
        assertTrue(q.isFinite());
        assertEquals(1, q.lengthSquared(), 1e-5);
        float scale = (float) pose.size().body / 16;
        return new Vector3f((float) -point[0], (float) -point[1], (float) point[2]).rotate(q)
                .add((float) ((p[0] - 500000) / scale), (float) ((p[1] - 70) / scale),
                        (float) ((p[2] + 500000) / scale)).mul(-1, -1, 1);
    }

    private static AttackPose.Arm arm(int side, float shift, float pitch) {
        return new AttackPose.Arm(new Vector3f(5 * side, 2, shift),
                new Quaternionf().rotateX(pitch), new Vector3f(), new Quaternionf());
    }

    @Test void gripMatchesReachableTargetAndRetainsHinge() {
        var right = arm(-1, 2, -1.3f);
        var left = arm(1, 1, -1.1f);
        var pose = new AttackPose(REST, 0, new AttackPose.Frame(right, left,
                new Quaternionf(), new Quaternionf(), true, false));
        assertTrue(modelPoint(pose, R_LARM, -6, 12, -2).distance(right.grip(-1)) < 1e-4);
        assertTrue(modelPoint(pose, L_LARM, 6, 12, -2).distance(left.grip(1)) < 1e-4);
        Quaternionf upper = new Quaternionf(), lower = new Quaternionf();
        pose.lerpPart(R_UARM, 0, new double[3], upper);
        pose.lerpPart(R_LARM, 0, new double[3], lower);
        Quaternionf hinge = upper.invert().mul(lower);
        assertTrue(hinge.x > .1f);
        assertEquals(0, hinge.y, 1e-5);
        assertEquals(0, hinge.z, 1e-5);
    }

    @Test void armsAndNeckRemainConnectedAtFullExtensionWithoutMovingLegs() {
        for (var size : new BipedSize[]{BipedSize.ADULT, BipedSize.BABY})
            for (boolean leftMain : new boolean[]{true, false}) {
                var pose = new AttackPose(PoseSource.sized(REST, size), .5f,
                        new AttackPose.Frame(arm(-1, -8, -1), arm(1, -6, -1.2f),
                                new Quaternionf().rotateY(.5f), new Quaternionf(), true, leftMain));
                for (int part : new int[]{HEAD, R_UARM, R_LARM, L_UARM, L_LARM}) {
                    assertTrue(modelPoint(pose, part, JOINT_CENTER[part])
                            .distance(modelPoint(pose, PARENT[part], JOINT_CENTER[part])) < 1e-4);
                }
                assertTrue(modelPoint(pose, BODY, 0, 12, 0).distance(0, 12, 0) < 1e-4);
                assertTrue(modelPoint(pose, R_THIGH, -2, 16, 1).distance(-2, 16, 1) < 1e-4);
            }
    }
}
