package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import dev.ragdoll.physics.BipedSize;

import static dev.ragdoll.physics.Skeleton.*;

/**
 * The Minecraft biped as a Delirium rig: 18 bones with Mixamo-style names placed on the vanilla
 * model's joints (model px, standing, arms down = the model's own bind pose), the bone each of
 * our 10 render boxes hangs from, forward kinematics from Delirium's rig pose, and the poses we
 * feed it (vanilla walk/zombie arms on takeover, the get-up clip).
 *
 * NM space: Z up, metres. Bind pose: facing -Y (Minecraft yaw 0, facing +Z), feet on z = 0.
 * MC -> NM: (x, y, z) -> (x, -z, y). Model px -> NM: (mx, mz, 24 - my) / 16.
 */
public final class McRig {
    private McRig() {}

    public static final String[] NAMES = {
            "Hips", "Spine", "Spine1", "Spine2", "Neck", "Head",
            "LeftArm", "LeftForeArm", "LeftHand", "RightArm", "RightForeArm", "RightHand",
            "LeftUpLeg", "LeftLeg", "LeftFoot", "RightUpLeg", "RightLeg", "RightFoot"};
    public static final int HIPS = 0, SPINE = 1, SPINE1 = 2, SPINE2 = 3, NECK = 4, HEAD_B = 5,
            L_ARM = 6, L_FORE = 7, L_HAND = 8, R_ARM = 9, R_FORE = 10, R_HAND = 11,
            L_UPLEG = 12, L_LEG = 13, L_FOOT = 14, R_UPLEG = 15, R_LEG = 16, R_FOOT = 17;
    public static final int BONES = 18;
    public static final int[] PARENT = {-1, 0, 1, 2, 3, 4, 3, 6, 7, 3, 9, 10, 0, 12, 13, 0, 15, 16};
    /** Bone origins in model px (vanilla biped joints; neck/hand/foot placed inside the boxes). */
    static final double[][] MODEL = {
            {0, 12, 0}, {0, 9, 0}, {0, 6, 0}, {0, 3, 0}, {0, 0, 0}, {0, -2, 0},
            {5, 2, 0}, {6, 6, 0}, {6, 10.5, 0}, {-5, 2, 0}, {-6, 6, 0}, {-6, 10.5, 0},
            {1.9, 12, 0}, {1.9, 18, 0}, {1.9, 22.5, 0}, {-1.9, 12, 0}, {-1.9, 18, 0}, {-1.9, 22.5, 0}};
    /** Half thickness of the body around each bone (for putting a pose on the ground). */
    static final double[] THICK = {0.13, 0.13, 0.13, 0.13, 0.13, 0.25, 0.13, 0.13, 0.13, 0.13, 0.13, 0.13, 0.13, 0.13, 0.1, 0.13, 0.13, 0.1};

    /** Bind pose bone positions in NM space. */
    public static final double[][] BIND = new double[BONES][];
    /** Render box -> bone it hangs from. */
    public static final int[] PART_BONE = new int[PARTS];
    /** Render box bind frame in NM space (centre, rotation). */
    static final double[][] PART_CENTER = new double[PARTS][];
    static final double[][] PART_ROT = new double[PARTS][];

    /** r = rotation about +X by 90 deg: q_nm = r q_mc r^-1. */
    static final double[] R = {Math.sin(Math.PI / 4), 0, 0, Math.cos(Math.PI / 4)};

    static {
        for (int b = 0; b < BONES; b++) BIND[b] = modelToNm(MODEL[b]);
        PART_BONE[HEAD] = HEAD_B; PART_BONE[BODY] = SPINE1;
        PART_BONE[R_UARM] = R_ARM; PART_BONE[R_LARM] = R_FORE; PART_BONE[L_UARM] = L_ARM; PART_BONE[L_LARM] = L_FORE;
        PART_BONE[R_THIGH] = R_UPLEG; PART_BONE[R_SHIN] = R_LEG; PART_BONE[L_THIGH] = L_UPLEG; PART_BONE[L_SHIN] = L_LEG;
        // the render boxes' frames at yaw 0: L space rotated 180 deg about MC Y
        double[] qYawMc = {0, 1, 0, 0};
        double[] qNm = mcToNmRot(qYawMc);
        for (int p = 0; p < PARTS; p++) {
            double[] c = new double[3];
            for (int a = 0; a < 3; a++) c[a] = (BOX_MIN[p][a] + BOX_MAX[p][a]) / 2;
            PART_CENTER[p] = modelToNm(c);
            PART_ROT[p] = qNm;
        }
    }

    public static double[] modelToNm(double[] m) {
        return new double[]{m[0] / 16.0, m[2] / 16.0, (24 - m[1]) / 16.0};
    }

    public static double[] mcToNmRot(double[] q) { return M.qMul(M.qMul(R, q), M.qConj(R)); }
    public static double[] nmToMcRot(double[] q) { return M.qMul(M.qMul(M.qConj(R), q), R); }

