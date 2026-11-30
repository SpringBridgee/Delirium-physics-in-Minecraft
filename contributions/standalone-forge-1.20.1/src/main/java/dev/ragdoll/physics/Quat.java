package dev.ragdoll.physics;

public final class Quat {
   private Quat() {
   }

   public static double[] toMatrix(double[] q) {
      double x = q[0];
      double y = q[1];
      double z = q[2];
      double w = q[3];
      return new double[]{
         1.0 - 2.0 * (y * y + z * z),
         2.0 * (x * y - z * w),
         2.0 * (x * z + y * w),
         2.0 * (x * y + z * w),
         1.0 - 2.0 * (x * x + z * z),
         2.0 * (y * z - x * w),
         2.0 * (x * z - y * w),
         2.0 * (y * z + x * w),
         1.0 - 2.0 * (x * x + y * y)
      };
   }

   public static double[] mul(double[] a, double[] b) {
      return new double[]{
         a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
         a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
         a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
         a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
      };
   }

   public static void normalize(double[] q) {
      double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
      if (n < 1.0E-12) {
         q[0] = q[1] = q[2] = 0.0;
         q[3] = 1.0;
      } else {
         for (int i = 0; i < 4; i++) {
            q[i] /= n;
         }
      }
   }

   public static void extractRotation(double[] A, double[] q, int maxIter) {
      for (int iter = 0; iter < maxIter; iter++) {
         double[] R = toMatrix(q);
         double ox = 0.0;
         double oy = 0.0;
         double oz = 0.0;
         double dot = 0.0;

         for (int i = 0; i < 3; i++) {
            double rx = R[i];
            double ry = R[3 + i];
            double rz = R[6 + i];
            double ax = A[i];
            double ay = A[3 + i];
            double az = A[6 + i];
            ox += ry * az - rz * ay;
            oy += rz * ax - rx * az;
            oz += rx * ay - ry * ax;
            dot += rx * ax + ry * ay + rz * az;
         }

         double inv = 1.0 / (Math.abs(dot) + 1.0E-9);
         ox *= inv;
         oy *= inv;
         oz *= inv;
         double w = Math.sqrt(ox * ox + oy * oy + oz * oz);
         if (w < 1.0E-9) {
            break;
         }

         double s = Math.sin(w / 2.0) / w;
         double[] dq = new double[]{ox * s, oy * s, oz * s, Math.cos(w / 2.0)};
         double[] r = mul(dq, q);
         normalize(r);
         System.arraycopy(r, 0, q, 0, 4);
      }
   }
}
