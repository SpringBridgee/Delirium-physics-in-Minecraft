package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.BladeMotion;
import dev.ragdoll.forge.body.DuelPose;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static dev.ragdoll.physics.Skeleton.*;
import static org.junit.jupiter.api.Assertions.*;

class CombatTransitionTest {
    private static PoseSource body(double x, float yaw) {
        return (part, delta, p, q) -> {
            p[0] = x;
            p[1] = 70;
            p[2] = -500000;
            q.rotationY(yaw);
        };
    }

    private static AttackPose attack(PoseSource base, float angle, boolean active) {
        var right = new AttackPose.Arm(new Vector3f(-5, 2, 0), new Quaternionf().rotateX(angle),
                new Vector3f(4, 1, 0), new Quaternionf().rotateY(.8f));
        var left = new AttackPose.Arm(new Vector3f(5, 2, 0), new Quaternionf().rotateX(angle),
                new Vector3f(-3, 0, 0), new Quaternionf().rotateX(-1));
        return new AttackPose(base, 0, new AttackPose.Frame(right, left,
                new Quaternionf().rotateY(angle * .3f), new Quaternionf(), true, false), active);
    }

    private static Quaternionf rotation(PoseSource pose, int part) {
        var result = new Quaternionf();
        pose.lerpPart(part, 0, new double[3], result);
        return result;
    }

    private static Vec3 point(PoseSource source, int part, double[] pivot) {
        double[] p = new double[3];
        var q = new Quaternionf();
        source.lerpPart(part, 0, p, q);
        var offset = new Vector3f((float) -pivot[0], (float) -pivot[1], (float) pivot[2])
                .mul((float) source.size().body / 16).rotate(q);
        return new Vec3(p[0] + offset.x, p[1] + offset.y, p[2] + offset.z);
    }

    @Test void armTransitionFollowsCurrentDisplacementAndKeepsEveryJointAttached() {
        for (var size : new BipedSize[]{BipedSize.ADULT, BipedSize.BABY}) {
            var before = PoseSource.sized(body(500000, 0), size);
            var here = PoseSource.sized(body(500009, 1.2f), size);
            var change = new CombatTransition();
            change.sample(before, attack(before, -1.2f, true), 0, 100);
            var halfway = change.sample(here, here, 0, 101.25);
            assertEquals(0, point(here, BODY, new double[]{0, 12, 0})
                    .distanceTo(point(halfway, BODY, new double[]{0, 12, 0})), 1e-6);
            for (int part : new int[]{HEAD, R_UARM, R_LARM, L_UARM, L_LARM})
                assertEquals(0, point(halfway, part, JOINT_CENTER[part])
                        .distanceTo(point(halfway, PARENT[part], JOINT_CENTER[part])), 1e-6);
            for (int part = R_THIGH; part < PARTS; part++) {
                assertEquals(point(here, part, PIVOT[part]), point(halfway, part, PIVOT[part]));
                assertEquals(rotation(here, part), rotation(halfway, part));
            }
            assertEquals(2, change.grip(false).offset.x, 1e-5);
            assertEquals(-1.5, change.grip(true).offset.x, 1e-5);
            assertEquals(1, Math.abs(change.grip(false).item.dot(new Quaternionf().rotateY(.4f))), 1e-5);
            assertSame(here, change.sample(here, here, 0, 102.5));
        }
    }

    @Test void returningToCombatStartsAtTheCurrentArmsWithoutTheOldGrip() {
        var change = new CombatTransition();
        var rig = body(0, 0);
        change.sample(rig, attack(rig, -1.7f, true), 0, 22);
        var after = body(1, 1.2f);
        var ready = attack(after, .9f, false);
        var first = change.begin(after, ready, 0, 23);
        assertEquals(1, Math.abs(rotation(first, R_UARM).dot(rotation(after, R_UARM))), 1e-5);
        assertEquals(0, change.grip(false).offset.length(), 1e-5);
        assertSame(ready, change.sample(after, ready, 0, 25.5));
    }

