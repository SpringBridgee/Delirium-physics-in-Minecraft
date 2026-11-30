package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RunPoseTest {
   @Test void runPreservesHipAndKneeConnectionsAtEveryBlendAndHeading() {
      for(float yaw:new float[]{0,1.57f,3.14f}) for(float weight:new float[]{0,.2f,.7f,1}) {
         Quaternionf chest=new Quaternionf().rotationY(yaw);
         PoseSource physics=(part,delta,p,q)->{p[0]=10000000;p[1]=65;p[2]=-10000000;q.set(chest);};
         for(int step=0;step<32;step++) {
            var pose=RunPose.attach(physics,(float)(step*Math.PI/16),weight);
            for(boolean left:new boolean[]{false,true}) {
               double[] a=new double[3],b=new double[3];Quaternionf aq=new Quaternionf(),bq=new Quaternionf();
               pose.lerpPart(left?8:6,0,a,aq);pose.lerpPart(left?9:7,0,b,bq);
               Vector3f knee=new Vector3f(left?-1.9f/16:1.9f/16,-18f/16,0);
               Vector3f ka=new Vector3f(knee).rotate(aq),kb=new Vector3f(knee).rotate(bq);
               assertEquals(a[0]+ka.x,b[0]+kb.x,1e-7);assertEquals(a[1]+ka.y,b[1]+kb.y,1e-7);assertEquals(a[2]+ka.z,b[2]+kb.z,1e-7);
               Vector3f socket=new Vector3f(left?-1.9f/16:1.9f/16,-12f/16,0);
               Vector3f original=new Vector3f(socket).rotate(chest),current=new Vector3f(socket).rotate(aq);
               assertEquals(10000000.0+original.x,a[0]+current.x,1e-7);
               assertEquals(65.0+original.y,a[1]+current.y,1e-7);
            }
            for(int part:new int[]{0,1}) {
               double[] p=new double[3];Quaternionf q=new Quaternionf();pose.lerpPart(part,0,p,q);
               assertEquals(65,p[1],0);assertTrue(Math.abs(q.dot(chest))>.99999);
            }
         }
      }
   }
   @Test void fullRunningCycleHasDistinctLegExtensionAndKneeLift() {
      PoseSource physical=(part,delta,p,q)->{p[0]=0;p[1]=0;p[2]=0;q.identity();};
      double[] p=new double[3];Quaternionf a=new Quaternionf(),b=new Quaternionf();
      var first=RunPose.attach(physical,(float)Math.PI/2,1);
      first.lerpPart(6,0,p,a);first.lerpPart(8,0,p,b);
      assertTrue(2*Math.acos(Math.min(1,Math.abs(a.dot(b))))>1.5f,"legs do not alternate");
      first.lerpPart(8,0,p,a);first.lerpPart(9,0,p,b);
      assertTrue(2*Math.acos(Math.min(1,Math.abs(a.dot(b))))>.9f,"swing knee does not fold");
   }
}
