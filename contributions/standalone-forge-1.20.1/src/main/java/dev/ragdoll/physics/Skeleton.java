package dev.ragdoll.physics;

public final class Skeleton {
   public static final int HEAD = 0;
   public static final int BODY = 1;
   public static final int R_UARM = 2;
   public static final int R_LARM = 3;
   public static final int L_UARM = 4;
   public static final int L_LARM = 5;
   public static final int R_THIGH = 6;
   public static final int R_SHIN = 7;
   public static final int L_THIGH = 8;
   public static final int L_SHIN = 9;
   public static final int PARTS = 10;
   public static final int CORNERS = 8;
   public static final int PARTICLES = 80;
   public static final double[][] BOX_MIN = new double[][]{
      {-4.0, -8.0, -4.0},
      {-4.0, 0.0, -2.0},
      {-8.0, 0.0, -2.0},
      {-8.0, 6.0, -2.0},
      {4.0, 0.0, -2.0},
      {4.0, 6.0, -2.0},
      {-3.9, 12.0, -2.0},
      {-3.9, 18.0, -2.0},
      {-0.1, 12.0, -2.0},
      {-0.1, 18.0, -2.0}
   };
   public static final double[][] BOX_MAX = new double[][]{
      {4.0, 0.0, 4.0},
      {4.0, 12.0, 2.0},
      {-4.0, 6.0, 2.0},
      {-4.0, 12.0, 2.0},
      {8.0, 6.0, 2.0},
      {8.0, 12.0, 2.0},
      {0.1, 18.0, 2.0},
      {0.1, 24.0, 2.0},
      {3.9, 18.0, 2.0},
      {3.9, 24.0, 2.0}
   };
   public static final double[] MASS = new double[]{6.0, 30.0, 3.0, 2.0, 3.0, 2.0, 9.0, 5.0, 9.0, 5.0};
   public static final double[][] PIVOT = new double[][]{
      {0.0, 0.0, 0.0},
      {0.0, 0.0, 0.0},
      {-5.0, 2.0, 0.0},
      {-5.0, 2.0, 0.0},
      {5.0, 2.0, 0.0},
      {5.0, 2.0, 0.0},
      {-1.9, 12.0, 0.0},
      {-1.9, 12.0, 0.0},
      {1.9, 12.0, 0.0},
      {1.9, 12.0, 0.0}
   };
   public static final int[] PARENT = new int[]{1, -1, 1, 2, 1, 4, 1, 6, 1, 8};
   public static final double[][] JOINT_CENTER = new double[][]{
      {0.0, 0.0, 0.0},
      null,
      {-5.0, 2.0, 0.0},
      {-6.0, 6.0, 0.0},
      {5.0, 2.0, 0.0},
      {6.0, 6.0, 0.0},
      {-1.9, 12.0, 0.0},
      {-1.9, 18.0, 0.0},
      {1.9, 12.0, 0.0},
      {1.9, 18.0, 0.0}
   };
   static final double[][] JOINT_DEFS = new double[][]{
      {0.0, 1.0, 0.0, 0.0, 0.0},
      {2.0, 1.0, -5.0, 2.0, 0.0},
      {4.0, 1.0, 5.0, 2.0, 0.0},
      {3.0, 2.0, -7.5, 6.0, 0.0},
      {3.0, 2.0, -4.5, 6.0, 0.0},
      {5.0, 4.0, 4.5, 6.0, 0.0},
      {5.0, 4.0, 7.5, 6.0, 0.0},
      {6.0, 1.0, -1.9, 12.0, 0.0},
      {8.0, 1.0, 1.9, 12.0, 0.0},
      {7.0, 6.0, -3.4, 18.0, 0.0},
      {7.0, 6.0, -0.4, 18.0, 0.0},
      {9.0, 8.0, 0.4, 18.0, 0.0},
      {9.0, 8.0, 3.4, 18.0, 0.0}
   };
   static final double[][] LIMIT_DEFS = new double[][]{
      {0.0, 0.0, -8.0, 0.0, 1.0, 0.0, 12.0, 0.0, 17.4, -1.0},
      {0.0, 0.0, -4.0, -4.0, 1.0, 0.0, 6.0, -2.0, 0.0, 11.3},
      {3.0, -6.0, 12.0, 0.0, 1.0, 0.0, 6.0, 0.0, 5.5, -1.0},
      {5.0, 6.0, 12.0, 0.0, 1.0, 0.0, 6.0, 0.0, 5.5, -1.0},
      {2.0, -6.0, 6.0, 0.0, 1.0, 0.0, 6.0, 0.0, 5.0, -1.0},
      {4.0, 6.0, 6.0, 0.0, 1.0, 0.0, 6.0, 0.0, 5.0, -1.0},
      {3.0, -6.0, 12.0, 0.0, 2.0, -6.0, 6.0, 6.0, 8.3, -1.0},
      {5.0, 6.0, 12.0, 0.0, 4.0, 6.0, 6.0, 6.0, 8.3, -1.0},
      {3.0, -6.0, 12.0, 0.0, 2.0, -6.0, 0.0, 0.0, 3.6, -1.0},
      {5.0, 6.0, 12.0, 0.0, 4.0, 6.0, 0.0, 0.0, 3.6, -1.0},
      {7.0, -1.9, 24.0, 0.0, 6.0, -1.9, 18.0, -6.0, 8.3, -1.0},
      {9.0, 1.9, 24.0, 0.0, 8.0, 1.9, 18.0, -6.0, 8.3, -1.0},
      {7.0, -1.9, 24.0, 0.0, 6.0, -1.9, 12.0, 0.0, 4.1, -1.0},
      {9.0, 1.9, 24.0, 0.0, 8.0, 1.9, 12.0, 0.0, 4.1, -1.0},
      {6.0, -1.9, 18.0, 0.0, 1.0, 0.0, 0.0, 0.0, 10.5, -1.0},
      {8.0, 1.9, 18.0, 0.0, 1.0, 0.0, 0.0, 0.0, 10.5, -1.0},
      {6.0, -1.9, 18.0, 0.0, 1.0, 0.0, 6.0, 4.0, 11.4, -1.0},
      {8.0, 1.9, 18.0, 0.0, 1.0, 0.0, 6.0, 4.0, 11.4, -1.0},
      {6.0, -1.9, 18.0, 0.0, 8.0, 1.9, 18.0, 0.0, 3.0, -1.0},
      {7.0, -1.9, 24.0, 0.0, 9.0, 1.9, 24.0, 0.0, 3.0, -1.0}
   };
   public static final double[] REST_PITCH = new double[]{0.0, 0.0, -0.1, -0.3, -0.1, -0.3, -0.15, 0.3, -0.15, 0.3};
   public static final double[] REST_ROLL = new double[]{0.0, 0.0, 0.08, 0.0, -0.08, 0.0, 0.0, 0.0, 0.0, 0.0};
   public static final int[] ORDER = new int[]{1, 0, 2, 3, 4, 5, 6, 7, 8, 9};
   public static final double[][] LMIN = new double[10][3];
   public static final double[][] LMAX = new double[10][3];
   public static final double[][][] BIND = new double[10][8][3];
   public static final double[][] BIND_CENTER = new double[10][3];

