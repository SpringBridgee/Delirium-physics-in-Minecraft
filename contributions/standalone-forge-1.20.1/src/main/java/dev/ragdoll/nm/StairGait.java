package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;
import java.util.function.DoubleBinaryOperator;

final class StairGait {
   static final double ANKLE_HEIGHT = McRig.BIND[14][2];
   private static final double REACH = 0.63;
   private static final double FOOT_WIDTH = McRig.BIND[14][0];
   private final V3[] ankles;
   private final double[][] entryPose;
   private V3 hips;
   private V3 swingFrom;
   private V3 swingTo;
   private int leg;
   private int age;
   private double progress;

   StairGait(NmBody body, double[][] pose, V3 heading) {
      this.entryPose = pose;
      this.hips = vec(body.hipsMc());
      this.ankles = new V3[]{bone(body, pose[14]), bone(body, pose[17])};
      this.leg = this.ankles[0].subtract(this.ankles[1]).dotProduct(heading) <= 0.0 ? 0 : 1;
   }

   double[][] advance(NmBody body, V3 feet, V3 forward, double speed, float yaw, DoubleBinaryOperator tread) {
      if (this.swingTo == null && speed > 0.01) {
         V3 left = lateral(yaw);
         double stride = M.clamp(speed * 4.3 + 0.1, 0.3, 0.59);
         V3 landing = feet.add(forward.multiply(stride)).add(left.multiply(this.leg == 0 ? FOOT_WIDTH : -FOOT_WIDTH));
         double surface = tread.applyAsDouble(landing.x, landing.z);
         if (Double.isFinite(surface)) {
            this.swingFrom = this.ankles[this.leg];
            this.swingTo = new V3(landing.x, surface + ANKLE_HEIGHT, landing.z);
            this.progress = 0.0;
         }
      }

      if (this.swingTo != null) {
         this.progress = Math.min(1.0, this.progress + M.clamp(speed * 2.4, 0.15, 0.33));
         double xz = M.smoothstep(0.14, 1.0, this.progress);
         boolean up = this.swingTo.y > this.swingFrom.y;
         double rise = up ? M.smoothstep(0.0, 0.6, this.progress) : M.smoothstep(0.32, 1.0, this.progress);
         V3 foot = this.swingFrom.lerp(this.swingTo, xz);
         double height = M.lerp(this.swingFrom.y, this.swingTo.y, rise) + 0.1 * Math.sin(Math.PI * this.progress);
         double surface = tread.applyAsDouble(foot.x, foot.z);
         if (Double.isFinite(surface)) {
            height = Math.max(height, surface + ANKLE_HEIGHT);
         }

         this.ankles[this.leg] = new V3(foot.x, height, foot.z);
         if (this.progress >= 1.0) {
            this.swingTo = null;
            this.leg = 1 - this.leg;
         }
      }

      V3 left = lateral(yaw);
      double offset = this.ankles[0].lerp(this.ankles[1], 0.5).subtract(feet).dotProduct(forward);
      V3 pelvis = feet.add(forward.multiply(M.clamp(offset * 0.55, -0.16, 0.12)));
      double targetY = feet.y + 0.73;

      for (int i = 0; i < this.ankles.length; i++) {
         V3 socket = pelvis.add(left.multiply(i == 0 ? FOOT_WIDTH : -FOOT_WIDTH));
         double reach = Math.sqrt(Math.max(0.06, 0.39690000000000003 - this.ankles[i].subtract(socket).horizontalLengthSquared()));
         targetY = Math.min(targetY, this.ankles[i].y + reach);
      }

      double underHips = tread.applyAsDouble(pelvis.x, pelvis.z);
      if (Double.isFinite(underHips)) {
         targetY = Math.max(targetY, underHips + 0.52);
      }

      double y = this.hips.y + M.clamp(targetY - this.hips.y, -0.16, 0.14);
      this.hips = new V3(M.lerp(this.hips.x, pelvis.x, 0.85), y, M.lerp(this.hips.z, pelvis.z, 0.85));
      double leading = this.ankles[0].subtract(this.ankles[1]).dotProduct(forward);
      return McRig.stairPose(
         body.toNm(xyz(this.hips)),
         yaw,
         body.toNm(xyz(this.ankles[0])),
         body.toNm(xyz(this.ankles[1])),
         leading,
         this.entryPose,
         Math.min(1.0, ++this.age / 4.0)
      );
   }

   boolean onLevelTread(V3 feet) {
      return this.swingTo == null
         && Math.abs(this.hips.y - feet.y - 0.73) < 0.1
         && Math.abs(this.ankles[0].y - feet.y - ANKLE_HEIGHT) < 0.05
         && Math.abs(this.ankles[1].y - feet.y - ANKLE_HEIGHT) < 0.05;
   }

   static V3 lateral(float yaw) {
      double angle=Math.toRadians(yaw);
      return new V3(Math.cos(angle),0,Math.sin(angle));
   }

   private static V3 bone(NmBody body, double[] frame) {
      return vec(body.toMc(new double[]{frame[0], frame[1], frame[2]}));
   }

   private static V3 vec(double[] v) {
      return new V3(v[0], v[1], v[2]);
   }

   private static double[] xyz(V3 v) {
      return new double[]{v.x, v.y, v.z};
   }
}
