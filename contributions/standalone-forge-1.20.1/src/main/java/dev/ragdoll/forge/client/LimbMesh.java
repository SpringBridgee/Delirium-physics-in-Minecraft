package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.pose.M;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class LimbMesh {
   private static final double BEND = 4.5;
   private static final LimbMesh.Limb[] LIMBS = new LimbMesh.Limb[]{
      new LimbMesh.Limb(2, 3, new double[]{-5.0, 2.0, 0.0}, new double[]{-3.0, -2.0, -2.0}, 40, 16, false, new double[]{-6.0, 6.0, 0.0}),
      new LimbMesh.Limb(4, 5, new double[]{5.0, 2.0, 0.0}, new double[]{-1.0, -2.0, -2.0}, 40, 16, true, new double[]{6.0, 6.0, 0.0}),
      new LimbMesh.Limb(6, 7, new double[]{-1.9, 12.0, 0.0}, new double[]{-2.0, 0.0, -2.0}, 0, 16, false, new double[]{-1.9, 18.0, 0.0}),
      new LimbMesh.Limb(8, 9, new double[]{1.9, 12.0, 0.0}, new double[]{-2.0, 0.0, -2.0}, 0, 16, true, new double[]{1.9, 18.0, 0.0})
   };
   private static final List<LimbMesh.C[]>[] SKELETON = buildAll(0.0, 0.0, true);
   private static final List<LimbMesh.C[]>[] PIGLIN = buildAll(0.0, 0.0, false, true);
   private static final List<LimbMesh.C[]>[] PIGLIN_OUTER = buildAll(0.25, 16.0, false, true);
   private static final List<LimbMesh.C[]>[] SKIN = buildAll(0.0);
   private static final List<LimbMesh.C[]>[] SKIN_OUTER = buildAll(0.25, 16.0);
   private static final List<LimbMesh.C[]>[] INNER_ARMOR = buildAll(0.5);
   private static final List<LimbMesh.C[]>[] OUTER_ARMOR = buildAll(1.0);

   private LimbMesh() {
   }

   private static LimbMesh.C[][] faces(LimbMesh.Limb l, double dilation, double textureVOffset, boolean skeleton) {
      double sx = skeleton ? 2.0 : 4.0;
      double sy = 12.0;
      double sz = sx;
      double f = l.pivot[0] + l.rel[0] + (skeleton ? 1.0 : 0.0);
      double g = l.pivot[1] + l.rel[1];
      double h = l.pivot[2] + l.rel[2] + (skeleton ? 1.0 : 0.0);
      double i = f + sx + dilation;
      double j = g + sy + dilation;
      double k = h + sz + dilation;
      f -= dilation;
      g -= dilation;
      h -= dilation;
      if (l.mirror) {
         double t = i;
         i = f;
         f = t;
      }

      double[] v1 = new double[]{f, g, h};
      double[] v2 = new double[]{i, g, h};
      double[] v3 = new double[]{i, j, h};
      double[] v4 = new double[]{f, j, h};
      double[] v5 = new double[]{f, g, k};
      double[] v6 = new double[]{i, g, k};
      double[] v7 = new double[]{i, j, k};
      double[] v8 = new double[]{f, j, k};
      double u = l.u;
      double v = l.v + textureVOffset;
      double kU = u + sz;
      double lU = u + sz + sx;
      double mU = u + sz + sx + sx;
      double nU = u + sz + sx + sz;
      double oU = u + sz + sx + sz + sx;
      double qV = v + sz;
      double rV = v + sz + sy;
      return new LimbMesh.C[][]{
         quad(new double[][]{v6, v5, v1, v2}, kU, v, lU, qV),
         quad(new double[][]{v3, v4, v8, v7}, lU, qV, mU, v),
         quad(new double[][]{v1, v5, v8, v4}, u, qV, kU, rV),
         quad(new double[][]{v2, v1, v4, v3}, kU, qV, lU, rV),
         quad(new double[][]{v6, v2, v3, v7}, lU, qV, nU, rV),
         quad(new double[][]{v5, v6, v7, v8}, nU, qV, oU, rV)
      };
   }

   private static LimbMesh.C[] quad(double[][] p, double u1, double v1, double u2, double v2) {
      return new LimbMesh.C[]{
         new LimbMesh.C(p[0][0], p[0][1], p[0][2], u2, v1),
         new LimbMesh.C(p[1][0], p[1][1], p[1][2], u1, v1),
         new LimbMesh.C(p[2][0], p[2][1], p[2][2], u1, v2),
         new LimbMesh.C(p[3][0], p[3][1], p[3][2], u2, v2)
      };
   }

   private static List<LimbMesh.C[]>[] buildAll(double dilation) {
      return buildAll(dilation, 0.0);
   }

   private static List<LimbMesh.C[]>[] buildAll(double dilation, double textureVOffset) {
      return buildAll(dilation, textureVOffset, false);
   }

   private static List<LimbMesh.C[]>[] buildAll(double dilation, double textureVOffset, boolean skeleton) {
      return buildAll(dilation, textureVOffset, skeleton, false);
   }

   private static List<LimbMesh.C[]>[] buildAll(double dilation, double textureVOffset, boolean skeleton, boolean piglin) {
      List<LimbMesh.C[]>[] out = new List[LIMBS.length];

      for (int n = 0; n < LIMBS.length; n++) {
         LimbMesh.Limb l = LIMBS[n];
         double vOffset = textureVOffset;
         if (piglin && (n == 1 || n == 3)) {
            boolean outer = textureVOffset != 0;
            l = new Limb(l.upper, l.lower, l.pivot, l.rel, n == 1 ? (outer ? 48 : 32) : (outer ? 0 : 16), 48, false, l.joint);
            vOffset = 0;
         }
         double padding = n >= 2 && dilation > 0.0 ? dilation - 0.1 : dilation;
         LimbMesh.C[][] f = faces(l, padding, vOffset, skeleton);
         List<LimbMesh.C[]> quads = new ArrayList<>();
         quads.add(f[0]);
         quads.add(f[1]);
         double first = l.pivot[1] + l.rel[1];
         double g = first - padding;
         double j = first + 12.0 + padding;
         double jy = l.joint[1];
         List<Double> ys = new ArrayList<>();
         ys.add(g);

         for (double y = jy - BEND; y <= jy + BEND + 1.0E-9; y += 0.75) {
            if (y > g + 1.0E-6 && y < j - 1.0E-6) {
               ys.add(y);
            }
         }

         ys.add(j);

         for (int s = 2; s < 6; s++) {
            LimbMesh.C a = f[s][0];
            LimbMesh.C b = f[s][1];
            LimbMesh.C c = f[s][2];
            LimbMesh.C d = f[s][3];

            for (int r = 0; r + 1 < ys.size(); r++) {
               double t0 = (ys.get(r) - g) / (j - g);
               double t1 = (ys.get(r + 1) - g) / (j - g);
               quads.add(new LimbMesh.C[]{a.lerp(d, t0), b.lerp(c, t0), b.lerp(c, t1), a.lerp(d, t1)});
            }
         }

         out[n] = quads;
      }

      return out;
   }

   public static void draw(PoseSource pose, float tickDelta, double ex, double ey, double ez, PoseStack matrices, VertexConsumer vc, int light, int overlay) {
      draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, SKIN, 0, LIMBS.length, 64, 1.0F, 1.0F, 1.0F);
   }

   public static void drawSkeleton(PoseSource pose, float tickDelta, double ex, double ey, double ez,
                                   PoseStack matrices, VertexConsumer vc, int light, int overlay) {
      draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, SKELETON, 0, LIMBS.length, 32, 1, 1, 1);
   }

   public static void drawPiglin(PoseSource pose, float tickDelta, double ex, double ey, double ez,
                                  PoseStack matrices, VertexConsumer vc, int light, int overlay) {
      draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, PIGLIN, 0, LIMBS.length, 64, 1, 1, 1);
      draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, PIGLIN_OUTER, 0, LIMBS.length, 64, 1, 1, 1);
   }

   public static void drawSkinOuter(
      PoseSource pose,
      float tickDelta,
      double ex,
      double ey,
      double ez,
      PoseStack matrices,
      VertexConsumer vc,
      int light,
      int overlay
   ) {
      draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, SKIN_OUTER, 0, LIMBS.length, 64, 1.0F, 1.0F, 1.0F);
   }

   static void drawArmor(
      PoseSource pose,
      float tickDelta,
      double ex,
      double ey,
      double ez,
      PoseStack matrices,
      VertexConsumer vc,
      int light,
      int overlay,
      boolean arms,
      boolean inner,
      float red,
      float green,
      float blue
   ) {
      int first = arms ? 0 : 2;
      draw(pose, tickDelta, ex, ey, ez, matrices, vc, light, overlay, inner ? INNER_ARMOR : OUTER_ARMOR, first, first + 2, 32, red, green, blue);
   }

   private static void draw(
      PoseSource pose,
      float tickDelta,
      double ex,
      double ey,
      double ez,
      PoseStack matrices,
      VertexConsumer vc,
      int light,
      int overlay,
      List<LimbMesh.C[]>[] mesh,
      int first,
      int end,
      int textureHeight,
      float red,
      float green,
      float blue
   ) {
      Matrix4f pm = matrices.last().pose();
      Matrix3f nm = matrices.last().normal();
      double[] t = new double[3];
      Quaternionf qf = new Quaternionf();
      Vector4f v4 = new Vector4f();
      Vector3f n3 = new Vector3f();

      for (int n = first; n < end; n++) {
         LimbMesh.Limb l = LIMBS[n];
         pose.lerpPart(l.upper, tickDelta, t, qf);
         double[] tU = (double[])t.clone();
         double[] qU = new double[]{qf.x, qf.y, qf.z, qf.w};
         pose.lerpPart(l.lower, tickDelta, t, qf);
         double[] tL = (double[])t.clone();
         double[] qL = new double[]{qf.x, qf.y, qf.z, qf.w};
         double[] jL = toL(l.joint[0], l.joint[1], l.joint[2]);
         double[] jU = M.add(tU, M.rot(qU, jL));
         double[] jLo = M.add(tL, M.rot(qL, jL));
         LimbMesh.Skin skin = new LimbMesh.Skin(tU, qU, tL, qL, jL, jU, jLo, l.joint[1], ex, ey, ez);

         for (LimbMesh.C[] q : mesh[n]) {
            double[][] p = new double[4][];

            for (int i = 0; i < 4; i++) {
               p[i] = skin.apply(q[i].x, q[i].y, q[i].z);
            }

            double cy = (q[0].y + q[1].y + q[2].y + q[3].y) / 4.0;
            double[] a = toL(q[0].x, q[0].y, q[0].z);
            double[] b = toL(q[1].x, q[1].y, q[1].z);
            double[] c = toL(q[2].x, q[2].y, q[2].z);
            double[] d = toL(q[3].x, q[3].y, q[3].z);
            double[] restNormal = M.norm(M.cross(M.sub(c, a), M.sub(d, b)));
            double[] restAxis = toL(l.pivot[0] + l.rel[0] + 2.0, cy, l.pivot[2] + l.rel[2] + 2.0);
            double[] restMid = M.mul(M.add(M.add(a, b), M.add(c, d)), 0.25);
            if (M.dot(restNormal, M.sub(restMid, restAxis)) < 0.0) {
               restNormal = M.mul(restNormal, -1.0);
            }
            double[] nrm = M.rot(skin.rotationAt(cy), restNormal);

            n3.set((float)nrm[0], (float)nrm[1], (float)nrm[2]).mul(nm);

            for (int i = 0; i < 4; i++) {
               v4.set((float)p[i][0], (float)p[i][1], (float)p[i][2], 1.0F).mul(pm);
               vc.vertex(v4.x, v4.y, v4.z, red, green, blue, 1.0F, (float)(q[i].u / 64.0), (float)(q[i].v / textureHeight), overlay, light, n3.x, n3.y, n3.z);
            }
         }
      }
   }

   static double[] skinPoint(PoseSource pose, int n, double mx, double my, double mz) {
      LimbMesh.Limb l = LIMBS[n];
      double[] t = new double[3];
      Quaternionf qf = new Quaternionf();
      pose.lerpPart(l.upper, 0.0F, t, qf);
      double[] tU = (double[])t.clone();
      double[] qU = new double[]{qf.x, qf.y, qf.z, qf.w};
      pose.lerpPart(l.lower, 0.0F, t, qf);
      double[] tL = (double[])t.clone();
      double[] qL = new double[]{qf.x, qf.y, qf.z, qf.w};
      double[] jL = toL(l.joint[0], l.joint[1], l.joint[2]);
      return new LimbMesh.Skin(tU, qU, tL, qL, jL, M.add(tU, M.rot(qU, jL)), M.add(tL, M.rot(qL, jL)), l.joint[1], 0.0, 0.0, 0.0).apply(mx, my, mz);
   }

   private static double[] toL(double mx, double my, double mz) {
      return new double[]{-mx / 16.0, -my / 16.0, mz / 16.0};
   }

   private record C(double x, double y, double z, double u, double v) {
      LimbMesh.C lerp(LimbMesh.C o, double t) {
         return new LimbMesh.C(
            this.x + (o.x - this.x) * t, this.y + (o.y - this.y) * t, this.z + (o.z - this.z) * t, this.u + (o.u - this.u) * t, this.v + (o.v - this.v) * t
         );
      }
   }

   private record Limb(int upper, int lower, double[] pivot, double[] rel, int u, int v, boolean mirror, double[] joint) {
   }

   private record Skin(double[] tU, double[] qU, double[] tL, double[] qL, double[] jL, double[] jU, double[] jLo, double jy, double ex, double ey, double ez) {
      double[] apply(double mx, double my, double mz) {
         double[] l = LimbMesh.toL(mx, my, mz);
         double w = M.smoothstep(this.jy - BEND, this.jy + BEND, my);
         double[] w0;
         if (w <= 0.0) {
            w0 = M.add(this.tU, M.rot(this.qU, l));
         } else if (w >= 1.0) {
            w0 = M.add(this.tL, M.rot(this.qL, l));
         } else {
            double[] q = M.slerp(this.qU, this.qL, w);
            double[] j = M.lerp(this.jU, this.jLo, w);
            w0 = M.add(j, M.rot(q, M.sub(l, this.jL)));
         }

         return new double[]{w0[0] - this.ex, w0[1] - this.ey, w0[2] - this.ez};
      }

      double[] rotationAt(double my) {
         double w = M.smoothstep(this.jy - BEND, this.jy + BEND, my);
         return M.slerp(this.qU, this.qL, w);
      }
   }
}
