package dev.ragdoll.pose;

public final class M {
   private M() {
   }

   public static double[] v(double x, double y, double z) {
      return new double[]{x, y, z};
   }

   public static double[] add(double[] a, double[] b) {
      return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]);
   }

   public static double[] sub(double[] a, double[] b) {
      return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]);
   }

   public static double[] mul(double[] a, double s) {
      return v(a[0] * s, a[1] * s, a[2] * s);
   }

   public static double dot(double[] a, double[] b) {
      return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
   }

   public static double[] cross(double[] a, double[] b) {
      return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]);
   }

   public static double len(double[] a) {
      return Math.sqrt(dot(a, a));
   }

   public static double[] norm(double[] a) {
      double l = len(a);
      return l < 1.0E-12 ? v(0.0, 0.0, 0.0) : mul(a, 1.0 / l);
   }

   public static double[] limit(double[] a, double max) {
      double l = len(a);
      return l > max ? mul(a, max / l) : a;
   }

   public static double[] lerp(double[] a, double[] b, double t) {
      return add(a, mul(sub(b, a), t));
   }

   public static double[] flat(double[] a) {
      return v(a[0], 0.0, a[2]);
   }

   public static double[] moveToward(double[] a, double[] b, double d) {
      double[] diff = sub(b, a);
      double l = len(diff);
      return !(l <= d) && !(l < 1.0E-12) ? add(a, mul(diff, d / l)) : (double[])b.clone();
   }

   public static double[] qId() {
      return new double[]{0.0, 0.0, 0.0, 1.0};
   }

   public static double[] qMul(double[] a, double[] b) {
      return new double[]{
         a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
         a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
         a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
         a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
      };
   }

   public static double[] qConj(double[] q) {
      return new double[]{-q[0], -q[1], -q[2], q[3]};
   }

   public static double[] qNorm(double[] q) {
      double l = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
      return l < 1.0E-12 ? qId() : new double[]{q[0] / l, q[1] / l, q[2] / l, q[3] / l};
   }

   public static double[] qAxisAngle(double[] axis, double angle) {
      double[] a = norm(axis);
      double s = Math.sin(angle / 2.0);
      return new double[]{a[0] * s, a[1] * s, a[2] * s, Math.cos(angle / 2.0)};
   }

   public static double[] rot(double[] q, double[] v) {
      double tx=(q[1]*v[2]-q[2]*v[1])*2.0;
      double ty=(q[2]*v[0]-q[0]*v[2])*2.0;
      double tz=(q[0]*v[1]-q[1]*v[0])*2.0;
      return new double[]{(v[0]+tx*q[3])+(q[1]*tz-q[2]*ty),
         (v[1]+ty*q[3])+(q[2]*tx-q[0]*tz),
         (v[2]+tz*q[3])+(q[0]*ty-q[1]*tx)};
   }

   public static double[] fromTo(double[] a, double[] b) {
      double d = dot(a, b);
      if (d < -0.99999) {
         double[] ax = cross(v(1.0, 0.0, 0.0), a);
         if (len(ax) < 1.0E-6) {
            ax = cross(v(0.0, 1.0, 0.0), a);
         }

         return qAxisAngle(ax, Math.PI);
      } else {
         double[] c = cross(a, b);
         return qNorm(new double[]{c[0], c[1], c[2], 1.0 + d});
      }
   }

   public static double[] toAxisAngle(double[] q) {
      double x = q[0];
      double y = q[1];
      double z = q[2];
      double w = q[3];
      if (w < 0.0) {
         x = -x;
         y = -y;
         z = -z;
         w = -w;
      }

      double s = Math.sqrt(x * x + y * y + z * z);
      if (s < 1.0E-9) {
         return v(0.0, 0.0, 0.0);
      } else {
         double ang = 2.0 * Math.atan2(s, w);
         return v(x / s * ang, y / s * ang, z / s * ang);
      }
   }

   public static double[] slerp(double[] a, double[] b, double t) {
      double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
      double[] bb = (double[])b.clone();
      if (dot < 0.0) {
         dot = -dot;

         for (int i = 0; i < 4; i++) {
            bb[i] = -bb[i];
         }
      }

      double[] r = new double[4];
      if (dot > 0.9995) {
         for (int i = 0; i < 4; i++) {
            r[i] = a[i] + (bb[i] - a[i]) * t;
         }
      } else {
         double th = Math.acos(dot);
         double s = Math.sin(th);
         double wa = Math.sin((1.0 - t) * th) / s;
         double wb = Math.sin(t * th) / s;

         for (int i = 0; i < 4; i++) {
            r[i] = a[i] * wa + bb[i] * wb;
         }
      }

      return qNorm(r);
   }

   public static double[] qFromMatrix(double[] m) {
      double tr = m[0] + m[4] + m[8];
      double x;
      double y;
      double z;
      double w;
      if (tr > 0.0) {
         double s = Math.sqrt(tr + 1.0) * 2.0;
         w = 0.25 * s;
         x = (m[7] - m[5]) / s;
         y = (m[2] - m[6]) / s;
         z = (m[3] - m[1]) / s;
      } else if (m[0] > m[4] && m[0] > m[8]) {
         double s = Math.sqrt(1.0 + m[0] - m[4] - m[8]) * 2.0;
         w = (m[7] - m[5]) / s;
         x = 0.25 * s;
         y = (m[1] + m[3]) / s;
         z = (m[2] + m[6]) / s;
      } else if (m[4] > m[8]) {
         double s = Math.sqrt(1.0 + m[4] - m[0] - m[8]) * 2.0;
         w = (m[2] - m[6]) / s;
         x = (m[1] + m[3]) / s;
         y = 0.25 * s;
         z = (m[5] + m[7]) / s;
      } else {
         double s = Math.sqrt(1.0 + m[8] - m[0] - m[4]) * 2.0;
         w = (m[3] - m[1]) / s;
         x = (m[2] + m[6]) / s;
         y = (m[5] + m[7]) / s;
         z = 0.25 * s;
      }

      return qNorm(new double[]{x, y, z, w});
   }

   public static double clamp(double v, double lo, double hi) {
      return Math.max(lo, Math.min(hi, v));
   }

   public static double smoothstep(double e0, double e1, double x) {
      double t = clamp((x - e0) / (e1 - e0), 0.0, 1.0);
      return t * t * (3.0 - 2.0 * t);
   }

   public static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }

   public static double inverseLerp(double a, double b, double v) {
      return (v - a) / (b - a);
   }
}
