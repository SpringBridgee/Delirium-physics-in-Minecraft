package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DismembermentTest {
   @Test void detachedHeadFallsIndependentlyAndNeverReconnectsOnDeath() {
      NmBody body=NmBodyTest.stand(0);
      try {
         NmBodyTest.run(body,20,0);
         double[] before=body.renderState();
         assertTrue(body.severHead());assertFalse(body.severHead());
         double[] cut=body.renderState();
         for(int i=0;i<7;i++)assertEquals(before[i],cut[i],1e-4);
         assertEquals(1,body.severedMask());
         NmBodyTest.run(body,25,0);
         assertTrue(body.renderState()[1]<before[1]-.3,"head did not fall independently");
         body.die();NmBodyTest.run(body,20,0);
         assertEquals(1,body.severedMask());assertTrue(body.finite());assertFalse(body.shouldGetUp(0));
      } finally {body.destroy();}
   }
   @Test void legacySnapshotsAndMissingPoseKeepTheMissingLimb() {
      NmBody first=NmBodyTest.stand(0),legacy=NmBodyTest.stand(0),missing=NmBodyTest.stand(0);
      try {
         first.severLimb(4);NmBodyTest.run(first,30,0);
         double[] full=first.saveDetachedState();
         double[] old=java.util.Arrays.copyOf(full,full.length-70);
         legacy.restoreDetachedState(first.severedMask(),old);
         assertArrayEquals(old,java.util.Arrays.copyOf(legacy.saveDetachedState(),old.length),1e-4);
         missing.restoreDetachedState(first.severedMask(),new double[0]);
         assertEquals(first.severedMask(),missing.severedMask());
         NmBodyTest.run(missing,20,0);assertTrue(missing.finite());
      } finally {first.destroy();legacy.destroy();missing.destroy();}
   }

   @Test void everyLimbRestoresAcrossDifferentHostOriginsAndSurvivesPhysicsAndDeath() {
      for (int upper : new int[]{2, 4, 6, 8}) {
         NmBody first = NmBodyTest.stand(90);
         NmBody second = NmBody.takeOver(NmBodyTest.nm(), new double[]{3.5,64,2.5}, -90,
            0,0,0,new double[]{0,0,0},NmBodyTest.floor());
         try {
            NmBodyTest.run(first,20,0);first.severLimb(upper);NmBodyTest.run(first,35,0);
            double[] saved=first.saveDetachedState(), visible=first.renderState();
            double[] torso=second.hipsMc();
            second.restoreDetachedState(first.severedMask(),saved);
            assertArrayEquals(saved,second.saveDetachedState(),1e-4,"native pose and momentum");
            assertArrayEquals(torso,second.hipsMc(),1e-4,"restoring a cut moved the host");
            double[] restored=second.renderState();
            for(int part=upper;part<=upper+1;part++) {
               for(int axis=0;axis<3;axis++) assertEquals(visible[part*7+axis],restored[part*7+axis],1e-3,"mesh position");
               double dot=0;for(int axis=3;axis<7;axis++)dot+=visible[part*7+axis]*restored[part*7+axis];
               assertEquals(1,Math.abs(dot),1e-3,"mesh rotation");
            }
            second.tick(false);
            double[] advanced=second.saveDetachedState();
            for(int i=0;i<saved.length-70;i+=13) if(saved[i+3]*saved[i+3]+saved[i+6]*saved[i+6]>0) {
               double distance=0;for(int axis=0;axis<3;axis++)distance+=Math.pow(advanced[i+axis]-saved[i+axis],2);
               assertTrue(distance<.25,"restored piece snapped toward the new host");
            }
            second.die();NmBodyTest.run(second,20,0);
            assertEquals(3<<upper,second.severedMask());assertTrue(second.finite());
         } finally {first.destroy();second.destroy();}
      }
   }

   @Test void multipleCutsRoundTripAndMalformedPoseNeverRestoresOnlyHalfALimb() {
      NmBody first=NmBodyTest.stand(0),second=NmBodyTest.stand(0),invalid=NmBodyTest.stand(0);
      try {
         first.severLimb(2);first.severLimb(6);NmBodyTest.run(first,40,0);
         double[] saved=first.saveDetachedState();
         second.restoreDetachedState(first.severedMask(),saved);
         assertArrayEquals(saved,second.saveDetachedState(),1e-4);
         assertThrows(IllegalStateException.class,()->second.restoreDetachedState(first.severedMask(),saved));
         saved[0]=Double.NaN;
         invalid.restoreDetachedState(first.severedMask(),saved);
         assertEquals(first.severedMask(),invalid.severedMask());assertTrue(invalid.finite());
         NmBodyTest.run(invalid,20,0);assertTrue(invalid.finite());
      } finally {first.destroy();second.destroy();invalid.destroy();}
   }

   @Test void savedDetachedTransformsRestoreWithoutSpawningArmAtShoulder() {
      NmBody first=NmBodyTest.stand(0),second=NmBodyTest.stand(0);
      try {
         NmBodyTest.run(first,20,0);first.severLimb(2);NmBodyTest.run(first,35,0);
         double[] saved=first.saveDetachedState();
         second.restoreDetachedState(first.severedMask(),saved);
         double[] restored=second.saveDetachedState();
         assertArrayEquals(saved,restored,1e-4);
         second.die();assertEquals(12,second.severedMask());
      } finally {first.destroy();second.destroy();}
   }
   @Test void leglessBodyCanPullForwardWithoutReattachingAndStopsOnDeath() {
      NmBody body=NmBodyTest.stand(0);
      try {
         body.addFloor(64);NmBodyTest.run(body,20,0);body.severLimb(6);body.severLimb(8);NmBodyTest.run(body,60,0);
         double[] before=body.hipsMc();
         for(int i=0;i<180;i++){body.crawl(0,1);body.tick(false);assertTrue(body.finite());}
         assertTrue(body.hipsMc()[2]>before[2]+.1,"crawl does not advance: "+(body.hipsMc()[2]-before[2]));
         assertFalse(body.shouldGetUp(0));
         body.die();double[] dead=body.renderState();body.crawl(1,0);
         assertArrayEquals(dead,body.renderState(),1e-6);
         assertEquals((3<<6)|(3<<8),body.severedMask());
      } finally {body.destroy();}
   }
   @Test void oneArmedWalkingAndNavigationDoNotDragDetachedArmAlong() {
      for(int arm:new int[]{2,4}) {
         NmBody body=NmBodyTest.stand(0);
         try {
            body.addFloor(64);NmBodyTest.run(body,20,0);body.severLimb(arm);NmBodyTest.run(body,30,0);
            double[] original=body.renderState();
            // Input must not teleport a detached limb before physics advances it.
            body.walk(1,0,1.2);
            double[] turned=body.renderState();
            for(int i=arm*7;i<(arm+2)*7;i++) assertEquals(original[i],turned[i],1e-5,"turn pulls detached arm");
            double[] hips=body.hipsMc();hips[0]+=.1;
            body.followNavigation(hips,new double[]{.2,0,0});
            double[] moved=body.renderState();
            for(int i=arm*7;i<(arm+2)*7;i++) assertEquals(turned[i],moved[i],1e-5,"navigation drags detached arm");
            body.resumeWalking();
            for(int tick=0;tick<80;tick++){body.walk(0,1,1.2);body.tick(false);assertTrue(body.finite());assertFalse(body.fallen());}
            assertEquals(3<<arm,body.severedMask());
         } finally {body.destroy();}
      }
   }
   @Test void severedLimbsMoveIndependentlyAndStayDetachedAfterDeath() {
      for(int part:new int[]{2,4,6,8}) {
         NmBody body=NmBodyTest.stand(0);
         try {
            NmBodyTest.run(body,20,0);
            double[] before=body.renderState();
            assertTrue(body.severLimb(part));assertFalse(body.severLimb(part));
            assertFalse(body.severLimb(0));assertFalse(body.severLimb(1));
            double[] cut=body.renderState();
            for(int i=part*7;i<(part+2)*7;i++) assertEquals(before[i],cut[i],1e-4,"cut teleports geometry");
            NmBodyTest.run(body,50,0);
            assertTrue(body.finite());assertEquals(3<<part,body.severedMask());
            assertFalse(body.shouldGetUp(0));
            double[] fallen=body.renderState();
            double change=Math.abs(fallen[part*7+1]-before[part*7+1]);
            assertTrue(change>.1,"severed limb did not fall");
            body.die();NmBodyTest.run(body,20,0);
            assertEquals(3<<part,body.severedMask());assertTrue(body.finite());
            body.resumeWalking();
            body.startGetUp();
            assertEquals(NmBody.Phase.DEAD,body.phase);
            assertEquals(3<<part,body.severedMask());
         } finally {body.destroy();}
      }
   }
   @Test void multipleCutsRemainSeparateAcrossDeath() {
      NmBody body=NmBodyTest.stand(90);
      try {
         NmBodyTest.run(body,20,0);
         assertTrue(body.severLimb(2));NmBodyTest.run(body,10,0);
         double[] beforeSecond=body.renderState();
         assertTrue(body.severLimb(8));
         double[] afterSecond=body.renderState();
         for(int i=14;i<28;i++) assertEquals(beforeSecond[i],afterSecond[i],1e-4);
         NmBodyTest.run(body,30,0);body.die();NmBodyTest.run(body,30,0);
         assertEquals((3<<2)|(3<<8),body.severedMask());assertTrue(body.finite());
      } finally {body.destroy();}
   }
   @Test void detachedHeadContactDoesNotAccelerateOrReactTheTorso() {
      org.junit.jupiter.api.Assumptions.assumeTrue(NmBodyTest.nm().detachedContactsSupported);
      for(var size:dev.ragdoll.physics.BipedSize.values()) {
         double[] control=detachedHeadContactStep(size,false);
         double[] hit=detachedHeadContactStep(size,true);
         assertTrue(hit[NmBody.HEAD_PART*13+7]-control[NmBody.HEAD_PART*13+7]>.1,
             "detached head did not receive impulse at "+size);
         for(int i=7;i<13;i++)assertEquals(control[i],hit[i],1e-5,
             "head contact changed pelvis motion relative to unhit control at "+size+" component "+i);
      }
   }

   @Test void explosionAcceleratesDetachedPartsAwayFromTheCenter() {
      var system = NmBodyTest.nm();
      org.junit.jupiter.api.Assumptions.assumeTrue(system.detachedContactsSupported);
      NmBody body = NmBody.takeOver(system, new double[]{.5, 66, .5}, 0, 0, 0, 0,
            new double[3], NmBodyTest.floor(), dev.ragdoll.physics.BipedSize.ADULT);
      try {
         assertTrue(body.severHead());
         double[] position = body.headMc();
         double before = body.saveBodyState()[NmBody.HEAD_PART * 13 + 7];
         body.explosion(new double[]{position[0] - 1, position[1], position[2]}, 5, 15);
         body.tick(false);
         double after = body.saveBodyState()[NmBody.HEAD_PART * 13 + 7];
         assertTrue(after - before > 0.1, "blast did not accelerate the detached head");
      } finally {
         body.destroy();
      }
   }
   private double[] detachedHeadContactStep(dev.ragdoll.physics.BipedSize size,boolean hit) {
      NmBody body=NmBody.takeOver(NmBodyTest.nm(),new double[]{.5,64,.5},0,0,0,0,new double[3],NmBodyTest.floor(),size);
      try {
         assertTrue(body.severHead());
         double[] saved=body.saveBodyState(),head=body.renderState();
         if(hit)body.applyBodyContact(NmBody.HEAD_PART,
             new dev.ragdoll.pose.V3(head[0],head[1]+.05*size.body,head[2]),
             new dev.ragdoll.pose.V3(8,0,0),true,4);
         assertFalse(body.hasPendingBodyContact());
         double[] before=body.saveBodyState();
         for(int i=7;i<13;i++)assertEquals(saved[i],before[i],1e-6,"contact accelerated torso immediately");
         body.tick(false);assertTrue(body.finite());
         return body.saveBodyState();
      } finally {body.destroy();}
   }
}
