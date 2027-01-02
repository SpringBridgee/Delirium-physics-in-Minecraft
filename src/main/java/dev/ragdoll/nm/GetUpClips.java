package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import dev.ragdoll.physics.BipedSize;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bundled CMU motion capture or optional local clips. Both use world rotations on the
 * Minecraft rig with the standing frame facing -Y. See tools/convert-getup.py.
 */
public final class GetUpClips {
    public static final int FRONT = 0, BACK = 1;

    /** Our bone -> GTA bone name. */
    private static final String[] SOURCE = {
            "Char_Pelvis", "Char_Spine", "Char_Spine1", "Char_Spine3", "Char_Neck", "Char_Head",
            "Char_L_UpperArm", "Char_L_Forearm", "Char_L_Hand", "Char_R_UpperArm", "Char_R_Forearm", "Char_R_Hand",
            "Char_L_Thigh", "Char_L_Calf", "Char_L_Foot", "Char_R_Thigh", "Char_R_Calf", "Char_R_Foot"};

    /** Per clip: duration and frames [frame][bone] = {px,py,pz,qx,qy,qz,qw} (rig bone world frames, clip space). */
    public final double[] duration;
    public final double[][][][] frames;
    private final int[] takes;

    private GetUpClips(int count) {
        duration = new double[count];
        frames = new double[count][][][];
        takes = new int[count];
    }

    public boolean captured() { return takes[0] != 0; }
    public String description() { return captured() ? "CMU 140 (six takes)" : "local clips"; }
    String name(int clip) {
        return captured() ? "CMU 140_0" + takes[clip] : clip == FRONT ? "gta get_up" : "gta get_up_back";
    }

    /** Fixed-width, big-endian file. Missing data in a source-only run falls back to McRig. */
    static GetUpClips bundled() {
        var stream = GetUpClips.class.getResourceAsStream("/data/activeragdoll/motion/getup.cmu");
        if (stream == null) return null;
        try (var in = new DataInputStream(new java.io.BufferedInputStream(stream))) {
            if (in.readInt() != 0x434d5531 || in.readUnsignedByte() != 6) return null;
            int samples = in.readUnsignedByte();
            if (samples < 2) return null;
            var clips = new GetUpClips(6);
            for (int i = 0; i < clips.frames.length; i++) {
                clips.takes[i] = in.readUnsignedByte();
                clips.duration[i] = NmBody.GETUP_TIME;
                var frames = clips.frames[i] = new double[samples][][];
                for (int j = 0; j < samples; j++) {
                    var hips = new double[]{in.readShort() / 1e4, in.readShort() / 1e4, in.readShort() / 1e4};
                    var rot = new double[McRig.BONES][];
                    for (int b = 0; b < rot.length; b++) {
                        rot[b] = M.qNorm(new double[]{in.readShort(), in.readShort(), in.readShort(), in.readShort()});
                    }
                    frames[j] = fkWorld(rot, hips);
                    McRig.groundPose(frames[j], 0, BipedSize.ADULT);
                }
            }
            return in.read() == -1 ? clips : null;
        } catch (IOException e) {
            return null;
        }
    }

