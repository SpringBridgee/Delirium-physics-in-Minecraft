package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.ragdoll.physics.Skeleton.*;

/** Retarget rigid Player Animator arms to the rig without moving the pelvis or stretching bones. */
final class AttackPose implements PoseSource {
    record Arm(Vector3f shoulder, Quaternionf rotation, Vector3f itemOffset, Quaternionf itemRotation) {
        Vector3f grip(int side) {
            return new Vector3f(side, 10, -2).rotate(rotation).add(shoulder);
        }
    }
    record Frame(Arm right, Arm left, Quaternionf body, Quaternionf torso, boolean twoHanded, boolean leftMain) {}

    private final PoseSource base;
    private final double[][] position = new double[L_LARM + 1][3];
    private final Quaternionf[] rotation = new Quaternionf[L_LARM + 1];
    private final Quaternionf[] wrist = new Quaternionf[2];
    private final Frame frame;
    final boolean active;
    final Quaternionf chest = new Quaternionf();

    private static Vector3f shoulder(int side, Quaternionf turn) {
        return new Vector3f(side * 5, -10, 0).rotate(turn).add(0, 12, 0);
    }

    // Project unreachable hand targets onto small shared rotations about the waist.
    // Each step uses the shoulder's angular lever arm. No frame-rate dependent state.
    static Quaternionf fit(Vector3f right, Vector3f left, Quaternionf torso) {
        Vector3f angles = torso.getEulerAnglesZYX(new Vector3f());
        Quaternionf turn = new Quaternionf();
        for (int i = 0; i <= 5; i++) {
            angles.x = Mth.clamp(angles.x, -.14f, .14f);
            angles.y = Mth.clamp(angles.y, -.314f, .314f);
            angles.z = Mth.clamp(angles.z, -.105f, .105f);
            turn.rotationZYX(angles.z, angles.y, angles.x);
            if (i == 5) break;
            Vector3f correction = new Vector3f();
            for (int side = -1; side <= 1; side += 2) {
                Vector3f pivot = shoulder(side, turn);
                Vector3f to = new Vector3f(side < 0 ? right : left).sub(pivot);
                float length = to.length();
                if (length < 1e-5f) continue;
                float error = length - Mth.clamp(length, 3.5f, 10.1f);
                if (error == 0) continue;
                Vector3f axis = pivot.sub(0, 12, 0).cross(to.div(length));
                correction.fma(error / (12 + axis.lengthSquared()), axis);
            }
            if (correction.lengthSquared() < 1e-8f) break;
            angles.fma(.65f, correction);
        }
        return turn;
    }

    // Transform a model-space rotation through the renderer's (-x, -y, z) basis.
    private static Quaternionf basis(Quaternionf q) {
        return new Quaternionf(-q.x, -q.y, q.z, q.w);
    }

    AttackPose(PoseSource base, float delta, Frame frame) {
        this(base, delta, frame, true);
    }

    AttackPose(PoseSource base, float delta, Frame frame, boolean active) {
        this.active = active;
        this.base = base;
        this.frame = frame;
        Vector3f right = frame.right.grip(-1), left = frame.left.grip(1);
        Quaternionf turn = fit(right, left, frame.torso);
        base.lerpPart(BODY, delta, position[BODY], chest);
        Quaternionf parent = new Quaternionf(chest).mul(frame.body);
        rotation[BODY] = new Quaternionf(parent).mul(basis(turn));
        Vector3f waist = new Vector3f(0, -.75f * (float) size().body, 0);
        Vector3f shift = new Vector3f(waist).rotate(chest).sub(waist.rotate(rotation[BODY]));
        for (int i = 0; i < 3; i++) position[BODY][i] += shift.get(i);
        // Keep the physics look direction and attach the neck to the moved chest.
        rotation[HEAD] = new Quaternionf();
        base.lerpPart(HEAD, delta, position[HEAD], rotation[HEAD]);
        for (int i = 0; i < 3; i++) position[HEAD][i] += shift.get(i);

        // Preserve the authored grip separation if the main hand reaches its joint limit.
        if (frame.leftMain) {
            Vector3f miss = solve(1, frame.left, turn, parent, left);
            solve(-1, frame.right, turn, parent, frame.twoHanded ? right.add(miss) : right);
        } else {
            Vector3f miss = solve(-1, frame.right, turn, parent, right);
            solve(1, frame.left, turn, parent, frame.twoHanded ? left.add(miss) : left);
        }
    }

    private Vector3f solve(int side, Arm arm, Quaternionf turn, Quaternionf parent, Vector3f grip) {
        int upper = side < 0 ? R_UARM : L_UARM, lower = upper + 1;
        Vector3f target = new Vector3f(grip).sub(shoulder(side, turn));
        // |(side,4,0) + Rx(elbow) (0,6,-2)|² = 57 + 48 cos(elbow) + 16 sin(elbow).
        double cosine = (target.lengthSquared() - 57) / Math.hypot(48, 16);
        float elbow = (float) Mth.clamp(Math.atan2(16, 48) - Math.acos(Mth.clamp(cosine, -1, 1)),
                Math.toRadians(-135), 0);
        Vector3f local = new Vector3f(0, 6, -2).rotateX(elbow).add(side, 4, 0).rotate(arm.rotation);
        Quaternionf align = new Quaternionf();
        if (target.lengthSquared() > 1e-8f) align.rotationTo(local, target);
        Quaternionf up = new Quaternionf(align).mul(arm.rotation).normalize();
        Quaternionf low = new Quaternionf(up).rotateX(elbow);
        rotation[upper] = new Quaternionf(parent).mul(basis(up));
        rotation[lower] = new Quaternionf(parent).mul(basis(low));
        attach(upper, BODY);
        attach(lower, upper);
        wrist[side < 0 ? 0 : 1] = low.invert().mul(arm.rotation);
        return local.rotate(align).sub(target);
    }

    private void attach(int part, int parent) {
        double[] p = JOINT_CENTER[part];
        Vector3f joint = new Vector3f((float) -p[0], (float) -p[1], (float) p[2]).mul((float) size().body / 16);
        Vector3f shift = new Vector3f(joint).rotate(rotation[parent]).sub(joint.rotate(rotation[part]));
        for (int i = 0; i < 3; i++) position[part][i] = position[parent][i] + shift.get(i);
    }

    boolean jumped(Quaternionf right, Quaternionf left) {
        // Some soldier combos replace the clip without toggling their active flag.
        return Math.abs(rotation[R_UARM].dot(right)) < .65f || Math.abs(rotation[L_UARM].dot(left)) < .65f;
    }

    void copyGrip(int index, CombatTransition.Grip out) {
        Arm arm = index == 0 ? frame.right : frame.left;
        out.wrist.set(wrist[index]);
        out.offset.set(arm.itemOffset);
        out.item.set(arm.itemRotation);
    }

    void orientWrist(PoseStack matrices, boolean left) {
        matrices.mulPose(wrist[left ? 1 : 0]);
    }

    void itemTrack(PoseStack matrices, boolean left) {
        Arm arm = left ? frame.left : frame.right;
        Vector3f v = arm.itemOffset;
        matrices.translate(v.x / 16, v.y / 16, v.z / 16);
        matrices.mulPose(arm.itemRotation);
    }

    @Override public BipedSize size() { return base.size(); }

    @Override public void lerpPart(int part, float delta, double[] p, Quaternionf q) {
        if (part > L_LARM) {
            base.lerpPart(part, delta, p, q);
            return;
        }
        System.arraycopy(position[part], 0, p, 0, 3);
        q.set(rotation[part]);
    }
}
