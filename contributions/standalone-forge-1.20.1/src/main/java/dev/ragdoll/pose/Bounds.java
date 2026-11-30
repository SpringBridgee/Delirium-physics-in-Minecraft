package dev.ragdoll.pose;

public final class Bounds {
   public final double minX;
   public final double minY;
   public final double minZ;
   public final double maxX;
   public final double maxY;
   public final double maxZ;

   public Bounds(double x1, double y1, double z1, double x2, double y2, double z2) {
      this.minX = Math.min(x1, x2);
      this.minY = Math.min(y1, y2);
      this.minZ = Math.min(z1, z2);
      this.maxX = Math.max(x1, x2);
      this.maxY = Math.max(y1, y2);
      this.maxZ = Math.max(z1, z2);
   }

   public Bounds(V3 a, V3 b) {
      this(a.x, a.y, a.z, b.x, b.y, b.z);
   }

   public Bounds expand(double d) {
      return new Bounds(this.minX - d, this.minY - d, this.minZ - d, this.maxX + d, this.maxY + d, this.maxZ + d);
   }

   public Bounds stretch(V3 d) {
      double x0 = this.minX;
      double y0 = this.minY;
      double z0 = this.minZ;
      double x1 = this.maxX;
      double y1 = this.maxY;
      double z1 = this.maxZ;
      if (d.x < 0.0) {
         x0 += d.x;
      } else if (d.x > 0.0) {
         x1 += d.x;
      }

      if (d.y < 0.0) {
         y0 += d.y;
      } else if (d.y > 0.0) {
         y1 += d.y;
      }

      if (d.z < 0.0) {
         z0 += d.z;
      } else if (d.z > 0.0) {
         z1 += d.z;
      }

      return new Bounds(x0, y0, z0, x1, y1, z1);
   }

   public boolean intersects(Bounds o) {
      return this.minX < o.maxX && this.maxX > o.minX && this.minY < o.maxY && this.maxY > o.minY && this.minZ < o.maxZ && this.maxZ > o.minZ;
   }
}
