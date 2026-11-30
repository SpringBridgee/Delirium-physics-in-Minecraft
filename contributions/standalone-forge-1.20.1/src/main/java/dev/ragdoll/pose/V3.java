package dev.ragdoll.pose;

public final class V3 {
   public static final V3 ZERO = new V3(0.0, 0.0, 0.0);
   public final double x;
   public final double y;
   public final double z;

   public V3(double x, double y, double z) {
      this.x = x;
      this.y = y;
      this.z = z;
   }

   public static V3 of(double[] v) {
      return new V3(v[0], v[1], v[2]);
   }

   public double[] xyz() {
      return new double[]{this.x, this.y, this.z};
   }

   public V3 add(V3 o) {
      return new V3(this.x + o.x, this.y + o.y, this.z + o.z);
   }

   public V3 add(double dx, double dy, double dz) {
      return new V3(this.x + dx, this.y + dy, this.z + dz);
   }

   public V3 subtract(V3 o) {
      return new V3(this.x - o.x, this.y - o.y, this.z - o.z);
   }

   public V3 multiply(double s) {
      return new V3(this.x * s, this.y * s, this.z * s);
   }

   public V3 multiply(double sx, double sy, double sz) {
      return new V3(this.x * sx, this.y * sy, this.z * sz);
   }

   public V3 negate() {
      return new V3(-this.x, -this.y, -this.z);
   }

   public V3 lerp(V3 to, double t) {
      return new V3(this.x + (to.x - this.x) * t, this.y + (to.y - this.y) * t, this.z + (to.z - this.z) * t);
   }

   public double dotProduct(V3 o) {
      return this.x * o.x + this.y * o.y + this.z * o.z;
   }

   public V3 crossProduct(V3 o) {
      return new V3(this.y * o.z - this.z * o.y, this.z * o.x - this.x * o.z, this.x * o.y - this.y * o.x);
   }

   public double lengthSquared() {
      return this.x * this.x + this.y * this.y + this.z * this.z;
   }

   public double length() {
      return Math.sqrt(this.lengthSquared());
   }

   public double horizontalLengthSquared() {
      return this.x * this.x + this.z * this.z;
   }

   public double horizontalLength() {
      return Math.sqrt(this.horizontalLengthSquared());
   }

   public double squaredDistanceTo(V3 o) {
      double dx = o.x - this.x;
      double dy = o.y - this.y;
      double dz = o.z - this.z;
      return dx * dx + dy * dy + dz * dz;
   }

   public V3 normalize() {
      double l = this.length();
      return l < 1.0E-4 ? ZERO : new V3(this.x / l, this.y / l, this.z / l);
   }

   @Override
   public String toString() {
      return "(" + this.x + ", " + this.y + ", " + this.z + ")";
   }
}
