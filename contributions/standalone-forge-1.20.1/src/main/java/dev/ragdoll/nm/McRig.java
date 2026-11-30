package dev.ragdoll.nm;

import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;

public final class McRig {
   public static final String[] NAMES = new String[]{
      "Hips",
      "Spine",
      "Spine1",
      "Spine2",
      "Neck",
      "Head",
      "LeftArm",
      "LeftForeArm",
      "LeftHand",
      "RightArm",
      "RightForeArm",
      "RightHand",
      "LeftUpLeg",
      "LeftLeg",
      "LeftFoot",
      "RightUpLeg",
      "RightLeg",
      "RightFoot"
   };
   public static final int HIPS = 0;
   public static final int SPINE = 1;
   public static final int SPINE1 = 2;
   public static final int SPINE2 = 3;
   public static final int NECK = 4;
   public static final int HEAD_B = 5;
   public static final int L_ARM = 6;
   public static final int L_FORE = 7;
   public static final int L_HAND = 8;
   public static final int R_ARM = 9;
   public static final int R_FORE = 10;
   public static final int R_HAND = 11;
   public static final int L_UPLEG = 12;
   public static final int L_LEG = 13;
   public static final int L_FOOT = 14;
   public static final int R_UPLEG = 15;
   public static final int R_LEG = 16;
   public static final int R_FOOT = 17;
   public static final int BONES = 18;
   public static final int[] PARENT = new int[]{-1, 0, 1, 2, 3, 4, 3, 6, 7, 3, 9, 10, 0, 12, 13, 0, 15, 16};
   static final double[][] MODEL = new double[][]{
      {0.0, 12.0, 0.0},
      {0.0, 9.0, 0.0},
      {0.0, 6.0, 0.0},
      {0.0, 3.0, 0.0},
      {0.0, 0.0, 0.0},
      {0.0, -2.0, 0.0},
      {5.0, 2.0, 0.0},
      {6.0, 6.0, 0.0},
      {6.0, 10.5, 0.0},
      {-5.0, 2.0, 0.0},
      {-6.0, 6.0, 0.0},
      {-6.0, 10.5, 0.0},
      {1.9, 12.0, 0.0},
      {1.9, 18.0, 0.0},
      {1.9, 22.5, 0.0},
      {-1.9, 12.0, 0.0},
      {-1.9, 18.0, 0.0},
      {-1.9, 22.5, 0.0}
   };
   static final double[] THICK = new double[]{0.13, 0.13, 0.13, 0.13, 0.13, 0.25, 0.13, 0.13, 0.13, 0.13, 0.13, 0.13, 0.13, 0.13, 0.1, 0.13, 0.13, 0.1};
   public static final double[][] BIND = new double[18][];
   public static final int[] PART_BONE = new int[10];
   static final double[][] PART_CENTER = new double[10][];
   static final double[][] PART_ROT = new double[10][];
   static final double[] R = new double[]{Math.sin(Math.PI / 4), 0.0, 0.0, Math.cos(Math.PI / 4)};
   private static final double[][] PRONE;
   private static final double[][] SUPINE;

   private McRig() {
   }

   /** Spring target only: keep feet/pelvis physical and retain the current head aim. */
   static double[][] combatPosture(double[][] physical) {
      double[][] target=restingArms(physical);
      double[] forward=M.rot(new double[]{physical[SPINE2][3],physical[SPINE2][4],physical[SPINE2][5],physical[SPINE2][6]},new double[]{0,-1,0});
      double yaw=Math.atan2(forward[0],-forward[1]);
      double[] rotation=M.qMul(M.qAxisAngle(new double[]{0,0,1},yaw),M.qAxisAngle(new double[]{1,0,0},Math.toRadians(6)));
      double[] hips={physical[HIPS][0],physical[HIPS][1],physical[HIPS][2]};
      for(int bone=SPINE;bone<=HEAD_B;bone++) {
         double[] position=M.add(hips,M.rot(rotation,M.sub(BIND[bone],BIND[HIPS])));
         double[] q=bone<=SPINE2?rotation:new double[]{physical[bone][3],physical[bone][4],physical[bone][5],physical[bone][6]};
         target[bone]=new double[]{position[0],position[1],position[2],q[0],q[1],q[2],q[3]};
      }
      return target;
   }

   public static double[] modelToNm(double[] m) {
      return new double[]{m[0] / 16.0, m[2] / 16.0, (24.0 - m[1]) / 16.0};
   }

