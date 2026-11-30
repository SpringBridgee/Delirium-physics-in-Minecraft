package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CombatPostureTest {
   @Test void spineTargetIsUprightWithoutMovingFeetOrChangingHeadAim() {
      for(double yaw:new double[]{0,Math.PI/2,Math.PI,-Math.PI/2}) {
         double[][] local=new double[18][];
         for(int i=0;i<18;i++) local[i]=M.qId();
         local[0]=M.qAxisAngle(new double[]{0,0,1},yaw);
         local[1]=M.qAxisAngle(new double[]{1,0,0},.6);
         double[][] physical=McRig.fk(local,new double[]{2,3,.75});
         double[][] target=McRig.combatPosture(physical);
         for(int i:new int[]{McRig.HIPS,McRig.L_UPLEG,McRig.L_LEG,McRig.L_FOOT,McRig.R_UPLEG,McRig.R_LEG,McRig.R_FOOT})
            assertArrayEquals(physical[i],target[i],0);
         for(int i:new int[]{McRig.NECK,McRig.HEAD_B}) for(int c=3;c<7;c++) assertEquals(physical[i][c],target[i][c],0);
         double[] chest=target[McRig.SPINE2];
         double[] up=M.rot(new double[]{chest[3],chest[4],chest[5],chest[6]},new double[]{0,0,1});
         assertEquals(Math.cos(Math.toRadians(6)),up[2],1e-12);
         assertTrue(target[McRig.HEAD_B][2]-target[McRig.HIPS][2]>.8);
         assertNotSame(physical[McRig.SPINE],target[McRig.SPINE]);
      }
   }
   @Test void nativeCombatSupportCanBeAppliedAndReleasedWithoutFalling() {
      NmBody body=NmBodyTest.stand(0);
      try {
         NmBodyTest.run(body,25,0);
         body.setCombatPosture(true);
         NmBodyTest.run(body,40,0);
         assertTrue(body.finite());
         assertFalse(body.fallen());
         assertTrue(body.headMc()[1]-body.hipsMc()[1]>.55);
         body.setCombatPosture(false);
         NmBodyTest.run(body,20,0);
         assertTrue(body.finite());
         assertFalse(body.fallen());
      } finally { body.destroy(); }
   }
}