    /** Bind frames for nm_rig_create / nm_rig_joints: 7 floats per bone (identity rotations). */
    public static float[] bindFrames() {
        float[] out = new float[BONES * 7];
        for (int b = 0; b < BONES; b++) {
            out[b * 7] = (float) BIND[b][0]; out[b * 7 + 1] = (float) BIND[b][1]; out[b * 7 + 2] = (float) BIND[b][2];
            out[b * 7 + 6] = 1;
        }
        return out;
    }

    public static float[] bindPositions() {
        float[] out = new float[BONES * 3];
        for (int b = 0; b < BONES; b++) for (int a = 0; a < 3; a++) out[b * 3 + a] = (float) BIND[b][a];
        return out;
    }

    // ---------------------------------------------------------------- poses (bone world frames, NM space)

    /** World frames from per-bone LOCAL rotations (relative to the parent, about bind axes) and a hips position. */
    public static double[][] fk(double[][] local, double[] hips) {
        double[][] rot = new double[BONES][], pos = new double[BONES][];
        for (int b = 0; b < BONES; b++) {
            int p = PARENT[b];
            if (p < 0) { rot[b] = local[b]; pos[b] = hips.clone(); continue; }
            rot[b] = M.qMul(rot[p], local[b]);
            pos[b] = M.add(pos[p], M.rot(rot[p], M.sub(BIND[b], BIND[p])));
        }
        double[][] out = new double[BONES][];
        for (int b = 0; b < BONES; b++) out[b] = new double[]{pos[b][0], pos[b][1], pos[b][2], rot[b][0], rot[b][1], rot[b][2], rot[b][3]};
        return out;
    }

    public static float[] flatten(double[][] frames) {
        float[] f = new float[BONES * 7];
        for (int b = 0; b < BONES; b++) for (int i = 0; i < 7; i++) f[b * 7 + i] = (float) frames[b][i];
        return f;
    }

    static double[] qx(double a) { return new double[]{Math.sin(a / 2), 0, 0, Math.cos(a / 2)}; }
    static double[] qy(double a) { return new double[]{0, Math.sin(a / 2), 0, Math.cos(a / 2)}; }
    static double[] qz(double a) { return new double[]{0, 0, Math.sin(a / 2), Math.cos(a / 2)}; }

    /** NM yaw (about +Z) for a Minecraft body yaw in degrees. */
    public static double nmYaw(double mcYawDeg) { return -Math.toRadians(mcYawDeg); }

    /**
     * A standing/walking biped pose (vanilla BipedEntityModel angles): legs swing by the limb
     * animator, arms at `armPitch` (zombie: about -1.4 forward), hips at `hipsNm` facing mcYaw.
     */
    public static double[][] bipedPose(double[] hipsNm, double mcYawDeg, double limbPos, double limbSpeed, double armPitch) {
        double[][] local = new double[BONES][];
        for (int b = 0; b < BONES; b++) local[b] = M.qId();
        local[HIPS] = qz(nmYaw(mcYawDeg));
        double rl = Math.cos(limbPos * 0.6662) * 1.4 * limbSpeed;
        double ll = Math.cos(limbPos * 0.6662 + Math.PI) * 1.4 * limbSpeed;
        local[R_UPLEG] = qx(rl);
        local[L_UPLEG] = qx(ll);
        local[R_ARM] = qx(armPitch);
        local[L_ARM] = qx(armPitch);
        return fk(local, hipsNm);
    }

    /** An upright arm target in the current chest frame, with a small bend at the elbow. */
    static double[][] restingArms(double[][] pose) {
        return locomotionArms(pose, 0);
    }

    static double[][] locomotionArms(double[][] pose, double running) {
        double[][] target = pose.clone();
        double[] chest = rotation(pose[SPINE2]);
        double[] forward = M.rot(chest, new double[]{0, -1, 0});
        double lead = M.dot(M.sub(position(pose[R_FOOT]), position(pose[L_FOOT])), forward);
        for (int shoulder : new int[]{L_ARM, R_ARM}) {
            double swing = M.clamp(lead * 1.6, -.75, .75) * running;
            double[] upper = M.qMul(chest, qx(shoulder == R_ARM ? swing : -swing));
            double[] elbow = M.qMul(upper, qx(-.12 - .8 * running));
            int forearm = shoulder + 1;
            int hand = shoulder + 2;
            double[] socket = position(pose[shoulder]);
            double[] joint = M.add(socket, M.rot(upper, M.sub(BIND[forearm], BIND[shoulder])));
            double[] wrist = M.add(joint, M.rot(elbow, M.sub(BIND[hand], BIND[forearm])));
            target[shoulder] = frame(socket, upper);
            target[forearm] = frame(joint, elbow);
            target[hand] = frame(wrist, elbow);
        }
        return target;
    }

