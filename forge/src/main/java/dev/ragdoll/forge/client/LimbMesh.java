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

    private static final List<C[]>[] SKIN = buildAll(LIMBS, 0);
    private static final List<C[]>[] SLIM_SKIN = buildAll(SLIM_LIMBS, 0);
    private static final List<C[]>[] INNER_ARMOR = buildAll(LIMBS, 0.5);
    private static final List<C[]>[] OUTER_ARMOR = buildAll(LIMBS, 1);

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
                             Limb[] limbs, List<C[]>[] mesh, int first, int end, int textureHeight, float red, float green, float blue) {
        Matrix4f pm = matrices.last().pose();
        Matrix3f nm = matrices.last().normal();
        double[] t = new double[3];
        Quaternionf qf = new Quaternionf();
        Vector4f v4 = new Vector4f();
        Vector3f n3 = new Vector3f();
        for (int n = first; n < end; n++) {
            Limb l = limbs[n];
            pose.lerpPart(l.upper, tickDelta, t, qf);
            double[] tU = t.clone(), qU = {qf.x, qf.y, qf.z, qf.w};
            pose.lerpPart(l.lower, tickDelta, t, qf);
            double[] tL = t.clone(), qL = {qf.x, qf.y, qf.z, qf.w};
            double scale = pose.size().body;
            double[] jL = toL(l.joint[0], l.joint[1], l.joint[2], scale);
            double[] jU = M.add(tU, M.rot(qU, jL)), jLo = M.add(tL, M.rot(qL, jL));
            Skin skin = new Skin(tU, qU, tL, qL, jL, jU, jLo, l.joint[1], ex, ey, ez, scale);
            for (C[] q : mesh[n]) {
                double[][] p = new double[4][];
                for (int i = 0; i < 4; i++) p[i] = skin.apply(q[i].x, q[i].y, q[i].z);
                // Outward winding also gives the end caps a stable normal, even when their center is on the limb axis.
                double[] nrm = M.norm(M.cross(M.sub(p[2], p[0]), M.sub(p[3], p[1])));
                n3.set((float) nrm[0], (float) nrm[1], (float) nrm[2]).mul(nm);
                for (int i = 0; i < 4; i++) {
                    v4.set((float) p[i][0], (float) p[i][1], (float) p[i][2], 1f).mul(pm);
                    vc.vertex(v4.x, v4.y, v4.z, red, green, blue, 1f, (float) (q[i].u / 64), (float) (q[i].v / textureHeight),
                            overlay, light, n3.x, n3.y, n3.z);
                }
            }
        }
    }

    /** Test hook: where model point (px) of limb `n` lands for a pose (world). */
    static double[] skinPoint(PoseSource pose, int n, double mx, double my, double mz) {
        return decalSkin(pose, n).apply(mx, my, mz);
    }

    static Skin decalSkin(PoseSource pose, int n) {
        Limb l = LIMBS[n];
        double[] t = new double[3];
        Quaternionf qf = new Quaternionf();
        pose.lerpPart(l.upper, 0, t, qf);
        double[] tU = t.clone(), qU = {qf.x, qf.y, qf.z, qf.w};
        pose.lerpPart(l.lower, 0, t, qf);
        double[] tL = t.clone(), qL = {qf.x, qf.y, qf.z, qf.w};
        double scale = pose.size().body;
        double[] jL = toL(l.joint[0], l.joint[1], l.joint[2], scale);
        return new Skin(tU, qU, tL, qL, jL, M.add(tU, M.rot(qU, jL)), M.add(tL, M.rot(qL, jL)),
                l.joint[1], 0, 0, 0, scale);
    }

    private static double[] toL(double mx, double my, double mz, double scale) {
        return new double[]{-mx * scale / 16, -my * scale / 16, mz * scale / 16};
    }

    /** Linear-in-rotation skinning about the joint: rings near it take a blend of both segments' turn. */
    record Skin(double[] tU, double[] qU, double[] tL, double[] qL, double[] jL, double[] jU, double[] jLo,
                         double jy, double ex, double ey, double ez, double scale) {
        double[] apply(double mx, double my, double mz) {
            double[] l = toL(mx, my, mz, scale);
            double w = M.smoothstep(jy - BEND, jy + BEND, my);
            double[] w0;
            if (w <= 0) w0 = M.add(tU, M.rot(qU, l));
            else if (w >= 1) w0 = M.add(tL, M.rot(qL, l));
            else {
                double[] q = M.slerp(qU, qL, w);
                double[] j = M.lerp(jU, jLo, w);
                w0 = M.add(j, M.rot(q, M.sub(l, jL)));
            }
            return new double[]{w0[0] - ex, w0[1] - ey, w0[2] - ez};
        }
    }
    private static Limb[] piglinLimbs() {
        Limb[] limbs=LIMBS.clone();
        for(int n=0;n<limbs.length;n++) {
            Limb l=limbs[n];
            if(n==1 || n==3)limbs[n]=new Limb(l.upper,l.lower,l.pivot,l.rel,n==1?32:16,48,false,l.joint,l.w);
        }
        return limbs;
    }
    private static final Limb[] PIGLIN_LIMBS=piglinLimbs();
    private static final List<C[]>[] PIGLIN_SKIN=buildAll(PIGLIN_LIMBS,0);
    public static void drawPiglin(PoseSource pose,float delta,double x,double y,double z,PoseStack matrices,VertexConsumer vc,int light,int overlay) {
        draw(pose,delta,x,y,z,matrices,vc,light,overlay,PIGLIN_LIMBS,PIGLIN_SKIN,0,4,64,1,1,1);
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
    private static final Limb[] OUTER_LIMBS=outerLimbs(LIMBS,false),PIGLIN_OUTER_LIMBS=outerLimbs(PIGLIN_LIMBS,true);
    private static final List<C[]>[] OUTER_SKIN=buildAll(OUTER_LIMBS,.25),PIGLIN_OUTER_SKIN=buildAll(PIGLIN_OUTER_LIMBS,.25);
    public static void drawOuter(PoseSource pose,float delta,double x,double y,double z,PoseStack matrices,VertexConsumer vc,int light,int overlay,boolean piglin) {
        draw(pose,delta,x,y,z,matrices,vc,light,overlay,piglin?PIGLIN_OUTER_LIMBS:OUTER_LIMBS,piglin?PIGLIN_OUTER_SKIN:OUTER_SKIN,0,4,64,1,1,1);
    }

}