   public static double[] mcToNmRot(double[] q) {
      return M.qMul(M.qMul(R, q), M.qConj(R));
   }

   public static double[] nmToMcRot(double[] q) {
      return M.qMul(M.qMul(M.qConj(R), q), R);
   }

   public static float[] bindFrames() {
      float[] out = new float[126];

      for (int b = 0; b < 18; b++) {
         out[b * 7] = (float)BIND[b][0];
         out[b * 7 + 1] = (float)BIND[b][1];
         out[b * 7 + 2] = (float)BIND[b][2];
         out[b * 7 + 6] = 1.0F;
      }

      return out;
   }

   public static float[] bindPositions() {
      float[] out = new float[54];

      for (int b = 0; b < 18; b++) {
         for (int a = 0; a < 3; a++) {
            out[b * 3 + a] = (float)BIND[b][a];
         }
      }

      return out;
   }

   public static double[][] fk(double[][] local, double[] hips) {
      double[][] rot = new double[18][];
      double[][] pos = new double[18][];

      for (int b = 0; b < 18; b++) {
         int p = PARENT[b];
         if (p < 0) {
            rot[b] = local[b];
            pos[b] = (double[])hips.clone();
         } else {
            rot[b] = M.qMul(rot[p], local[b]);
            pos[b] = M.add(pos[p], M.rot(rot[p], M.sub(BIND[b], BIND[p])));
         }
      }

      double[][] out = new double[18][];

      for (int bx = 0; bx < 18; bx++) {
         out[bx] = new double[]{pos[bx][0], pos[bx][1], pos[bx][2], rot[bx][0], rot[bx][1], rot[bx][2], rot[bx][3]};
      }

      return out;
   }

   public static float[] flatten(double[][] frames) {
      float[] f = new float[126];

      for (int b = 0; b < 18; b++) {
         for (int i = 0; i < 7; i++) {
            f[b * 7 + i] = (float)frames[b][i];
         }
      }

      return f;
   }

   static double[] qx(double a) {
      return new double[]{Math.sin(a / 2.0), 0.0, 0.0, Math.cos(a / 2.0)};
   }

   static double[] qz(double a) {
      return new double[]{0.0, 0.0, Math.sin(a / 2.0), Math.cos(a / 2.0)};
   }

   public static double nmYaw(double mcYawDeg) {
      return -Math.toRadians(mcYawDeg);
   }

   public static double[][] bipedPose(double[] hipsNm, double mcYawDeg, double limbPos, double limbSpeed, double armPitch) {
      double[][] local = new double[18][];

      for (int b = 0; b < 18; b++) {
         local[b] = M.qId();
      }

      local[0] = qz(nmYaw(mcYawDeg));
      double rl = Math.cos(limbPos * 0.6662) * 1.4 * limbSpeed;
      double ll = Math.cos(limbPos * 0.6662 + Math.PI) * 1.4 * limbSpeed;
      local[15] = qx(rl);
      local[12] = qx(ll);
      local[9] = qx(armPitch);
      local[6] = qx(armPitch);
      return fk(local, hipsNm);
   }

   static double[][] restingArms(double[][] pose) {
      double[][] target = (double[][])pose.clone();
      double[] chest = rotation(pose[3]);
      double[] elbow = M.qMul(chest, qx(-0.12));

      for (int shoulder : new int[]{6, 9}) {
         int forearm = shoulder + 1;
         int hand = shoulder + 2;
         double[] socket = position(pose[shoulder]);
         double[] joint = M.add(socket, M.rot(chest, M.sub(BIND[forearm], BIND[shoulder])));
         double[] wrist = M.add(joint, M.rot(elbow, M.sub(BIND[hand], BIND[forearm])));
         target[shoulder] = frame(socket, chest);
         target[forearm] = frame(joint, elbow);
         target[hand] = frame(wrist, elbow);
      }

      return target;
   }