    @Test void interruptionStartsFromDisplayedPoseAndResumesUnfilteredAfterAGap() {
        var rig = body(0, 0);
        var change = new CombatTransition();
        var first = attack(rig, -1.7f, true);
        var second = attack(rig, .1f, false);
        change.sample(rig, first, 0, 12);
        var interrupted = rotation(change.sample(rig, second, 0, 13), R_LARM);
        assertTrue(Math.abs(interrupted.dot(rotation(second, R_LARM))) < .99);
        var resumed = change.sample(rig, first, 0, 13);
        assertEquals(1, Math.abs(interrupted.dot(rotation(resumed, R_LARM))), 1e-5);
        assertSame(second, change.sample(rig, second, 0, 20));
        assertSame(first, change.sample(rig, first, 0, 19));
    }

    @Test void sameFlagComboDoesNotJumpOrDependOnTheRenderRate() {
        var rig = body(0, 0);
        var first = attack(rig, -2.25f, true);
        var next = attack(rig, .25f, true);
        var slow = new CombatTransition();
        var fast = new CombatTransition();
        slow.sample(rig, first, 0, 10);
        fast.sample(rig, first, 0, 10);
        assertInstanceOf(CombatTransition.class, slow.sample(rig, next, 0, 10.5));
        for (int i = 1; i <= 5; i++) fast.sample(rig, next, 0, 10 + i * .1);
        assertEquals(1, Math.abs(rotation(fast, R_UARM).dot(rotation(slow, R_UARM))), 1e-6);
        assertSame(next, fast.sample(rig, next, 0, 12.5));
    }

    @Test void sheathedGripReturnsExactlyAtBothEndsOfTheBladeClock() {
        var rig = body(0, 0);
        var path = new DuelPose.Path(BladeMotion.SPEAR, 0, 0, 1.47f, false);
        var feet = new Vec3(0, 68.5, -500000);
        for (double age : new double[]{0, .5, 1, path.move().total - 1, path.move().total - .5}) {
            var frame = path.sample(feet, rig.size(), age);
            var blade = new BladePose(rig, new DuelPose(path, frame, rig.size(), feet), path.move(), age);
            var displayed = new CombatTransition().sample(rig, blade, 0, age);
            assertEquals(frame.weight(), BladePose.weaponMix(displayed), 1e-6);
            assertEquals(age != 0, BladePose.controlsWeapon(displayed));
        }
    }

    @Test void bladeTracksServerDuringContactAndStopsWithoutAnInstantWeaponSwitch() {
        var rig = body(0, 0);
        var path = new DuelPose.Path(BladeMotion.SWING, 0, 0, 1.12f, false);
        var feet = new Vec3(0, 68.5, -500000);
        var pose = new DuelPose(path, path.sample(feet, rig.size(), 5), rig.size(), feet);
        var blade = new BladePose(rig, pose, path.move(), 5);
        var change = new CombatTransition();
        change.sample(rig, attack(rig, -.8f, true), 0, 2);
        assertSame(blade, change.sample(rig, blade, 0, 3));
        assertInstanceOf(CombatTransition.class, change.sample(rig, rig, 0, 4.25));
        assertEquals(.5, change.bladeWeight(), 1e-6);
        assertEquals(1.12, change.edge().length(), 1e-5);
        assertSame(rig, change.sample(rig, rig, 0, 5.5));
    }

    @Test void bladeHandleStaysAtTheHandWhileItsScaleAndOrientationChange() {
        var grip = new Vector3f(.3f, 1.3f, -.2f);
        var pivot = new Vector3f(.2f, .2f, 0);
        var held = new Matrix4f().translation(grip).rotateY(1.25f).scale(.85f).translate(-.2f, -.2f, 0);
        var blade = new Matrix4f().translation(grip).rotateX(1.5f).scale(1.2f).translate(-.2f, -.2f, 0);
        for (float weight : new float[]{0, .25f, .5f, .75f, 1}) {
            var stack = new PoseStack();
            assertTrue(EquipmentRenderer.blendWeapon(stack, grip, held, blade, weight));
            assertEquals(0, stack.last().pose().transformPosition(new Vector3f(pivot)).distance(grip), 1e-6);
            if (weight == 0) assertTrue(stack.last().pose().equals(held, 1e-5f));
            if (weight == 1) assertTrue(stack.last().pose().equals(blade, 1e-5f));
        }
        assertFalse(EquipmentRenderer.blendWeapon(new PoseStack(), grip, new Matrix4f().zero(), blade, .5f));
    }
}