    /** Distance-driven gait used by animated rendering and server hit geometry. */
    public static double[][] walkingPose(double[] hips, double yaw, double phase, double speed) {
        double[][] local = new double[BONES][];
        for (int b = 0; b < BONES; b++) local[b] = M.qId();
        double amount = M.clamp(speed, 0, 1), swing = Math.cos(phase), stride = Math.sin(phase);
        double run = M.smoothstep(.72, 1, amount);
        double legSwing = (.68 + .2 * run) * amount * swing;
        // Around midstance roll the shin box about its grounded edge.
        // One radian of adult gait advances the root by 1 / (3 * .6) blocks.
        double midstance = Math.asin(Math.abs(swing));
        double depth = BOX_MAX[R_SHIN][2] / 16;
        double length = (BOX_MAX[R_SHIN][1] - MODEL[R_UPLEG][1]) / 16;
        double pivotAngle = Math.atan2(depth, length)
                + Math.asin(M.clamp((midstance / 1.8 - depth) / Math.hypot(length, depth), -1, 1));
        double planted = run * (1 - M.smoothstep(.72, 1.25, midstance));
        legSwing += planted * (Math.copySign(pivotAngle, swing) - legSwing);
        double rightKnee = Math.pow(Math.max(0, Math.sin(phase)), 2) * (.58 + .62 * run) * amount;
        double leftKnee = Math.pow(Math.max(0, -Math.sin(phase)), 2) * (.58 + .62 * run) * amount;
        double twist = stride * .025 * amount;
        local[HIPS] = qz(nmYaw(yaw) + twist);
        double lean = (.035 + .075 * run) * amount;
        double weightShift = stride * (.035 - .012 * run) * amount;
        double roll = stride * (.045 - .015 * run) * amount;
        local[SPINE] = M.qMul(M.qMul(qz(-twist), qy(-roll)), qx(lean));
        local[SPINE1] = M.qMul(qz(-twist), qy(roll * .45));
        local[HEAD_B] = M.qMul(M.qMul(qz(twist), qy(roll * .55)), qx(-lean));
        local[R_UPLEG] = qx(legSwing - rightKnee * .45);
        local[L_UPLEG] = qx(-legSwing - leftKnee * .45);
        local[R_LEG] = qx(rightKnee);
        local[L_LEG] = qx(leftKnee);
        double armSwing = .7 * amount * (1 + .08 * run);
        local[R_ARM] = qx(-swing * armSwing);
        local[L_ARM] = qx(swing * armSwing);
        local[R_FORE] = qx(-(.10 + .55 * run + .16 * Math.max(0, stride)) * amount);
        local[L_FORE] = qx(-(.10 + .55 * run + .16 * Math.max(0, -stride)) * amount);
        double[] root = hips.clone();
        double[] sway = M.rot(qz(nmYaw(yaw)), new double[]{weightShift, 0, 0});
        root[0] += sway[0];
        root[1] += sway[1];
        // The stance knee is straight. Place its lowest shin-box corner on the
        // floor, allowing a short flight around the running stride exchange.


        double stanceDepth = length * Math.cos(legSwing) + depth * Math.abs(Math.sin(legSwing));
        double flight = .045 * run * Math.pow(swing, 8);
        root[2] += stanceDepth - length + flight;
        return fk(local, root);
    }

    /** Continuous surface stroke, shared by rendering and physics handoff. */
    public static double[][] swimmingPose(double[] hips, double yaw, double phase) {
        double[][] local = new double[BONES][];
        for (int b = 0; b < BONES; b++) local[b] = M.qId();
        local[HIPS] = M.qMul(qz(nmYaw(yaw)), qx(1.05));
        local[HEAD_B] = qx(-.65);
        for (int side = 0; side < 2; side++) {
            double cycle = phase + side * Math.PI;
            double stroke = Math.sin(cycle);
            int arm = side == 0 ? L_ARM : R_ARM;
            int fore = side == 0 ? L_FORE : R_FORE;
            int thigh = side == 0 ? L_UPLEG : R_UPLEG;
            int shin = side == 0 ? L_LEG : R_LEG;
            local[arm] = M.qMul(qy((side == 0 ? -.3 : .3)), qx(-1.5 + 1.1 * stroke));
            local[fore] = qx(-.35 - .65 * Math.max(0, stroke));
            local[thigh] = qx(.28 * Math.sin(cycle * 3));
            local[shin] = qx(.12 + .35 * Math.max(0, -Math.sin(cycle * 3)));
        }
        return fk(local, hips);
    }

    /** One-handed surface carry. Only replace the gun arm, keeping the other stroke,
     * body inclination, neck and kick exactly as sampled by swimmingPose. */
    public static void swimWithGun(double[][] pose, boolean leftMain, double phase) {
        int arm = leftMain ? L_ARM : R_ARM;
        double side = leftMain ? 1 : -1;
        double[] chest = rotation(pose[SPINE2]);
        double[] outside = M.rot(chest, new double[]{side, 0, 0});
        double[] forward = M.cross(new double[]{0, 0, 1}, M.mul(outside, -side));
        double stroke = Math.sin(phase + (leftMain ? Math.PI : 0));
        double[] grip = M.add(position(pose[arm]), M.mul(forward, .34 + .025 * stroke));
        grip = M.add(grip, M.mul(outside, .095));
        grip[2] += .125 + .02 * stroke;
        aimArm(pose, arm, grip, chest, M.add(M.mul(outside, .45), new double[]{0, 0, -1}));
    }

