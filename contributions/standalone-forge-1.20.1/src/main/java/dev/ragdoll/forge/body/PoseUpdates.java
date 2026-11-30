package dev.ragdoll.forge.body;

/** Equality at the existing network precision: doubles for positions, floats for rotations. */
final class PoseUpdates {
   private PoseUpdates() {}
   static boolean identical(double[] previous,double[] current) {
      if(previous==null || previous.length!=current.length) return false;
      for(int i=0;i<current.length;i++) {
         if(i%7<3) {
            if(Double.doubleToLongBits(previous[i])!=Double.doubleToLongBits(current[i])) return false;
         } else if(Float.floatToIntBits((float)previous[i])!=Float.floatToIntBits((float)current[i])) return false;
      }
      return true;
   }
}
