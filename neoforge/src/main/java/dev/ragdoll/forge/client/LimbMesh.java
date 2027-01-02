package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.pose.M;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;

import static dev.ragdoll.physics.Skeleton.*;

/**
 * Arms and legs drawn as one bendable skinned mesh each (like Mo' Bends / bendy-lib): the vanilla
 * 4x12x4 limb box with vanilla's own UV layout, cut into thin rings around the elbow / knee. Every
 * ring turns about the joint by a smooth blend between the upper and the lower segment's rotation,
 * so a bent joint squashes on the inside and stretches on the outside, with no gap.
 */
public final class LimbMesh {
    private LimbMesh() {}

    /** Half width (model px) of the zone around the joint that bends. */
    private static final double BEND = 3.0;

    private record Limb(int upper, int lower, double[] pivot, double[] rel, int u, int v, boolean mirror, double[] joint, double w) {}

    private static final Limb[] LIMBS = {
            new Limb(R_UARM, R_LARM, new double[]{-5, 2, 0}, new double[]{-3, -2, -2}, 40, 16, false, new double[]{-6, 6, 0}, 4),
            new Limb(L_UARM, L_LARM, new double[]{5, 2, 0}, new double[]{-1, -2, -2}, 40, 16, true, new double[]{6, 6, 0}, 4),
            new Limb(R_THIGH, R_SHIN, new double[]{-1.9, 12, 0}, new double[]{-2, 0, -2}, 0, 16, false, new double[]{-1.9, 18, 0}, 4),
            new Limb(L_THIGH, L_SHIN, new double[]{1.9, 12, 0}, new double[]{-2, 0, -2}, 0, 16, true, new double[]{1.9, 18, 0}, 4),
    };

    /**
     * The skeleton's 2x12x2 limbs (vanilla SkeletonModel's uv on its 64x32 skin), each on the same axis as the
     * biped limb above so it stays inside the physical arm or leg.
     */
    private static final Limb[] SLIM_LIMBS = {
            new Limb(R_UARM, R_LARM, new double[]{-5, 2, 0}, new double[]{-2, -2, -1}, 40, 16, false, new double[]{-6, 6, 0}, 2),
            new Limb(L_UARM, L_LARM, new double[]{5, 2, 0}, new double[]{0, -2, -1}, 40, 16, true, new double[]{6, 6, 0}, 2),
            new Limb(R_THIGH, R_SHIN, new double[]{-1.9, 12, 0}, new double[]{-1, 0, -1}, 0, 16, false, new double[]{-1.9, 18, 0}, 2),
            new Limb(L_THIGH, L_SHIN, new double[]{1.9, 12, 0}, new double[]{-1, 0, -1}, 0, 16, true, new double[]{1.9, 18, 0}, 2),
    };

    /** A face corner: model px position + texture uv (in texels). */
    private record C(double x, double y, double z, double u, double v) {
        C lerp(C o, double t) {
            return new C(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t, u + (o.u - u) * t, v + (o.v - v) * t);
        }
    }

    /** Vanilla ModelPart.Cuboid's six faces (corners in vanilla's order with their uv). */
    private static C[][] faces(Limb l, double dilation) {
        double sx = l.w, sy = 12, sz = l.w;
        double f = l.pivot[0] + l.rel[0], g = l.pivot[1] + l.rel[1], h = l.pivot[2] + l.rel[2];
        double i = f + sx + dilation, j = g + sy + dilation, k = h + sz + dilation;
        f -= dilation;
        g -= dilation;
        h -= dilation;
        if (l.mirror) { double t = i; i = f; f = t; }
        double[] v1 = {f, g, h}, v2 = {i, g, h}, v3 = {i, j, h}, v4 = {f, j, h}, v5 = {f, g, k}, v6 = {i, g, k}, v7 = {i, j, k}, v8 = {f, j, k};
        double u = l.u, v = l.v;
        double jU = u, kU = u + sz, lU = u + sz + sx, mU = u + sz + sx + sx, nU = u + sz + sx + sz, oU = u + sz + sx + sz + sx;
        double pV = v, qV = v + sz, rV = v + sz + sy;
        return new C[][]{
                quad(new double[][]{v6, v5, v1, v2}, kU, pV, lU, qV),   // top (model -Y)
                quad(new double[][]{v3, v4, v8, v7}, lU, qV, mU, pV),   // bottom (hand / sole)
                quad(new double[][]{v1, v5, v8, v4}, jU, qV, kU, rV),   // sides from here: corners 0,1 at the top, 3,2 below them
                quad(new double[][]{v2, v1, v4, v3}, kU, qV, lU, rV),
                quad(new double[][]{v6, v2, v3, v7}, lU, qV, nU, rV),
                quad(new double[][]{v5, v6, v7, v8}, nU, qV, oU, rV),
        };
    }