   public static double[][] getUpPose(boolean prone, double k, double[] hipsXY, double groundZ, double yawNm) {
      double[][] keys = prone ? PRONE : SUPINE;
      int i = 0;

      while (i < keys.length - 2 && k > keys[i + 1][0]) {
         i++;
      }

      double[] a = keys[i];
      double[] b = keys[i + 1];
      double u = M.smoothstep(a[0], b[0], k);
      double body = M.lerp(a[1], b[1], u);
      double head = M.lerp(a[2], b[2], u);
      double uarm = M.lerp(a[3], b[3], u);
      double larm = M.lerp(a[4], b[4], u);
      double thigh = M.lerp(a[5], b[5], u);
      double shin = M.lerp(a[6], b[6], u);
      double[][] local = new double[18][];

      for (int j = 0; j < 18; j++) {
         local[j] = M.qId();
      }

      local[0] = M.qMul(qz(yawNm), qx(body));
      local[5] = qx(head);
      local[6] = qx(uarm);
      local[9] = qx(uarm);
      local[7] = qx(larm);
      local[10] = qx(larm);
      local[12] = qx(thigh);
      local[15] = qx(thigh);
      local[13] = qx(shin);
      local[16] = qx(shin);
      double[][] f = fk(local, new double[]{0.0, 0.0, 0.0});
      double low = 1.0E9;

      for (int j = 0; j < 18; j++) {
         low = Math.min(low, f[j][2] - THICK[j]);
      }

      for (int j = 0; j < 18; j++) {
         f[j][0] = f[j][0] + hipsXY[0];
         f[j][1] = f[j][1] + hipsXY[1];
         f[j][2] = f[j][2] + (groundZ - low);
      }

      return f;
   }

   static double[][] stairPose(double[] hips, float yaw, double[] left, double[] right, double leading, double[][] entry, double blend) {
      double[][] local = new double[18][];

      for (int b = 0; b < 18; b++) {
         local[b] = M.qId();
      }

      double[] yawRotation = qz(nmYaw(yaw));
      local[0] = yawRotation;
      local[1] = qx(0.1);
      local[2] = qx(0.05);
      double swing = M.clamp(leading, -0.6, 0.6) * 0.3;
      local[6] = qx(swing);
      local[9] = qx(-swing);
      local[7] = qx(-0.18);
      local[10] = qx(-0.18);
      if (blend < 1.0) {
         for (int b = 1; b < 12; b++) {
            double[] previousLocal = M.qMul(M.qConj(rotation(entry[PARENT[b]])), rotation(entry[b]));
            local[b] = M.slerp(previousLocal, local[b], blend);
         }

         local[0] = M.slerp(rotation(entry[0]), yawRotation, blend);
      }

      double[][] pose = fk(local, hips);
      double[] forward = M.rot(yawRotation, new double[]{0.0, -1.0, 0.0});
      aimLeg(pose, 12, 13, 14, left, yawRotation, forward);
      aimLeg(pose, 15, 16, 17, right, yawRotation, forward);
      return pose;
   }

   private static void aimLeg(double[][] pose, int thigh, int shin, int foot, double[] target, double[] yaw, double[] forward) {
      double[] socket = position(pose[thigh]);
      double[] delta = M.sub(target, socket);
      double distance = M.len(delta);
      double[] thighBone = M.sub(BIND[shin], BIND[thigh]);
      double[] shinBone = M.sub(BIND[foot], BIND[shin]);
      double upper = M.len(thighBone);
      double lower = M.len(shinBone);
      double reach = M.clamp(distance, upper - lower + 0.01, upper + lower - 0.005);
      double[] axis = distance > 1.0E-6 ? M.mul(delta, 1.0 / distance) : new double[]{0.0, 0.0, -1.0};
      double[] bend = M.sub(forward, M.mul(axis, M.dot(forward, axis)));
      if (M.len(bend) < 0.01) {
         bend = M.sub(new double[]{0.0, 0.0, 1.0}, M.mul(axis, axis[2]));
      }

      bend = M.norm(bend);
      double along = (upper * upper - lower * lower + reach * reach) / (2.0 * reach);
      double[] knee = M.add(socket, M.add(M.mul(axis, along), M.mul(bend, Math.sqrt(upper * upper - along * along))));
      double[] ankle = M.add(socket, M.mul(axis, reach));
      pose[thigh] = frame(socket, aimDown(thighBone, M.sub(knee, socket), yaw));
      pose[shin] = frame(knee, aimDown(shinBone, M.sub(ankle, knee), yaw));
      pose[foot] = frame(ankle, yaw);
   }

   private static double[] aimDown(double[] bind, double[] movement, double[] yaw) {
      return M.qMul(M.fromTo(M.norm(M.rot(yaw, bind)), M.norm(movement)), yaw);
   }

   private static double[] position(double[] frame) {
      return new double[]{frame[0], frame[1], frame[2]};
   }

