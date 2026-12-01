package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RangedLocomotionTest {
   @Test void retreatStrafeAndDirectionReversalsKeepTargetFacingAndBalance() {
      for(double speed:new double[]{1.6,3.2}) for(double yaw:new double[]{0,90,180,-90}) {
         NmBody body=NmBodyTest.stand(yaw);
         try {
            body.setTerrain(java.util.List.of());body.addFloor(64);NmBodyTest.run(body,30,0);body.startWalking();
            double r=Math.toRadians(yaw),fx=-Math.sin(r),fz=Math.cos(r);
            for(double[] move:new double[][]{{-fx,-fz},{fz,-fx},{-fz,fx},{fx,fz},{-fx,-fz}}) {
               for(int tick=0;tick<35;tick++) {
                  double[] hips=body.hipsMc();body.faceToward(new double[]{hips[0]+fx*10,hips[1]+1,hips[2]+fz*10});
                  body.strafe(move[0],move[1],Math.min(speed,2.0));body.tick(false);
                  assertTrue(body.finite());assertFalse(body.fallen(),"ranged travel fell "+yaw+" speed="+speed+" "+Arrays.toString(move)+" "+NmBodyTest.line(body));
               }
               double[] velocity=body.motionMc();
               assertTrue(velocity[0]*move[0]+velocity[2]*move[1]>.25,"physical motion opposes ranged AI intent");
               double[] state=body.renderState();
               double[] forward=M.rot(Arrays.copyOfRange(state,10,14),new double[]{0,0,-1});
               assertTrue((forward[0]*fx+forward[2]*fz)/Math.hypot(forward[0],forward[2])>.85,"gaze follows travel instead of target");
            }
         } finally {body.destroy();}
      }
   }
   @Test void fastForwardTravelRemainsUpright() {
      NmBody body=NmBodyTest.stand(0);
      try {
         body.setTerrain(java.util.List.of());body.addFloor(64);NmBodyTest.run(body,30,0);body.startWalking();
         for(int tick=0;tick<100;tick++) {body.walk(0,1,3.2);body.tick(false);assertFalse(body.fallen(),NmBodyTest.line(body));}
      } finally {body.destroy();}
   }
}