    private static C[] quad(double[][] p, double u1, double v1, double u2, double v2) {
        return new C[]{
                new C(p[0][0], p[0][1], p[0][2], u2, v1), new C(p[1][0], p[1][1], p[1][2], u1, v1),
                new C(p[2][0], p[2][1], p[2][2], u1, v2), new C(p[3][0], p[3][1], p[3][2], u2, v2)};
    }

    // The same position appears on several faces with different UVs and normals. Only share
    // the position and its transform. The consumer still sees the original ordered quad stream.
    private record Point(double x, double y, double z) {}
    private record Ring(double weight, int end) {}
    private record Mesh(Point[] points, Ring[] rings, int[] corners, float[] uv) {
        static Mesh index(List<C[]> quads, Limb limb) {
            var rows = new LinkedHashMap<Double, List<Point>>();
            for (C[] quad : quads) for (C c : quad) {
                var row = rows.computeIfAbsent(c.y, y -> new ArrayList<>());
                Point p = new Point(c.x, c.y, c.z);
                if (!row.contains(p)) row.add(p);
            }
            var positions = new LinkedHashMap<Point, Integer>();
            List<Ring> rings = new ArrayList<>();
            double joint = limb.joint[1];
            rows.forEach((y, row) -> {
                for (Point p : row) positions.put(p, positions.size());
                rings.add(new Ring(M.smoothstep(joint - BEND, joint + BEND, y), positions.size()));
            });
            int[] indices = new int[quads.size() * 4];
            float[] uv = new float[indices.length * 2];
            int i = 0;
            for (C[] quad : quads) for (C c : quad) {
                indices[i] = positions.get(new Point(c.x, c.y, c.z));
                uv[2 * i] = (float) (c.u / 64);
                uv[2 * i + 1] = (float) c.v;
                i++;
            }
            return new Mesh(positions.keySet().toArray(Point[]::new), rings.toArray(Ring[]::new), indices, uv);
        }
    }

    private static Mesh[] meshes(Limb[] limbs, double padding) {
        List<C[]>[] quads = buildAll(limbs, padding);
        Mesh[] result = new Mesh[limbs.length];
        for (int n = 0; n < limbs.length; n++) result[n] = Mesh.index(quads[n], limbs[n]);
        return result;
    }

    // Reuse only the rotation for an identical pair of joint quaternions and the exact same
    // bend weight. Skin, clothing and armor can share it even if their vertex coordinates differ.
    private static final class Rotations {
        double[] upper, lower;
        double[][] values = new double[0][];
        double[] weights = new double[0];

        void bind(Skin skin, int count) {
            if (values.length < count) {
                weights = new double[count];
                values = new double[count][];
            }
            if (!Arrays.equals(upper, skin.qU) || !Arrays.equals(lower, skin.qL)) {
                upper = skin.qU;
                lower = skin.qL;
                Arrays.fill(values, null);
            }
        }

        double[] at(int row, double weight) {
            if (weight <= 0) return upper;
            if (weight >= 1) return lower;
            if (values[row] == null || weights[row] != weight) {
                values[row] = M.slerp(upper, lower, weight);
                weights[row] = weight;
            }
            return values[row];
        }
    }

    // Scratch never holds an entity, pose, matrix or consumer between calls. Recompute every
    // position for each draw, including shadow passes and repeated draws within the same tick.
    private static final ThreadLocal<Workspace> WORK = ThreadLocal.withInitial(Workspace::new);