    /** Targets each hand separately, keeping a bend at the elbows. */
    static double[][] reachingArms(double[][] pose, double[] aim) {
        double[][] target = pose.clone();
        double[] chest = rotation(pose[SPINE2]);
        double[] forward = M.rot(chest, new double[]{0, -1, 0});
        double[] direction = M.norm(aim);
        double facing = M.dot(direction, forward);
        if (facing < .4) direction = M.norm(M.add(direction, M.mul(forward, .4 - facing)));
        double reach = M.len(M.sub(BIND[L_HAND], BIND[L_ARM])) * .82;
        for (int shoulder : new int[]{L_ARM, R_ARM}) {
            double[] socket = position(pose[shoulder]);
            double[] side = M.rot(chest, new double[]{shoulder == L_ARM ? 1 : -1, 0, -.5});
            aimArm(target, shoulder, M.add(socket, M.mul(direction, reach)), chest, side);
        }
        return target;
    }

    /**
     * Half the gap (bind units) between the two hand targets. Below zero: the targets cross a little, since the
     * shoulders' limits and the arms' tone stop the physical hands short of them (they then end about touching).
     */
    private static final double AIM_HAND_GAP = -0.04;
    /** Share of the arm's full length used for the reach: the elbows keep a small bend. */
    private static final double AIM_REACH = 0.93;

    /**
     * Both arms raised along `aim` (NM space) from the current chest, the hands meeting in front of it (a bow held
     * out with both hands). Only the arm bones change: the trunk stays wherever the physics has it.
     */
    static double[][] aimingArms(double[][] pose, double[] aim) {
        double[][] target = pose.clone();
        double[] chest = rotation(pose[SPINE2]);
        double[] forward = M.rot(chest, new double[]{0, -1, 0});
        double[] up = M.rot(chest, new double[]{0, 0, 1});
        double[] dir = M.norm(aim);
        if (M.len(dir) < 0.5) dir = forward;
        // A target behind the chest would cross the arms through it: keep the aim in front.
        double ahead = M.dot(dir, forward);
        if (ahead < 0.35) dir = M.norm(M.add(dir, M.mul(forward, 0.35 - ahead)));
        double[] left = position(pose[L_ARM]), right = position(pose[R_ARM]);
        double[] mid = M.mul(M.add(left, right), 0.5);
        double upper = M.len(M.sub(BIND[L_FORE], BIND[L_ARM])), lower = M.len(M.sub(BIND[L_HAND], BIND[L_FORE]));
        double reach = (upper + lower) * AIM_REACH;
        double half = Math.max(0, M.len(M.sub(left, right)) / 2 - AIM_HAND_GAP);
        double[] hands = M.add(mid, M.mul(dir, Math.sqrt(Math.max(0.01, reach * reach - half * half))));
        for (int shoulder : new int[]{L_ARM, R_ARM}) {
            double[] socket = position(pose[shoulder]);
            double[] side = M.norm(M.sub(socket, mid));
            double[] hand = M.add(hands, M.mul(side, AIM_HAND_GAP));
            // elbows out to the side and a little down
            aimArm(target, shoulder, hand, chest, M.sub(M.mul(side, 0.8), M.mul(up, 0.6)));
        }
        return target;
    }

    /** Shoulder-height two-handed item pose. All inputs use rig coordinates. */
    public static double[][] raisedGunArms(double[][] pose, double[] aim, boolean leftMain) {
        double[][] result = pose.clone();
        int main = leftMain ? L_ARM : R_ARM;
        int support = leftMain ? R_ARM : L_ARM;
        double[] chest = rotation(pose[SPINE2]);
        double[] up = M.rot(chest, new double[]{0, 0, 1});
        double[] forward = M.rot(chest, new double[]{0, -1, 0});
        double[] dir = M.norm(aim);
        double ahead = M.dot(dir, forward);
        if (ahead < .35) dir = M.norm(M.add(dir, M.mul(forward, .35 - ahead)));
        double[] across = M.norm(M.sub(position(pose[support]), position(pose[main])));
        // Turn the support shoulder forward around the waist, then incline the upper body.
        double twist = Math.copySign(.52, M.dot(M.cross(across, forward), up));
        double[] tilt = M.qMul(M.qAxisAngle(up, twist), M.qAxisAngle(M.norm(M.cross(up, forward)), .12));
        double[] waist = position(pose[SPINE]);
        for (int bone = SPINE; bone <= R_HAND; bone++) {
            double[] moved = M.add(waist, M.rot(tilt, M.sub(position(pose[bone]), waist)));
            // Keep the head's gaze independent of the turned shoulders.
            double[] q = bone == HEAD_B ? rotation(pose[bone]) : M.qMul(tilt, rotation(pose[bone]));
            result[bone] = frame(moved, q);
        }
        chest = rotation(result[SPINE2]);
        double[] shoulder = position(result[main]);
        across = M.norm(M.sub(position(result[support]), shoulder));
        double armLength = M.len(M.sub(BIND[main+1], BIND[main])) + M.len(M.sub(BIND[main+2], BIND[main+1]));
        double[] grip = M.add(shoulder, M.add(M.mul(across, .045), M.add(M.mul(up, .045), M.mul(dir, .94 * armLength))));
        double[] front = M.add(grip, M.add(M.mul(dir, .15), M.mul(across, .05)));
        aimArm(result, main, grip, chest, M.add(M.mul(across, -.7), M.mul(up, -.8)));
        aimArm(result, support, front, chest, M.add(M.mul(across, .35), M.mul(up, -.85)));
        return result;
    }