   private static double[] rotation(double[] frame) {
      return new double[]{frame[3], frame[4], frame[5], frame[6]};
   }

   private static double[] frame(double[] position, double[] rotation) {
      return new double[]{position[0], position[1], position[2], rotation[0], rotation[1], rotation[2], rotation[3]};
   }

   public static double[][] blend(double[][] a, double[][] b, double t) {
      double[][] out = new double[18][];

      for (int j = 0; j < 18; j++) {
         double[] q = M.slerp(new double[]{a[j][3], a[j][4], a[j][5], a[j][6]}, new double[]{b[j][3], b[j][4], b[j][5], b[j][6]}, t);
         out[j] = new double[]{M.lerp(a[j][0], b[j][0], t), M.lerp(a[j][1], b[j][1], t), M.lerp(a[j][2], b[j][2], t), q[0], q[1], q[2], q[3]};
      }

      return out;
   }

   public static double[][] fromRigPose(float[] out) {
      double[][] local = new double[18][];

      for (int b = 0; b < 18; b++) {
         local[b] = M.qNorm(new double[]{out[b * 4], out[b * 4 + 1], out[b * 4 + 2], out[b * 4 + 3]});
      }

      double[] hips = new double[]{out[72], out[73], out[74]};
      return fk(local, hips);
   }

   public static double[] renderState(double[][] bones, double[] origin) {
      double[] st = new double[70];

      for (int p = 0; p < 10; p++) {
         int b = PART_BONE[p];
         double[] bq = new double[]{bones[b][3], bones[b][4], bones[b][5], bones[b][6]};
         double[] bp = new double[]{bones[b][0], bones[b][1], bones[b][2]};
         double[] qNm = M.qMul(bq, PART_ROT[p]);
         double[] cNm = M.add(bp, M.rot(bq, M.sub(PART_CENTER[p], BIND[b])));
         double[] cMc = new double[]{cNm[0] + origin[0], cNm[2] + origin[1], -cNm[1] + origin[2]};
         double[] qMc = nmToMcRot(qNm);
         double[] t = M.sub(cMc, M.rot(qMc, Skeleton.BIND_CENTER[p]));
         int o = p * 7;
         st[o] = t[0];
         st[o + 1] = t[1];
         st[o + 2] = t[2];
         st[o + 3] = qMc[0];
         st[o + 4] = qMc[1];
         st[o + 5] = qMc[2];
         st[o + 6] = qMc[3];
      }

      return st;
   }

   static {
      for (int b = 0; b < 18; b++) {
         BIND[b] = modelToNm(MODEL[b]);
      }

      PART_BONE[0] = 5;
      PART_BONE[1] = 2;
      PART_BONE[2] = 9;
      PART_BONE[3] = 10;
      PART_BONE[4] = 6;
      PART_BONE[5] = 7;
      PART_BONE[6] = 15;
      PART_BONE[7] = 16;
      PART_BONE[8] = 12;
      PART_BONE[9] = 13;
      double[] qYawMc = new double[]{0.0, 1.0, 0.0, 0.0};
      double[] qNm = mcToNmRot(qYawMc);

      for (int p = 0; p < 10; p++) {
         double[] c = new double[3];

         for (int a = 0; a < 3; a++) {
            c[a] = (Skeleton.BOX_MIN[p][a] + Skeleton.BOX_MAX[p][a]) / 2.0;
         }

         PART_CENTER[p] = modelToNm(c);
         PART_ROT[p] = qNm;
      }

      PRONE = new double[][]{
         {0.0, 1.5, -0.3, -2.6, 0.0, 0.0, 0.0},
         {0.3, 1.3, -0.4, -1.3, -0.3, -0.2, 0.6},
         {0.55, 0.9, -0.2, -0.9, -0.2, -1.0, 1.7},
         {0.8, 0.45, 0.0, -0.4, -0.3, -1.6, 2.0},
         {1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0}
      };
      SUPINE = new double[][]{
         {0.0, -1.5, 0.2, 0.3, 0.0, 0.0, 0.0},
         {0.3, -0.5, 0.3, -1.0, -0.4, -1.4, 1.2},
         {0.6, 0.4, 0.1, -1.2, -0.3, -1.9, 2.3},
         {0.8, 0.4, 0.0, -0.6, -0.2, -1.6, 2.0},
         {1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0}
      };
   }
}