    private static final class Workspace {
        boolean drawing;
        final Rotations[] rotations = {new Rotations(), new Rotations(), new Rotations(), new Rotations()};
        final double[] joint = new double[3];
        double[][] local = new double[0][];
        Vector4f[] projected = new Vector4f[0];
        final Vector3f normal = new Vector3f();

        void transform(int limb, Mesh mesh, Skin skin, Matrix4f matrix) {
            if (local.length < mesh.points.length) {
                local = new double[mesh.points.length][3];
                projected = new Vector4f[local.length];
                for (int i = 0; i < projected.length; i++) projected[i] = new Vector4f();
            }
            Rotations turns = rotations[limb];
            turns.bind(skin, mesh.rings.length);
            int i = 0;
            for (int row = 0; row < mesh.rings.length; row++) {
                Ring ring = mesh.rings[row];
                double w = ring.weight;
                boolean bend = w > 0 && w < 1;
                double[] rotation = turns.at(row, w);
                double[] origin = w <= 0 ? skin.tU : skin.tL;
                if (bend) {
                    for (int k = 0; k < 3; k++) joint[k] = skin.jU[k] + (skin.jLo[k] - skin.jU[k]) * w;
                    origin = joint;
                }
                for (; i < ring.end; i++) {
                    Point point = mesh.points[i];
                    double[] p = local[i];
                    skin.place(p, point.x, point.y, point.z, rotation, origin, bend);
                    projected[i].set((float) p[0], (float) p[1], (float) p[2], 1f).mul(matrix);
                }
            }
        }

        void emit(Mesh mesh, Matrix3f normals, VertexConsumer vc, int textureHeight, int light, int overlay,
                  float red, float green, float blue) {
            int[] corners = mesh.corners;
            for (int i = 0; i < corners.length; i += 4) {
                // Preserve the original double-precision diagonal cross, including on mirrored caps.
                double[] a = M.sub(local[corners[i + 2]], local[corners[i]]);
                double[] b = M.sub(local[corners[i + 3]], local[corners[i + 1]]);
                double[] n = M.norm(M.cross(a, b));
                normal.set((float) n[0], (float) n[1], (float) n[2]).mul(normals);
                for (int j = i; j < i + 4; j++) {
                    Vector4f v = projected[corners[j]];
                    vc.addVertex(v.x, v.y, v.z, net.minecraft.util.FastColor.ARGB32.colorFromFloat(1f, red, green, blue), mesh.uv[j * 2], mesh.uv[j * 2 + 1] / textureHeight,
                            overlay, light, normal.x, normal.y, normal.z);
                }
            }
        }
    }

    private static final Mesh[] SKIN = meshes(LIMBS, 0);
    private static final Mesh[] SLIM_SKIN = meshes(SLIM_LIMBS, 0);
    private static final Mesh[] INNER_ARMOR = meshes(LIMBS, 0.5);
    private static final Mesh[] OUTER_ARMOR = meshes(LIMBS, 1);
    // Cow legs use the same 4x12x4 box and UV origin as the wide humanoid leg, on a 64x32 skin.
    private static final List<C[]> COW_LEG = buildAll(new Limb[]{new Limb(0, 0, new double[3],
            new double[]{-2, 0, -2}, 0, 16, false, new double[]{0, 6, 0}, 4)}, 0)[0];