    public static final double PISTOL_GRIP_DROP = .035;
    public static final double RIFLE_GRIP_DROP = .065;
    public static final double RIFLE_GRIP_REACH = .235;
    public static final double RIFLE_GRIP_LIFT = .115;

    /**
     * Keep the gaze, shoulders and grips in one pelvis-relative frame. The balancer may look
     * backwards during a step. It still owns the hips, weight shift and both feet.
     */
    public static double[][] humanoidGunPose(double[][] pose, double[] aim, boolean leftMain,
                                           boolean pistol, double elevation) {
        double[][] result = pose.clone();
        double[] forward = M.rot(rotation(pose[HIPS]), new double[]{0, -1, 0});
        double yaw = Math.atan2(forward[0], -forward[1]);
        double[] local = M.rot(qz(-yaw), M.norm(aim));
        // As a target passes directly behind, return towards centre instead of jumping
        // between opposite yaw limits at the atan2 seam.
        double turn = Math.atan2(local[0], Math.max(.70, -local[1]));
        double pitch = M.clamp(Math.atan2(local[2], Math.hypot(local[0], local[1])), -.55, .55);
        double side = leftMain ? 1 : -1;
        // A rifle brings the support shoulder forward. Limit the turn towards the stock
        // as a unit so the rear shoulder never overtakes the support shoulder.
        if (!pistol) turn = side * Math.min(side * turn, .57);
        double[] gaze = M.qMul(qz(yaw + turn), qx(-pitch));
        double twist = pistol ? M.clamp(.7 * turn + side * .08, -.68, .68) : turn + side * .60;
        double[] chest = M.qMul(qz(yaw + twist), qx(.055));

        // Rebuild connected joints from the waist, including the head pivot. Copying the
        // original head position after turning the shoulders pulls it off the neck.
        result[SPINE] = frame(position(pose[SPINE]), chest);
        for (int bone : new int[]{SPINE1, SPINE2, NECK, HEAD_B, L_ARM, R_ARM}) {
            int parent = PARENT[bone];
            double[] q = bone == HEAD_B ? gaze : chest;
            double[] offset = M.rot(q, M.sub(BIND[bone], BIND[parent]));
            result[bone] = frame(M.add(position(result[parent]), offset), q);
        }
        double[] sight = qz(yaw + turn);
        double[] outside = M.rot(sight, new double[]{side, 0, 0});
        double[] mid = M.mul(M.add(position(result[L_ARM]), position(result[R_ARM])), .5);
        double[] down = {0, 0, -.9};
        int main = leftMain ? L_ARM : R_ARM;
        int off = leftMain ? R_ARM : L_ARM;
        if (pistol) {
            double[] barrel = M.rot(M.qMul(sight, qx(-M.clamp(pitch + elevation, -.98, .72))),
                    new double[]{0, -1, 0});
            double[] grip = M.add(M.add(mid, M.mul(outside, .045)), M.mul(barrel, .41));
            grip[2] -= PISTOL_GRIP_DROP;
            double[] support = M.sub(M.add(grip, M.mul(barrel, .045)), M.mul(outside, .095));
            aimArm(result, main, grip, chest, M.add(down, M.mul(outside, .50)));
            aimArm(result, off, support, chest, M.sub(down, M.mul(outside, .35)));
        } else {
            // Pivot the stock near the shoulder. Keep a bent trigger elbow and leave
            // room for the four-pixel-wide palms on opposite sides of the receiver.
            double angle = M.clamp(pitch + elevation, -.80, .72);
            double[] barrel = M.rot(M.qMul(sight, qx(-angle)), new double[]{0, -1, 0});
            double[] trigger = M.add(M.add(mid, M.mul(outside, .15)), M.mul(barrel, RIFLE_GRIP_REACH));
            trigger[2] = mid[2] - RIFLE_GRIP_DROP + RIFLE_GRIP_LIFT * barrel[2];
            double[] foreEnd = M.sub(M.add(trigger, M.mul(barrel, .35)), M.mul(outside, .165));
            aimArm(result, main, trigger, chest, M.add(down, M.mul(outside, .85)));
            aimArm(result, off, foreEnd, chest, M.sub(down, M.mul(outside, .25)));
        }
        return result;
    }

