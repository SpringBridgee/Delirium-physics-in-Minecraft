package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class GetUpClips {
   public static final int FRONT = 0;
   public static final int BACK = 1;
   private static final String[] SOURCE = new String[]{
      "Char_Pelvis",
      "Char_Spine",
      "Char_Spine1",
      "Char_Spine3",
      "Char_Neck",
      "Char_Head",
      "Char_L_UpperArm",
      "Char_L_Forearm",
      "Char_L_Hand",
      "Char_R_UpperArm",
      "Char_R_Forearm",
      "Char_R_Hand",
      "Char_L_Thigh",
      "Char_L_Calf",
      "Char_L_Foot",
      "Char_R_Thigh",
      "Char_R_Calf",
      "Char_R_Foot"
   };
   public final double[] duration = new double[2];
   public final double[][][][] frames = new double[2][][][];

   public static GetUpClips load(Path file) {
      if (!Files.exists(file)) {
         return null;
      } else {
         try {
            return new GetUpClips(Files.readAllLines(file, StandardCharsets.UTF_8));
         } catch (RuntimeException | IOException var2) {
            return null;
         }
      }
   }

   private GetUpClips(List<String> lines) {
      int n = Integer.parseInt(lines.get(0).split(" ")[1]);
      Map<String, Integer> index = new HashMap<>();

      for (int i = 0; i < n; i++) {
         index.put(lines.get(1 + i).split(" ")[0], i);
      }

      int[] src = new int[18];

      for (int b = 0; b < 18; b++) {
         Integer g = index.get(SOURCE[b]);
         if (g == null) {
            throw new IllegalStateException("no bone " + SOURCE[b]);
         }

         src[b] = g;
      }

      int at = 1 + n;

      for (int c = 0; c < 2; c++) {
         String[] h = lines.get(at++).split(" ");
         this.duration[c] = Double.parseDouble(h[2]);
         int count = Integer.parseInt(h[3]);
         double[][][] raw = new double[count][][];

         for (int k = 0; k < count; k++) {
            String[] v = lines.get(at++).trim().split(" ");
            raw[k] = new double[n][7];

            for (int i = 0; i < n; i++) {
               for (int j = 0; j < 7; j++) {
                  raw[k][i][j] = Double.parseDouble(v[i * 7 + j]);
               }
            }
         }

         this.frames[c] = retarget(raw, src);
      }
   }

   private static double[] q(double[] f) {
      return new double[]{f[3], f[4], f[5], f[6]};
   }

   private static double[] p(double[] f) {
      return new double[]{f[0], f[1], f[2]};
   }

   private static double[][][] retarget(double[][][] raw, int[] src) {
      double[][] end = raw[raw.length - 1];
      double[] left = M.sub(p(end[src[12]]), p(end[src[15]]));
      double yawLeft = Math.atan2(left[1], left[0]);
      double[] align = new double[]{0.0, 0.0, Math.sin(-yawLeft / 2.0), Math.cos(-yawLeft / 2.0)};
      double[] pelvisEnd = M.rot(align, p(end[src[0]]));
      double ankle = Math.min(end[src[14]][2], end[src[17]][2]);
      double ourAnkle = McRig.BIND[14][2];
      double scale = (McRig.BIND[0][2] - ourAnkle) / Math.max(0.3, pelvisEnd[2] - ankle);
      double[] base = new double[]{pelvisEnd[0], pelvisEnd[1], ankle - ourAnkle / scale};
      double[][][] out = new double[raw.length][18][];
      double[][] endInv = new double[18][];

      for (int b = 0; b < 18; b++) {
         endInv[b] = M.qConj(M.qMul(align, q(end[src[b]])));
      }

      for (int k = 0; k < raw.length; k++) {
         double[][] rot = new double[18][];

         for (int b = 0; b < 18; b++) {
            rot[b] = M.qNorm(M.qMul(M.qMul(align, q(raw[k][src[b]])), endInv[b]));
         }

         double[] pelvis = M.mul(M.sub(M.rot(align, p(raw[k][src[0]])), base), scale);
         out[k] = fkWorld(rot, pelvis);
         double low = 0.0;

         for (int b = 0; b < 18; b++) {
            low = Math.min(low, out[k][b][2] - McRig.THICK[b]);
         }

         if (low < 0.0) {
            for (int b = 0; b < 18; b++) {
               out[k][b][2] = out[k][b][2] - low;
            }
         }
      }

      return out;
   }

   static double[][] fkWorld(double[][] rot, double[] hips) {
      double[][] out = new double[18][];
      double[][] pos = new double[18][];

      for (int b = 0; b < 18; b++) {
         int par = McRig.PARENT[b];
         pos[b] = par < 0 ? (double[])hips.clone() : M.add(pos[par], M.rot(rot[par], M.sub(McRig.BIND[b], McRig.BIND[par])));
         out[b] = new double[]{pos[b][0], pos[b][1], pos[b][2], rot[b][0], rot[b][1], rot[b][2], rot[b][3]};
      }

      return out;
   }

   public double[][] sample(int c, double t) {
      double[][][] f = this.frames[c];
      double x = M.clamp(t / this.duration[c], 0.0, 1.0) * (f.length - 1);
      int i = (int)Math.floor(x);
      return i >= f.length - 1 ? f[f.length - 1] : McRig.blend(f[i], f[i + 1], x - i);
   }

   private static double spineYaw(double[] frame) {
      double[] a = M.rot(q(frame), new double[]{0.0, 0.0, 1.0});
      return Math.atan2(a[1], a[0]);
   }

   public GetUpClips.Rise start(double[][] lay, double groundZ) {
      GetUpClips.Rise best = null;
      double bestAngle = 1.0E9;

      for (int c = 0; c < 2; c++) {
         double[][] first = this.frames[c][0];
         double yaw = spineYaw(lay[3]) - spineYaw(first[3]);
         double[] turn = new double[]{0.0, 0.0, Math.sin(yaw / 2.0), Math.cos(yaw / 2.0)};
         double[] fp = M.rot(turn, p(first[0]));
         double[] move = new double[]{lay[0][0] - fp[0], lay[0][1] - fp[1], groundZ};
         double[] d = M.qMul(M.qMul(turn, q(first[3])), M.qConj(q(lay[3])));
         double angle = 2.0 * Math.acos(Math.min(1.0, Math.abs(d[3])));
         if (angle < bestAngle) {
            bestAngle = angle;
            best = new GetUpClips.Rise(c, yaw, turn, move);
         }
      }

      return best;
   }

   public double[][] at(GetUpClips.Rise r, double t) {
      return place(this.sample(r.clip, t), r.turn, r.move);
   }

   public static double[][] place(double[][] f, double[] turn, double[] move) {
      double[][] rot = new double[18][];

      for (int b = 0; b < 18; b++) {
         rot[b] = M.qMul(turn, q(f[b]));
      }

      double[] hips = M.add(move, M.rot(turn, p(f[0])));
      return fkWorld(rot, hips);
   }

   public record Rise(int clip, double yaw, double[] turn, double[] move) {
   }
}