    public static void drawCow(float[] angles, PoseStack stack, VertexConsumer vc, int light, int overlay,
                               float red, float green, float blue, float alpha) {
        for (int leg = 0; leg < 4; leg++) {
            int i = 2 + leg * 3;
            double upper = angles[i], lower = angles[i + 1];
            stack.pushPose();
            stack.translate((leg % 2 == 0 ? -4 : 4) / 16f, .75, (leg < 2 ? 7 : -6) / 16f);
            stack.mulPose(new Quaternionf().rotationZ(angles[i + 2]));
            Matrix4f transform = stack.last().pose();
            Matrix3f normals = stack.last().normal();
            float kneeY = (float) (6 * Math.cos(upper)), kneeZ = (float) (6 * Math.sin(upper));
            Vector3f[] points = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
            Vector3f normal = new Vector3f(), diagonal = new Vector3f(), position = new Vector3f();
            for (C[] face : COW_LEG) {
                for (int j = 0; j < 4; j++) {
                    C c = face[j];
                    double angle = upper + (lower - upper) * M.smoothstep(6 - BEND, 6 + BEND, c.y);
                    double cos = Math.cos(angle), sin = Math.sin(angle);
                    points[j].set((float) c.x, (float) (kneeY + (c.y - 6) * cos - c.z * sin),
                            (float) (kneeZ + (c.y - 6) * sin + c.z * cos)).mul(1f / 16);
                }
                points[2].sub(points[0], normal).cross(points[3].sub(points[1], diagonal));
                if (normal.lengthSquared() < 1e-12f) continue;
                normal.normalize().mul(normals);
                for (int j = 0; j < 4; j++) {
                    transform.transformPosition(points[j], position);
                    vc.addVertex(position.x, position.y, position.z, net.minecraft.util.FastColor.ARGB32.colorFromFloat(alpha, red, green, blue),
                            (float) face[j].u / 64, (float) face[j].v / 32, overlay, light, normal.x, normal.y, normal.z);
                }
            }
            stack.popPose();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<C[]>[] buildAll(Limb[] limbs, double dilation) {
        List<C[]>[] out = new List[limbs.length];
        for (int n = 0; n < limbs.length; n++) {
            Limb l = limbs[n];
            // Vanilla's armor model narrows the leg shells slightly where the leggings meet.
            double padding = n >= 2 && dilation > 0 ? dilation - 0.1 : dilation;
            C[][] f = faces(l, padding);
            List<C[]> quads = new ArrayList<>();
            quads.add(f[0]);
            quads.add(f[1]);
            double first = l.pivot[1] + l.rel[1];
            double g = first - padding, j = first + 12 + padding, jy = l.joint[1];
            List<Double> ys = new ArrayList<>();
            ys.add(g);
            for (double y = jy - BEND; y <= jy + BEND + 1e-9; y += 0.75) if (y > g + 1e-6 && y < j - 1e-6) ys.add(y);
            ys.add(j);
            for (int s = 2; s < 6; s++) {
                C a = f[s][0], b = f[s][1], c = f[s][2], d = f[s][3];   // a-d and b-c run down the limb
                for (int r = 0; r + 1 < ys.size(); r++) {
                    double t0 = (ys.get(r) - g) / (j - g), t1 = (ys.get(r + 1) - g) / (j - g);
                    quads.add(new C[]{a.lerp(d, t0), b.lerp(c, t0), b.lerp(c, t1), a.lerp(d, t1)});
                }
            }
            // Mirroring swaps the X coordinates and reverses the winding. Restore it after slicing the faces.
            if (l.mirror) quads.replaceAll(q -> new C[]{q[3], q[2], q[1], q[0]});
            out[n] = quads;
        }
        return out;
    }

    /**
     * Draws the four limbs. `ex, ey, ez`: the world point the matrix stack is at (the entity's
     * interpolated position).
     */
    public static void draw(PoseSource pose, float tickDelta, double ex, double ey, double ez,
                            PoseStack matrices, VertexConsumer vc, int light, int overlay) {
        draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, false);
    }

    /** `slim`: the skeleton's 2 px limbs on its 64x32 skin. */
    public static void draw(PoseSource pose, float tickDelta, double ex, double ey, double ez,
                            PoseStack matrices, VertexConsumer vc, int light, int overlay, boolean slim) {
        draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, slim ? SLIM_LIMBS : LIMBS, slim ? SLIM_SKIN : SKIN,
                0, LIMBS.length, slim ? 32 : 64, 1, 1, 1);
    }