    public static GetUpClips load(Path file) {
        if (!Files.exists(file)) return null;
        try {
            return new GetUpClips(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private GetUpClips(List<String> lines) {
        this(2);
        int n = Integer.parseInt(lines.get(0).split(" ")[1]);
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < n; i++) index.put(lines.get(1 + i).split(" ")[0], i);
        int[] src = new int[McRig.BONES];
        for (int b = 0; b < McRig.BONES; b++) {
            Integer g = index.get(SOURCE[b]);
            if (g == null) throw new IllegalStateException("no bone " + SOURCE[b]);
            src[b] = g;
        }
        int at = 1 + n;
        for (int c = 0; c < 2; c++) {
            String[] h = lines.get(at++).split(" ");
            duration[c] = Double.parseDouble(h[2]);
            int count = Integer.parseInt(h[3]);
            double[][][] raw = new double[count][][];
            for (int k = 0; k < count; k++) {
                String[] v = lines.get(at++).trim().split(" ");
                raw[k] = new double[n][7];
                for (int i = 0; i < n; i++) for (int j = 0; j < 7; j++) raw[k][i][j] = Double.parseDouble(v[i * 7 + j]);
            }
            frames[c] = retarget(raw, src);
        }
    }

    private static double[] q(double[] f) { return new double[]{f[3], f[4], f[5], f[6]}; }
    private static double[] p(double[] f) { return new double[]{f[0], f[1], f[2]}; }

    private static double[][][] retarget(double[][][] raw, int[] src) {
        double[][] end = raw[raw.length - 1];
        // turn the clip so the standing end frame faces -Y with its left side on +X (our bind)
        double[] left = M.sub(p(end[src[McRig.L_UPLEG]]), p(end[src[McRig.R_UPLEG]]));
        double yawLeft = Math.atan2(left[1], left[0]);
        double[] align = {0, 0, Math.sin(-yawLeft / 2), Math.cos(-yawLeft / 2)};
        double[] pelvisEnd = M.rot(align, p(end[src[McRig.HIPS]]));
        // GTA's origin is at the pelvis: the ground is under the standing end frame's ankles
        double ankle = Math.min(end[src[McRig.L_FOOT]][2], end[src[McRig.R_FOOT]][2]);
        double ourAnkle = McRig.BIND[McRig.L_FOOT][2];
        double scale = (McRig.BIND[McRig.HIPS][2] - ourAnkle) / Math.max(0.3, pelvisEnd[2] - ankle);
        // pelvis path relative to the end frame's pelvis (horizontally) and the ankles' height
        double[] base = {pelvisEnd[0], pelvisEnd[1], ankle - ourAnkle / scale};
        double[][][] out = new double[raw.length][McRig.BONES][];
        double[][] endInv = new double[McRig.BONES][];
        for (int b = 0; b < McRig.BONES; b++) endInv[b] = M.qConj(M.qMul(align, q(end[src[b]])));
        for (int k = 0; k < raw.length; k++) {
            double[][] rot = new double[McRig.BONES][];
            for (int b = 0; b < McRig.BONES; b++) rot[b] = M.qNorm(M.qMul(M.qMul(align, q(raw[k][src[b]])), endInv[b]));
            double[] pelvis = M.mul(M.sub(M.rot(align, p(raw[k][src[McRig.HIPS]])), base), scale);
            out[k] = fkWorld(rot, pelvis);
            // our limbs are shaped differently from GTA's man: keep every frame out of the floor
            double low = 0;
            for (int b = 0; b < McRig.BONES; b++) low = Math.min(low, out[k][b][2] - McRig.THICK[b]);
            if (low < 0) for (int b = 0; b < McRig.BONES; b++) out[k][b][2] -= low;
        }
        return out;
    }

    /** Bone frames from world rotations and the hips place (positions by our bone offsets). */
    static double[][] fkWorld(double[][] rot, double[] hips) {
        double[][] out = new double[McRig.BONES][];
        double[][] pos = new double[McRig.BONES][];
        for (int b = 0; b < McRig.BONES; b++) {
            int par = McRig.PARENT[b];
            pos[b] = par < 0 ? hips.clone() : M.add(pos[par], M.rot(rot[par], M.sub(McRig.BIND[b], McRig.BIND[par])));
            out[b] = new double[]{pos[b][0], pos[b][1], pos[b][2], rot[b][0], rot[b][1], rot[b][2], rot[b][3]};
        }
        return out;
    }

    /** Clip c at time t (s): bone frames in clip space. */
    public double[][] sample(int c, double t) {
        double[][][] f = frames[c];
        double x = M.clamp(t / duration[c], 0, 1) * (f.length - 1);
        int i = (int) Math.floor(x);
        if (i >= f.length - 1) return f[f.length - 1];
        return McRig.blend(f[i], f[i + 1], x - i);
    }

    /** A chosen clip placed on a lying body: turned by `yaw` about Z, moved by `move`. */
    public record Rise(int clip, double yaw, double[] turn, double[] move) {}

    private static double spineYaw(double[] frame) {
        double[] a = M.rot(q(frame), new double[]{0, 0, 1});
        return Math.atan2(a[1], a[0]);
    }

    private static double mismatch(double[] turn, double[] first, double[] actual) {
        double[] d = M.qMul(M.qMul(turn, q(first)), M.qConj(q(actual)));
        return 1 - Math.min(1, Math.abs(d[3]));
    }

    /** Match torso roll after removing yaw. Hip and limb angles distinguish the two
     * prone or supine takes when the same shoulder is supporting the body. */
    public Rise start(double[][] lay, double groundZ) {
        Rise best = null;
        double bestAngle = 1e9;
        for (int c = 0; c < frames.length; c++) {
            double[][] first = frames[c][0];
            double yaw = spineYaw(lay[McRig.SPINE2]) - spineYaw(first[McRig.SPINE2]);
            double[] turn = {0, 0, Math.sin(yaw / 2), Math.cos(yaw / 2)};
            double[] fp = M.rot(turn, p(first[McRig.HIPS]));
            double[] move = {lay[McRig.HIPS][0] - fp[0], lay[McRig.HIPS][1] - fp[1], groundZ};
            double angle = mismatch(turn, first[McRig.SPINE2], lay[McRig.SPINE2]);
            if (captured()) {
                angle += .45 * mismatch(turn, first[McRig.HIPS], lay[McRig.HIPS]);
                for (int b : new int[]{McRig.L_ARM, McRig.R_ARM, McRig.L_UPLEG, McRig.R_UPLEG})
                    angle += .055 * mismatch(turn, first[b], lay[b]);
            }
            if (angle < bestAngle) { bestAngle = angle; best = new Rise(c, yaw, turn, move); }
        }
        return best;
    }

    /** The placed clip at time t. */
    public double[][] at(Rise r, double t) { return place(sample(r.clip, t), r.turn, r.move); }

    /** Spread the correction to the approved standing spot over the weight transfer.
     * Turning the whole pose keeps the arms and legs attached even for a 180 degree turn. */
    double[][] anchored(Rise r, double t, double[] end, double yaw) {
        double k = t / duration[r.clip];
        double angle = Math.atan2(Math.sin(yaw - r.yaw), Math.cos(yaw - r.yaw));
        var pose = sample(r.clip, t);
        double[] root = p(pose[McRig.HIPS]);
        double[] hips = M.add(r.move, M.rot(r.turn, root));
        double weight = M.smoothstep(.06, .75, k);
        for (int a = 0; a < 2; a++) hips[a] += (end[a] - r.move[a]) * weight;
        var turn = McRig.qz(r.yaw + angle * M.smoothstep(.34, 1, k));
        return place(pose, turn, M.sub(hips, M.rot(turn, root)));
    }

    /** The same frames turned about Z by `turn` and moved by `move` (NM space). */
    public static double[][] place(double[][] f, double[] turn, double[] move) {
        double[][] rot = new double[McRig.BONES][];
        for (int b = 0; b < McRig.BONES; b++) rot[b] = M.qMul(turn, q(f[b]));
        double[] hips = M.add(move, M.rot(turn, p(f[McRig.HIPS])));
        return fkWorld(rot, hips);
    }
}
