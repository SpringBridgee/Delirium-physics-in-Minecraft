package dev.ragdoll.nm;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BlockMesh {
   private BlockMesh() {
   }

   private static boolean isFullCube(double[] b) {
      return b[3] - b[0] > 0.999
         && b[4] - b[1] > 0.999
         && b[5] - b[2] > 0.999
         && Math.abs(b[0] - Math.rint(b[0])) < 1.0E-6
         && Math.abs(b[1] - Math.rint(b[1])) < 1.0E-6
         && Math.abs(b[2] - Math.rint(b[2])) < 1.0E-6
         && b[3] - b[0] < 1.001
         && b[4] - b[1] < 1.001
         && b[5] - b[2] < 1.001;
   }

   private static long key(int x, int y, int z) {
      return (long)(x & 2097151) << 42 | (long)(y & 2097151) << 21 | z & 2097151;
   }

   public static BlockMesh.Mesh build(List<double[]> boxes) {
      BlockMesh.Mesh m = new BlockMesh.Mesh();
      Set<Long> full = new HashSet<>();
      List<int[]> cubes = new ArrayList<>();

      for (double[] b : boxes) {
         if (isFullCube(b)) {
            int x = (int)Math.rint(b[0]);
            int y = (int)Math.rint(b[1]);
            int z = (int)Math.rint(b[2]);
            if (full.add(key(x, y, z))) {
               cubes.add(new int[]{x, y, z});
            }
         } else {
            box(m, b);
         }
      }

      Set<Long> tops = new HashSet<>();

      for (int[] c : cubes) {
         int x = c[0];
         int y = c[1];
         int z = c[2];
         if (!full.contains(key(x, y + 1, z))) {
            tops.add(key(x, y, z));
         }

         if (!full.contains(key(x, y - 1, z))) {
            m.quad(new double[]{x, y, z}, new double[]{1.0, 0.0, 0.0}, new double[]{0.0, 0.0, 1.0});
         }

         if (!full.contains(key(x + 1, y, z))) {
            m.quad(new double[]{x + 1, y, z}, new double[]{0.0, 1.0, 0.0}, new double[]{0.0, 0.0, 1.0});
         }

         if (!full.contains(key(x - 1, y, z))) {
            m.quad(new double[]{x, y, z}, new double[]{0.0, 0.0, 1.0}, new double[]{0.0, 1.0, 0.0});
         }

         if (!full.contains(key(x, y, z + 1))) {
            m.quad(new double[]{x, y, z + 1}, new double[]{1.0, 0.0, 0.0}, new double[]{0.0, 1.0, 0.0});
         }

         if (!full.contains(key(x, y, z - 1))) {
            m.quad(new double[]{x, y, z}, new double[]{0.0, 1.0, 0.0}, new double[]{1.0, 0.0, 0.0});
         }
      }

      Set<Long> used = new HashSet<>();

      label109:
      for (int[] c : cubes) {
         int xx = c[0];
         int yx = c[1];
         int zx = c[2];
         long k = key(xx, yx, zx);
         if (tops.contains(k) && !used.contains(k)) {
            int w = 1;

            while (tops.contains(key(xx + w, yx, zx)) && !used.contains(key(xx + w, yx, zx))) {
               w++;
            }

            int d = 1;

            while (true) {
               for (int i = 0; i < w; i++) {
                  long kk = key(xx + i, yx, zx + d);
                  if (!tops.contains(kk) || used.contains(kk)) {
                     for (int ix = 0; ix < w; ix++) {
                        for (int j = 0; j < d; j++) {
                           used.add(key(xx + ix, yx, zx + j));
                        }
                     }

                     m.quad(new double[]{xx, yx + 1, zx}, new double[]{0.0, 0.0, d}, new double[]{w, 0.0, 0.0});
                     continue label109;
                  }
               }

               d++;
            }
         }
      }

      return m;
   }

   private static void box(BlockMesh.Mesh m, double[] b) {
      double x0 = b[0];
      double y0 = b[1];
      double z0 = b[2];
      double dx = b[3] - b[0];
      double dy = b[4] - b[1];
      double dz = b[5] - b[2];
      if (!(dx < 1.0E-4) && !(dy < 1.0E-4) && !(dz < 1.0E-4)) {
         m.quad(new double[]{x0, y0 + dy, z0}, new double[]{0.0, 0.0, dz}, new double[]{dx, 0.0, 0.0});
         m.quad(new double[]{x0, y0, z0}, new double[]{dx, 0.0, 0.0}, new double[]{0.0, 0.0, dz});
         m.quad(new double[]{x0 + dx, y0, z0}, new double[]{0.0, dy, 0.0}, new double[]{0.0, 0.0, dz});
         m.quad(new double[]{x0, y0, z0}, new double[]{0.0, 0.0, dz}, new double[]{0.0, dy, 0.0});
         m.quad(new double[]{x0, y0, z0 + dz}, new double[]{dx, 0.0, 0.0}, new double[]{0.0, dy, 0.0});
         m.quad(new double[]{x0, y0, z0}, new double[]{0.0, dy, 0.0}, new double[]{dx, 0.0, 0.0});
      }
   }

   public static final class Mesh {
      public final List<double[]> verts = new ArrayList<>();
      public final List<int[]> tris = new ArrayList<>();

      void quad(double[] p, double[] u, double[] v) {
         int i = this.verts.size();
         this.verts.add(p);
         this.verts.add(new double[]{p[0] + u[0], p[1] + u[1], p[2] + u[2]});
         this.verts.add(new double[]{p[0] + u[0] + v[0], p[1] + u[1] + v[1], p[2] + u[2] + v[2]});
         this.verts.add(new double[]{p[0] + v[0], p[1] + v[1], p[2] + v[2]});
         this.tris.add(new int[]{i, i + 1, i + 2});
         this.tris.add(new int[]{i, i + 2, i + 3});
      }
   }
}
