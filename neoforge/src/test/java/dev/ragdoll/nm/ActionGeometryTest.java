package dev.ragdoll.nm;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.HumanoidGun;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import org.joml.Vector3f;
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

    @Test void rifleCarryAimAndRecoilPreserveBothArmLengthsAndGaze() {
        var base = McRig.bipedPose(new double[]{0, 0, .75}, 0, 0, 0, 0);
        for (boolean left : new boolean[]{false, true}) {
            int hand = left ? McRig.L_HAND : McRig.R_HAND;
            double previous = 0;
            for (double elevation : new double[]{-.62, -.42, 0, .16}) {
                var pose = McRig.humanoidGunPose(base, new double[]{0, -1, 0}, left, false, elevation);
                connected(pose);
                assertTrue(pose[hand][2] > previous);
                previous = pose[hand][2];
                for (int i = 3; i < 7; i++) assertEquals(base[McRig.HEAD_B][i], pose[McRig.HEAD_B][i], 1e-9);
                for (int bone = McRig.L_UPLEG; bone < McRig.BONES; bone++) assertArrayEquals(base[bone], pose[bone]);
            }
        }
    }

    @Test void gunFollowsTheTriggerWristEvenWhenTheSupportArmFallsAway() {
        for (boolean pistol : new boolean[]{true, false})
        for (var size : new BipedSize[]{BipedSize.ADULT, BipedSize.BABY})
        for (boolean left : new boolean[]{false, true})
        for (double yaw : new double[]{0, .75, -1.6, Math.PI})
        for (double elevation : new double[]{-.62, -.42, 0, .16}) {
            double[] origin = {1000000, 64, -2000000};
            var base = McRig.bipedPose(new double[]{0, 0, .75}, -Math.toDegrees(yaw), 0, 0, 0);
            var pose = McRig.humanoidGunPose(base, new double[]{Math.sin(yaw), -Math.cos(yaw), 0},
                    left, pistol, elevation);
            for (double severity : new double[]{0, .0714, .5, .94, 1}) {
                double[] injuries = new double[4];
                injuries[left ? 0 : 1] = severity;
                var state = McRig.renderState(McRig.injuredPose(pose, injuries, false), origin, size);
                var gun = HumanoidGun.raised(PoseSource.fromState(state, size), 1, left, pistol);
                var dir = new Vector3f(0, 0, -1).rotate(gun.rotation());
                assertEquals(elevation, Math.atan2(dir.y, Math.hypot(dir.x, dir.z)), 1e-5);
                assertEquals(Math.sin(yaw) * Math.cos(elevation), dir.x, 1e-5);
                assertEquals(Math.cos(yaw) * Math.cos(elevation), dir.z, 1e-5);
            }
        }
    }

    @Test void longGunKeepsBothHandsOnTheBarrelLineThroughoutAStrideAndTurn() {
        for (boolean left : new boolean[]{false, true})
        for (int degrees = 0; degrees < 360; degrees += 10)
        for (double pitch : new double[]{-.55, 0, .55})
        for (double elevation : new double[]{-.50, -.25, 0, .16}) {
            double a = Math.toRadians(degrees);
            var walk = McRig.walkingPose(new double[]{0, 0, .75}, 0, 2 * a, .8);
            var pose = McRig.humanoidGunPose(walk, new double[]{Math.sin(a), -Math.cos(a), Math.tan(pitch)},
                    left, false, elevation);
            connected(pose);
            int rear = left ? McRig.L_HAND : McRig.R_HAND;
            int front = left ? McRig.R_HAND : McRig.L_HAND;
            var gaze = M.rot(Arrays.copyOfRange(pose[McRig.HEAD_B], 3, 7), new double[]{0, -1, 0});
            var horizontal = M.norm(new double[]{gaze[0], gaze[1], 0});
            var gap = M.sub(p(pose[front]), p(pose[rear]));
            double along = M.dot(gap, horizontal);
            // Reconstruct the inclination exactly as the item renderer does. Neither arm
            // may hit its IK limit and drag the fore-end off the intended line of aim.
            assertEquals(.35, Math.hypot(along, gap[2]), 1e-6);
            assertEquals(M.clamp(pitch + elevation, -.80, .72), Math.atan2(gap[2], along), 1e-6);
            if (pitch == 0 && elevation == 0) {
                assertTrue(pose[rear - 1][2] < pose[rear][2]);
                assertTrue(pose[front - 1][2] < pose[front][2]);
            }
        }
    }

    @Test void armedZombieKeepsItsHeadAboveTheNeckThroughBackwardTurnsAndStrides() {
        for (boolean left : new boolean[]{false, true})
        for (boolean pistol : new boolean[]{false, true})
        for (int degrees = 0; degrees < 360; degrees += 5) {
            double a = Math.toRadians(degrees);
            var walk = McRig.walkingPose(new double[]{0, 0, .75}, 0, a * 2, .85);
            var pose = McRig.humanoidGunPose(walk, new double[]{Math.sin(a), -Math.cos(a), .4 * Math.sin(3*a)},
                    left, pistol, 0);
            connected(pose);
            var head = Arrays.copyOfRange(pose[McRig.HEAD_B], 3, 7);
            var chest = Arrays.copyOfRange(pose[McRig.SPINE2], 3, 7);
            var gaze = M.rot(head, new double[]{0, -1, 0});
            assertTrue(M.dot(gaze, M.rot(chest, new double[]{0, -1, 0})) > .60);
            assertTrue(M.rot(head, new double[]{0, 0, 1})[2] > .8);
            assertTrue(pose[McRig.HEAD_B][2] > pose[McRig.NECK][2]);
            for (int bone = McRig.L_UPLEG; bone < McRig.BONES; bone++) assertArrayEquals(walk[bone], pose[bone]);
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