    static void drawArmor(PoseSource pose, float tickDelta, double ex, double ey, double ez,
                          PoseStack matrices, VertexConsumer vc, int light, int overlay,
                          boolean arms, boolean inner, float red, float green, float blue) {
        int first = arms ? 0 : 2;
        draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay,
                LIMBS, inner ? INNER_ARMOR : OUTER_ARMOR, first, first + 2, 32, red, green, blue);
    }

    private static void draw(PoseSource pose, float tickDelta, double ex, double ey, double ez,
                             PoseStack matrices, VertexConsumer vc, int light, int overlay,
                             Limb[] limbs, Mesh[] mesh, int first, int end, int textureHeight, float red, float green, float blue) {
        Matrix4f pm = matrices.last().pose();
        Matrix3f nm = matrices.last().normal();
        double[] t = new double[3];
        Quaternionf qf = new Quaternionf();
        Workspace work = WORK.get();
        if (work.drawing) work = new Workspace(); // A wrapping consumer can start a nested draw.
        work.drawing = true;
        try {
            for (int n = first; n < end; n++) {
                Limb l = limbs[n];
                pose.lerpPart(l.upper, tickDelta, t, qf);
                double[] tU = t.clone(), qU = {qf.x, qf.y, qf.z, qf.w};
                pose.lerpPart(l.lower, tickDelta, t, qf);
                double[] tL = t.clone(), qL = {qf.x, qf.y, qf.z, qf.w};
                Skin skin = bind(l, tU, qU, tL, qL, pose.size().body, ex, ey, ez);
                work.transform(n, mesh[n], skin, pm);
                work.emit(mesh[n], nm, vc, textureHeight, light, overlay, red, green, blue);
            }
        } finally {
            work.drawing = false;
        }
    }

    /** Test hook: where model point (px) of limb `n` lands for a pose (world). */
    static double[] skinPoint(PoseSource pose, int n, double mx, double my, double mz) {
        return new DecalPose(pose, 0).skin(n).apply(mx, my, mz);
    }

    private static Skin bind(Limb limb, double[] tU, double[] qU, double[] tL, double[] qL,
                             double scale, double ex, double ey, double ez) {
        double[] joint = limb.joint;
        double[] jL = toL(joint[0], joint[1], joint[2], scale);
        return new Skin(tU, qU, tL, qL, jL, M.add(tU, M.rot(qU, jL)), M.add(tL, M.rot(qL, jL)),
                joint[1], ex, ey, ez, scale);
    }

    /** One entity, one render pass. The pose can change even between two draws in the same tick. */
    static final class DecalPose {
        private final PoseSource source;
        private final float delta;
        private final Transform[] parts = new Transform[PARTS];
        private final Skin[] skins = new Skin[LIMBS.length];

        record Transform(double[] position, Quaternionf rotation) {
            private double[] components() {
                return new double[]{rotation.x, rotation.y, rotation.z, rotation.w};
            }
        }

        DecalPose(PoseSource source, float delta) {
            this.source = source;
            this.delta = delta;
        }

        float scale(int part) { return (float) source.size().part(part) / 16; }

        Transform part(int index) {
            if (parts[index] == null) {
                var transform = new Transform(new double[3], new Quaternionf());
                source.lerpPart(index, delta, transform.position, transform.rotation);
                parts[index] = transform;
            }
            return parts[index];
        }

        Skin skin(int index) {
            if (skins[index] == null) {
                Limb limb = LIMBS[index];
                Transform upper = part(limb.upper), lower = part(limb.lower);
                skins[index] = bind(limb, upper.position, upper.components(), lower.position, lower.components(),
                        source.size().body, 0, 0, 0);
            }
            return skins[index];
        }
    }

    private static double[] toL(double mx, double my, double mz, double scale) {
        return new double[]{-mx * scale / 16, -my * scale / 16, mz * scale / 16};
    }

    /** Linear-in-rotation skinning about the joint: rings near it take a blend of both segments' turn. */
    record Skin(double[] tU, double[] qU, double[] tL, double[] qL, double[] jL, double[] jU, double[] jLo,
                         double jy, double ex, double ey, double ez, double scale) {
        double[] apply(double mx, double my, double mz) {
            double w = M.smoothstep(jy - BEND, jy + BEND, my);
            double[] p = new double[3];
            if (w <= 0) place(p, mx, my, mz, qU, tU, false);
            else if (w >= 1) place(p, mx, my, mz, qL, tL, false);
            else place(p, mx, my, mz, M.slerp(qU, qL, w), M.lerp(jU, jLo, w), true);
            return p;
        }

        private void place(double[] p, double mx, double my, double mz, double[] q, double[] origin, boolean bend) {
            p[0] = -mx * scale / 16;
            p[1] = -my * scale / 16;
            p[2] = mz * scale / 16;
            if (bend) {
                p[0] -= jL[0];
                p[1] -= jL[1];
                p[2] -= jL[2];
            }
            double[] r = M.rot(q, p);
            p[0] = origin[0] + r[0] - ex;
            p[1] = origin[1] + r[1] - ey;
            p[2] = origin[2] + r[2] - ez;
        }
    }
    private static Limb[] asymmetricLimbs() {
        Limb[] limbs=LIMBS.clone();
        for(int n=0;n<limbs.length;n++) {
            Limb l=limbs[n];
            if(n==1 || n==3)limbs[n]=new Limb(l.upper,l.lower,l.pivot,l.rel,n==1?32:16,48,false,l.joint,l.w);
        }
        return limbs;
    }
    private static final Limb[] ASYMMETRIC_LIMBS=asymmetricLimbs();
    private static final Mesh[] ASYMMETRIC_SKIN=meshes(ASYMMETRIC_LIMBS,0);
    static void drawAsymmetric(PoseSource pose,float delta,double x,double y,double z,PoseStack matrices,VertexConsumer vc,int light,int overlay) {
        draw(pose,delta,x,y,z,matrices,vc,light,overlay,ASYMMETRIC_LIMBS,ASYMMETRIC_SKIN,0,4,64,1,1,1);
    }

    private static Limb[] illagerLimbs() {
        Limb[] limbs = LIMBS.clone();
        for (int n = 0; n < limbs.length; n++) {
            Limb l = limbs[n];
            // Retain the rig's sockets while sampling the vanilla illager's arm and leg UVs.
            limbs[n] = new Limb(l.upper, l.lower, l.pivot, l.rel, l.u, n < 2 ? 46 : 22, l.mirror, l.joint, l.w);
        }
        return limbs;
    }

    private static final Limb[] ILLAGER_LIMBS = illagerLimbs();
    private static final Mesh[] ILLAGER_SKIN = meshes(ILLAGER_LIMBS, 0);
    private static final Mesh[] DROWNED_CLOTHING = meshes(ASYMMETRIC_LIMBS, .25);
    private static final Mesh[] STRAY_CLOTHING = meshes(LIMBS, .25);

    static void drawIllager(PoseSource pose, float delta, double x, double y, double z,
                            PoseStack matrices, VertexConsumer vc, int light, int overlay) {
        draw(pose, delta, x, y, z, matrices, vc, light, overlay, ILLAGER_LIMBS, ILLAGER_SKIN, 0, 4, 64, 1, 1, 1);
    }

    static void drawClothing(PoseSource pose, float delta, double x, double y, double z,
                             PoseStack matrices, VertexConsumer vc, int light, int overlay, boolean drowned) {
        draw(pose, delta, x, y, z, matrices, vc, light, overlay,
                drowned ? ASYMMETRIC_LIMBS : LIMBS, drowned ? DROWNED_CLOTHING : STRAY_CLOTHING, 0, 4, drowned ? 64 : 32, 1, 1, 1);
    }

    private static Limb[] outerLimbs(Limb[] base,boolean piglin) {
        Limb[] limbs=base.clone();
        for(int n=0;n<limbs.length;n++) {
            Limb l=limbs[n];
            int u=n==1?(piglin?48:40):n==3?(piglin?0:0):l.u;
            int v=(piglin && (n==1||n==3))?48:32;
            limbs[n]=new Limb(l.upper,l.lower,l.pivot,l.rel,u,v,l.mirror,l.joint,l.w);
        }
        return limbs;
    }
    private static final Limb[] OUTER_LIMBS=outerLimbs(LIMBS,false),PIGLIN_OUTER_LIMBS=outerLimbs(ASYMMETRIC_LIMBS,true);
    private static final Mesh[] OUTER_SKIN=meshes(OUTER_LIMBS,.25),PIGLIN_OUTER_SKIN=meshes(PIGLIN_OUTER_LIMBS,.25);
    public static void drawOuter(PoseSource pose,float delta,double x,double y,double z,PoseStack matrices,VertexConsumer vc,int light,int overlay,boolean piglin) {
        draw(pose,delta,x,y,z,matrices,vc,light,overlay,piglin?PIGLIN_OUTER_LIMBS:OUTER_LIMBS,piglin?PIGLIN_OUTER_SKIN:OUTER_SKIN,0,4,64,1,1,1);
    }

}