    static double[][] injuredPose(double[][] pose, double[] severity, boolean walking) {
        double[][] result = pose;
        for (int i = 0; i < severity.length; i++) {
            double weight = severity[i];
            if (weight <= 0) continue;
            if (result == pose) result = pose.clone();
            double[] chest = rotation(pose[SPINE2]);
            if (i < 2) {
                int arm = i == 0 ? R_ARM : L_ARM;
                double[] wrist = position(pose[arm + 2]);
                double[] hanging = M.add(position(pose[arm]), M.rot(chest,
                        new double[]{i == 0 ? -.07 : .07, -.07, 0}));
                hanging[2] -= .50;
                aimArm(result, arm, M.add(wrist, M.mul(M.sub(hanging, wrist), weight)), chest,
                        M.rot(chest, new double[]{i == 0 ? -.5 : .5, 1, -.4}));
            } else if (walking) {
                int thigh = i == 2 ? R_UPLEG : L_UPLEG;
                double[] hip = position(pose[thigh]);
                double[] ankle = position(pose[thigh + 2]);
                // Shorten the injured stride and flex its knee as the foot leaves the ground.
                double lift = M.clamp(ankle[2] - hip[2] + .66, 0, .18);
                for (int axis = 0; axis < 2; axis++)
                    ankle[axis] += (hip[axis] - ankle[axis]) * .45 * weight;
                ankle[2] += (.025 + .48 * lift) * weight;
                double[] yaw = rotation(pose[HIPS]);
                aimLeg(result, thigh, thigh + 1, thigh + 2, ankle, yaw, M.rot(yaw, new double[]{0,-1,0}));
            }
        }
        return result;
    }

    private static void aimArm(double[][] pose, int shoulder, double[] wristTarget, double[] chest, double[] bendHint) {
        int forearm = shoulder + 1, hand = shoulder + 2;
        double[] socket = position(pose[shoulder]);
        double[] upperBone = M.sub(BIND[forearm], BIND[shoulder]), lowerBone = M.sub(BIND[hand], BIND[forearm]);
        double upper = M.len(upperBone), lower = M.len(lowerBone);
        double[] delta = M.sub(wristTarget, socket);
        double distance = M.len(delta);
        double reach = M.clamp(distance, Math.abs(upper - lower) + 0.01, upper + lower - 0.005);
        double[] axis = distance > 1e-6 ? M.mul(delta, 1 / distance) : M.rot(chest, new double[]{0, -1, 0});
        double[] bend = M.sub(bendHint, M.mul(axis, M.dot(bendHint, axis)));
        if (M.len(bend) < 0.01) bend = M.sub(new double[]{0, 0, -1}, M.mul(axis, -axis[2]));
        bend = M.norm(bend);
        double along = (upper * upper - lower * lower + reach * reach) / (2 * reach);
        double[] elbow = M.add(socket, M.add(M.mul(axis, along), M.mul(bend, Math.sqrt(Math.max(0, upper * upper - along * along)))));
        double[] wrist = M.add(socket, M.mul(axis, reach));
        double[] upperRot = aimDown(upperBone, M.sub(elbow, socket), chest);
        double[] lowerRot = aimDown(lowerBone, M.sub(wrist, elbow), chest);
        pose[shoulder] = frame(socket, upperRot);
        pose[forearm] = frame(elbow, lowerRot);
        pose[hand] = frame(wrist, lowerRot);
    }

    /**
     * The get-up clip (our own keyframes; Minecraft has no get-up animation): prone = face down,
     * else on the back. k in 0..1. Pitches are model-space (+ = forward for the torso = face down).
     */
    public static double[][] getUpPose(boolean prone, double k, double[] hipsXY, double groundZ, double yawNm) {
        double[][] keys = prone ? PRONE : SUPINE;
        int i = 0;
        while (i < keys.length - 2 && k > keys[i + 1][0]) i++;
        double[] a = keys[i], b = keys[i + 1];
        double u = M.smoothstep(a[0], b[0], k);
        double body = M.lerp(a[1], b[1], u), head = M.lerp(a[2], b[2], u), uarm = M.lerp(a[3], b[3], u),
                larm = M.lerp(a[4], b[4], u), thigh = M.lerp(a[5], b[5], u), shin = M.lerp(a[6], b[6], u);
        double[][] local = new double[BONES][];
        for (int j = 0; j < BONES; j++) local[j] = M.qId();
        local[HIPS] = M.qMul(qz(yawNm), qx(body));
        local[HEAD_B] = qx(head);
        local[L_ARM] = qx(uarm); local[R_ARM] = qx(uarm);
        local[L_FORE] = qx(larm); local[R_FORE] = qx(larm);
        local[L_UPLEG] = qx(thigh); local[R_UPLEG] = qx(thigh);
        local[L_LEG] = qx(shin); local[R_LEG] = qx(shin);
        double[][] f = fk(local, new double[]{0, 0, 0});
        double low = 1e9;
        for (int j = 0; j < BONES; j++) low = Math.min(low, f[j][2] - THICK[j]);
        for (int j = 0; j < BONES; j++) {
            f[j][0] += hipsXY[0];
            f[j][1] += hipsXY[1];
            f[j][2] += groundZ - low;
        }
        return f;
    }

