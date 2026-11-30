package dev.ragdoll.forge.body;

import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import java.util.Random;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BodyIOTest {
   @Test void optimizedBoundsMatchEveryTransformedCornerIncludingDistantPositions() {
      Random random=new Random(9271);
      for(int trial=0;trial<200;trial++) {
         double[] state=new double[70];
         for(int part=0;part<10;part++) {
            int o=part*7;
            state[o]=(trial%2==0?1e7:0)+random.nextDouble()*4;
            state[o+1]=random.nextDouble()*100;
            state[o+2]=-state[o];
            double[] q=M.qNorm(new double[]{random.nextDouble()-.5,random.nextDouble()-.5,random.nextDouble()-.5,random.nextDouble()-.5});
            System.arraycopy(q,0,state,o+3,4);
         }
         AABB actual=BodyIO.bounds(state);
         double[] min={1e18,1e18,1e18},max={-1e18,-1e18,-1e18};
         for(int part=0;part<10;part++) {
            int o=part*7;double[] q={state[o+3],state[o+4],state[o+5],state[o+6]};
            for(double[] corner:Skeleton.BIND[part]) {
               double[] u={q[0],q[1],q[2]};
               double[] t=M.mul(M.cross(u,corner),2);
               double[] rotated=M.add(M.add(corner,M.mul(t,q[3])),M.cross(u,t));
               for(int axis=0;axis<3;axis++) {
                  double v=state[o+axis]+rotated[axis];min[axis]=Math.min(min[axis],v);max[axis]=Math.max(max[axis],v);
               }
            }
         }
         assertArrayEquals(new double[]{min[0],min[1],min[2],max[0],max[1],max[2]},
            new double[]{actual.minX,actual.minY,actual.minZ,actual.maxX,actual.maxY,actual.maxZ},0);
      }
   }
   @Test void packetSuppressionUsesWirePrecisionWithoutHidingPositionChanges() {
      double[] previous=new double[70],current=previous.clone();
      assertFalse(PoseUpdates.identical(null,current));
      assertTrue(PoseUpdates.identical(previous,current));
      current[0]=Math.nextUp(0.0);
      assertFalse(PoseUpdates.identical(previous,current));
      current[0]=0;previous[3]=1;current[3]=Math.nextUp(1.0);
      assertTrue(PoseUpdates.identical(previous,current));
      current[3]=Math.nextUp(1.0f);
      assertFalse(PoseUpdates.identical(previous,current));
      previous[3]=current[3];current[69]=0.1;
      assertFalse(PoseUpdates.identical(previous,current));
   }
   @Test void scalarQuaternionRotationPreservesOriginalArithmetic() {
      Random random=new Random(17);
      for(int i=0;i<1000;i++) {
         double[] q={random.nextDouble(),random.nextDouble(),random.nextDouble(),random.nextDouble()};
         double[] v={random.nextDouble()*100,random.nextDouble()*100,random.nextDouble()*100};
         double[] u={q[0],q[1],q[2]},t=M.mul(M.cross(u,v),2);
         assertArrayEquals(M.add(M.add(v,M.mul(t,q[3])),M.cross(u,t)),M.rot(q,v),0);
      }
   }
}