   private Skeleton() {
   }

   public static boolean isLeg(int p) {
      return p >= 6;
   }

   public static double[] modelToL(double mx, double my, double mz) {
      return new double[]{-mx / 16.0, -my / 16.0, mz / 16.0};
   }

   public static double[] cornerModel(int p, int c) {
      return new double[]{
         (c & 1) == 0 ? BOX_MAX[p][0] : BOX_MIN[p][0], (c >> 1 & 1) == 0 ? BOX_MAX[p][1] : BOX_MIN[p][1], (c >> 2 & 1) == 0 ? BOX_MIN[p][2] : BOX_MAX[p][2]
      };
   }

   public static double[] weights(int p, double[] l) {
      double[] u = new double[3];

      for (int a = 0; a < 3; a++) {
         u[a] = (l[a] - LMIN[p][a]) / (LMAX[p][a] - LMIN[p][a]);
      }

      double[] w = new double[8];

      for (int c = 0; c < 8; c++) {
         double v = 1.0;

         for (int a = 0; a < 3; a++) {
            v *= (c >> a & 1) == 0 ? 1.0 - u[a] : u[a];
         }

         w[c] = v;
      }

      return w;
   }

   public static double[] weightsModel(int p, double mx, double my, double mz) {
      return weights(p, modelToL(mx, my, mz));
   }

   static {
      for (int p = 0; p < 10; p++) {
         LMIN[p][0] = -BOX_MAX[p][0] / 16.0;
         LMAX[p][0] = -BOX_MIN[p][0] / 16.0;
         LMIN[p][1] = -BOX_MAX[p][1] / 16.0;
         LMAX[p][1] = -BOX_MIN[p][1] / 16.0;
         LMIN[p][2] = BOX_MIN[p][2] / 16.0;
         LMAX[p][2] = BOX_MAX[p][2] / 16.0;

         for (int c = 0; c < 8; c++) {
            for (int a = 0; a < 3; a++) {
               double v = (c >> a & 1) == 0 ? LMIN[p][a] : LMAX[p][a];
               BIND[p][c][a] = v;
               BIND_CENTER[p][a] = BIND_CENTER[p][a] + v / 8.0;
            }
         }
      }
   }
}