    // t, body, head, upper arm, forearm, thigh, shin  (model pitch; + forward for limbs = backward bend for shins)
    private static final double[][] PRONE = {
            {0.00, 1.50, -0.3, -2.6, 0.0, 0.0, 0.0},     // face down, arms by the head
            {0.30, 1.30, -0.4, -1.3, -0.3, -0.2, 0.6},   // hands under the shoulders, push up
            {0.55, 0.90, -0.2, -0.9, -0.2, -1.0, 1.7},   // on hands and knees
            {0.80, 0.45, 0.0, -0.4, -0.3, -1.6, 2.0},    // crouch
            {1.00, 0.00, 0.0, 0.0, 0.0, 0.0, 0.0},       // standing (vanilla bind)
    };
    private static final double[][] SUPINE = {
            {0.00, -1.50, 0.2, 0.3, 0.0, 0.0, 0.0},      // on the back
            {0.30, -0.50, 0.3, -1.0, -0.4, -1.4, 1.2},   // sit up, reach forward
            {0.60, 0.40, 0.1, -1.2, -0.3, -1.9, 2.3},    // rock forward onto the feet
            {0.80, 0.40, 0.0, -0.6, -0.2, -1.6, 2.0},    // crouch
            {1.00, 0.00, 0.0, 0.0, 0.0, 0.0, 0.0},
    };

    /** A stair stride with planted feet and a forward knee bend. Used as an incoming NM pose. */
    static double[][] stairPose(double[] hips, float yaw, double[] left, double[] right,
                                double leading, double[][] entry, double blend) {
        double[][] local = new double[BONES][];
        for (int b = 0; b < BONES; b++) local[b] = M.qId();
        double[] yawRotation = qz(nmYaw(yaw));
        local[HIPS] = yawRotation;
        local[SPINE] = qx(0.10);
        local[SPINE1] = qx(0.05);
        double swing = M.clamp(leading, -0.6, 0.6) * 0.30;
        local[L_ARM] = qx(swing);
        local[R_ARM] = qx(-swing);
        local[L_FORE] = qx(-0.18);
        local[R_FORE] = qx(-0.18);
        if (blend < 1) {
            for (int b = SPINE; b < L_UPLEG; b++) {
                double[] previousLocal = M.qMul(M.qConj(rotation(entry[PARENT[b]])), rotation(entry[b]));
                local[b] = M.slerp(previousLocal, local[b], blend);
            }
            local[HIPS] = M.slerp(rotation(entry[HIPS]), yawRotation, blend);
        }
        double[][] pose = fk(local, hips);
        double[] forward = M.rot(yawRotation, new double[]{0, -1, 0});
        aimLeg(pose, L_UPLEG, L_LEG, L_FOOT, left, yawRotation, forward);
        aimLeg(pose, R_UPLEG, R_LEG, R_FOOT, right, yawRotation, forward);
        return pose;
    }

    private static void aimLeg(double[][] pose, int thigh, int shin, int foot,
                               double[] target, double[] yaw, double[] forward) {
        double[] socket = position(pose[thigh]);
        double[] delta = M.sub(target, socket);
        double distance = M.len(delta);
        double[] thighBone = M.sub(BIND[shin], BIND[thigh]);
        double[] shinBone = M.sub(BIND[foot], BIND[shin]);
        double upper = M.len(thighBone), lower = M.len(shinBone);
        double reach = M.clamp(distance, upper - lower + 0.01, upper + lower - 0.005);
        double[] axis = distance > 1e-6 ? M.mul(delta, 1 / distance) : new double[]{0, 0, -1};
        double[] bend = M.sub(forward, M.mul(axis, M.dot(forward, axis)));
        if (M.len(bend) < 0.01) bend = M.sub(new double[]{0, 0, 1}, M.mul(axis, axis[2]));
        bend = M.norm(bend);
        double along = (upper * upper - lower * lower + reach * reach) / (2 * reach);
        double[] knee = M.add(socket, M.add(M.mul(axis, along), M.mul(bend, Math.sqrt(upper * upper - along * along))));
        double[] ankle = M.add(socket, M.mul(axis, reach));
        pose[thigh] = frame(socket, aimDown(thighBone, M.sub(knee, socket), yaw));
        pose[shin] = frame(knee, aimDown(shinBone, M.sub(ankle, knee), yaw));
        pose[foot] = frame(ankle, yaw);
    }

