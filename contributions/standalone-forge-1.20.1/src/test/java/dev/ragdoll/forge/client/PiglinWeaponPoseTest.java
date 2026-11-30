package dev.ragdoll.forge.client;

import org.junit.jupiter.api.Test;

class PiglinWeaponPoseTest {
   @Test
   void piglinHeadIncludesSnoutTusksAndEars() {
      var parts = RagdollModel.piglinParts();
      int[] count = {0};
      parts[0].visit(new com.mojang.blaze3d.vertex.PoseStack(), (pose,path,index,cube) -> {
         if (path.isEmpty()) {
            count[0]++;
            if (index==0 && Math.abs(cube.maxX-cube.minX-10)>1e-5) throw new AssertionError("piglin uses humanoid skull width");
         }
      });
      if (count[0]!=4) throw new AssertionError("piglin snout or tusks are missing");
      if (parts[0].getChild("left_ear").isEmpty() || parts[0].getChild("right_ear").isEmpty())
         throw new AssertionError("piglin ears are missing");
   }
}