    private static double[] aimDown(double[] bind, double[] movement, double[] yaw) {
        return M.qMul(M.fromTo(M.norm(M.rot(yaw, bind)), M.norm(movement)), yaw);
    }

    private static double[] position(double[] frame) { return new double[]{frame[0], frame[1], frame[2]}; }
    private static double[] rotation(double[] frame) { return new double[]{frame[3], frame[4], frame[5], frame[6]}; }

    private static double[] frame(double[] position, double[] rotation) {
        return new double[]{position[0], position[1], position[2], rotation[0], rotation[1], rotation[2], rotation[3]};
    }

    /** Blends two bone pose sets (positions lerped, rotations slerped). */
    public static double[][] blend(double[][] a, double[][] b, double t) {
        double[][] out = new double[BONES][];
        for (int j = 0; j < BONES; j++) {
            double[] q = M.slerp(new double[]{a[j][3], a[j][4], a[j][5], a[j][6]}, new double[]{b[j][3], b[j][4], b[j][5], b[j][6]}, t);
            out[j] = new double[]{M.lerp(a[j][0], b[j][0], t), M.lerp(a[j][1], b[j][1], t), M.lerp(a[j][2], b[j][2], t), q[0], q[1], q[2], q[3]};
        }
        return out;
    }

    /** The lowest corner of the rotated skin boxes controls support. A human mocap
     * skeleton has much smaller head and foot volumes than our block model. */
    static void groundPose(double[][] bones, double floor, BipedSize size) {
        double low = Double.POSITIVE_INFINITY;
        for (int p = 0; p < PARTS; p++) {
            double[] bone = bones[PART_BONE[p]], q = rotation(bone);
            double[] up = M.rot(M.qConj(q), new double[]{0, 0, 1});
            double extent = (Math.abs(up[0]) * (BOX_MAX[p][0] - BOX_MIN[p][0])
                    + Math.abs(up[1]) * (BOX_MAX[p][2] - BOX_MIN[p][2])
                    + Math.abs(up[2]) * (BOX_MAX[p][1] - BOX_MIN[p][1])) * size.part(p) / 32;
            low = Math.min(low, partCenter(p, bone, q, size)[2] - extent);
        }
        double lift = floor - low / size.body;
        for (var bone : bones) bone[2] += lift;
    }

    /** Bone world frames from nm_rig_pose's output (local rotations + hips place). */
    public static double[][] fromRigPose(float[] out) {
        double[][] local = new double[BONES][];
        for (int b = 0; b < BONES; b++) local[b] = M.qNorm(new double[]{out[b * 4], out[b * 4 + 1], out[b * 4 + 2], out[b * 4 + 3]});
        double[] hips = {out[BONES * 4], out[BONES * 4 + 1], out[BONES * 4 + 2]};
        return fk(local, hips);
    }

    /**
     * Render state (7 doubles per box, Minecraft world: t = box frame origin such that
     * world = t + R * L, then R as x y z w) from bone frames in NM space around `origin` (MC world).
     */
    public static double[] renderState(double[][] bones, double[] origin) {
        return renderState(bones, origin, BipedSize.ADULT);
    }

    public static double[] renderState(double[][] bones, double[] origin, BipedSize size) {
        double[] st = new double[PARTS * 7];
        for (int p = 0; p < PARTS; p++) {
            double[] bone = bones[PART_BONE[p]];
            double[] bq = rotation(bone);
            double[] qNm = M.qMul(bq, PART_ROT[p]);
            double partScale = size.part(p);
            double[] cNm = partCenter(p, bone, bq, size);
            double[] cMc = {cNm[0] + origin[0], cNm[2] + origin[1], -cNm[1] + origin[2]};
            double[] qMc = nmToMcRot(qNm);
            double[] t = M.sub(cMc, M.rot(qMc, M.mul(BIND_CENTER[p], partScale)));
            int o = p * 7;
            st[o] = t[0]; st[o + 1] = t[1]; st[o + 2] = t[2];
            st[o + 3] = qMc[0]; st[o + 4] = qMc[1]; st[o + 5] = qMc[2]; st[o + 6] = qMc[3];
        }
        return st;
    }

    static double[] headCenter(double[] headBone, BipedSize size) {
        return partCenter(HEAD, headBone, rotation(headBone), size);
    }

    private static double[] partCenter(int part, double[] bone, double[] rotation, BipedSize size) {
        int joint = PART_BONE[part];
        double partScale = size.part(part);
        double[] offset = M.mul(M.sub(PART_CENTER[part], BIND[joint]), partScale);
        if (part == HEAD) {
            // The bigger baby head grows from the neck, where the vanilla model pivots.
            offset = M.add(offset, M.mul(M.sub(BIND[joint], BIND[NECK]), partScale - size.body));
        }
        return M.add(M.mul(new double[]{bone[0], bone[1], bone[2]}, size.body), M.rot(rotation, offset));
    }
}
