package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.CombatMotion;

import dev.ragdoll.entity.PoseSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class CombatMotionTest {
   @Test void zombieUnarmedAttackReachesWithBothHandsAndReturnsToTwoHandedReady() {
      var action=CombatMotion.Action.ZOMBIE_UNARMED;
      var ready=CombatMotion.sample(CombatMotion.Action.ZOMBIE_READY,0,0,0);
      org.junit.jupiter.api.Assertions.assertEquals(ready.main(),ready.support());
      org.junit.jupiter.api.Assertions.assertTrue(ready.support().pitch() < -1.0f);
      org.junit.jupiter.api.Assertions.assertEquals(ready,CombatMotion.sample(action,0,0,0));
      org.junit.jupiter.api.Assertions.assertArrayEquals(angles(ready),angles(CombatMotion.sample(action,1,0,0)),1e-6f);
      org.junit.jupiter.api.Assertions.assertEquals(CombatMotion.meleeTicks(CombatMotion.Action.UNARMED),CombatMotion.meleeTicks(action));
      PoseSource physical=(part,delta,p,q)->{p[0]=0;p[1]=0;p[2]=0;q.identity();};
      for(boolean leftMain:new boolean[]{false,true}) {
         var pose=CombatPose.attach(physical,CombatMotion.sample(action,.48f,0,0),leftMain,1);
         Vector3f[] wrists=new Vector3f[2];
         for(int hand=0;hand<2;hand++) {
            boolean left=hand==1;double[] p=new double[3];Quaternionf q=new Quaternionf();
            pose.lerpPart(left?5:3,0,p,q);
            wrists[hand]=new Vector3f(left?-6f/16:6f/16,-10f/16,0).rotate(q).add((float)p[0],(float)p[1],(float)p[2]);
            org.junit.jupiter.api.Assertions.assertTrue(wrists[hand].z<-.4f,"both hands must reach forward");
            org.junit.jupiter.api.Assertions.assertTrue(left?wrists[hand].x<-.15f:wrists[hand].x>.15f,"hands must not cross into a hug");
         }
         org.junit.jupiter.api.Assertions.assertEquals(wrists[0].z,wrists[1].z,1e-5);
      }
   }
   @Test void crossbowLoadKeepsGripStableAndEndsInAimedHold() {
      for(float pitch:new float[]{-.6f,0,.6f}) for(float yaw:new float[]{-.7f,0,.7f}) {
         float[] hold=angles(CombatMotion.sample(CombatMotion.Action.CROSSBOW_HOLD,1,pitch,yaw));
         float[] loaded=angles(CombatMotion.sample(CombatMotion.Action.CROSSBOW_CHARGE,1,pitch,yaw));
         for(int i=0;i<hold.length;i++) if(Math.abs(hold[i]-loaded[i])>1e-5)
            throw new AssertionError("load-to-aim transition snaps");
      }
      var grip=CombatMotion.sample(CombatMotion.Action.CROSSBOW_CHARGE,0,0,0).main();
      for(int i=1;i<=82;i++) if(!CombatMotion.sample(CombatMotion.Action.CROSSBOW_CHARGE,i/100f,0,0).main().equals(grip))
         throw new AssertionError("weapon arm wobbles during string pull");
      PoseSource physical=(part,delta,p,q)->{p[0]=0;p[1]=0;p[2]=0;q.identity();};
      for(boolean leftMain:new boolean[]{false,true}) for(int i=0;i<=100;i++) {
         var pose=CombatPose.attach(physical,CombatMotion.sample(CombatMotion.Action.CROSSBOW_CHARGE,i/100f,0,0),leftMain,1);
         boolean left=!leftMain;double[] p=new double[3];Quaternionf q=new Quaternionf();
         pose.lerpPart(left?5:3,0,p,q);
         Vector3f wrist=new Vector3f(left?-6f/16:6f/16,-10f/16,0).rotate(q).add((float)p[0],(float)p[1],(float)p[2]);
         if(wrist.y>0.02f || Math.abs(wrist.x)>0.22f || wrist.z>-.1f)
            throw new AssertionError("loading hand leaves compact region in front of chest");
      }
   }
   @Test void bowDrawingHandPullsBackTowardFaceWhileBowHandStaysExtended() {
      PoseSource physical=(part,delta,p,q)->{p[0]=0;p[1]=0;p[2]=0;q.identity();};
      for(boolean leftMain:new boolean[]{false,true}) {
         Vector3f[] drawing=new Vector3f[2],holding=new Vector3f[2];
         for(int stage=0;stage<2;stage++) {
            var pose=CombatPose.attach(physical,CombatMotion.sample(CombatMotion.Action.BOW,stage,0,0),leftMain,1);
            for(boolean main:new boolean[]{false,true}) {
               boolean left=main?leftMain:!leftMain;
               double[] p=new double[3];Quaternionf q=new Quaternionf();
               pose.lerpPart(left?5:3,0,p,q);
               Vector3f wrist=new Vector3f(left?-6f/16:6f/16,-10f/16,0).rotate(q).add((float)p[0],(float)p[1],(float)p[2]);
               (main?holding:drawing)[stage]=wrist;
            }
         }
         if(drawing[1].z-drawing[0].z<0.12f || drawing[1].z-holding[1].z<0.2f)
            throw new AssertionError("drawing hand stays forward in a hugging pose");
         if(Math.abs(drawing[1].x)>0.2f || drawing[1].y<-0.25f || drawing[1].y>0.1f)
            throw new AssertionError("drawn string hand misses face/shoulder region");
         if(holding[0].distance(holding[1])>1e-5) throw new AssertionError("bow hand follows drawing hand backward");
      }
   }
   private static float[] angles(CombatMotion.Frame frame) {
      var a=frame.main(); var b=frame.support();
      return new float[]{a.pitch(),a.yaw(),a.roll(),a.elbow(),b.pitch(),b.yaw(),b.roll(),b.elbow()};
   }
   @Test void clipsStayFiniteAndContinuousIncludingPhaseBoundaries() {
      for(var action:CombatMotion.Action.values()) {
         float[] before=null;
         for(int step=0;step<=1000;step++) {
            float[] current=angles(CombatMotion.sample(action,step/1000f,0.2f,-0.3f));
            for(int i=0;i<current.length;i++) {
               if(!Float.isFinite(current[i])) throw new AssertionError("invalid clip "+action);
               if(before!=null && Math.abs(current[i]-before[i])>0.04) throw new AssertionError("discontinuous "+action+" at "+step);
            }
            before=current;
         }
      }
   }
   @Test void customIdleAndAttackBlendWithoutVanillaFallback() {
      var ready=CombatMotion.sample(CombatMotion.Action.READY,0,0,0);
      var strike=CombatMotion.sample(CombatMotion.Action.AXE,0.5f,0,0);
      if (!CombatMotion.blend(ready,strike,0).equals(ready) || !CombatMotion.blend(ready,strike,1).equals(strike))
         throw new AssertionError("custom idle does not anchor attack transitions");
      float[] before=null;
      for(int i=0;i<=100;i++) {
         float[] current=angles(CombatMotion.blend(ready,strike,i/100f));
         if(before!=null) for(int j=0;j<current.length;j++) if(Math.abs(current[j]-before[j])>0.05)
            throw new AssertionError("idle/attack transition snapped");
         before=current;
      }
   }
   @Test void meleeHasWindupStrikeAndRecoveryAndAxeHasDeeperWindup() {
      var ready=CombatMotion.sample(CombatMotion.Action.SWORD,0,0,0).main();
      var wind=CombatMotion.sample(CombatMotion.Action.SWORD,0.32f,0,0).main();
      var hit=CombatMotion.sample(CombatMotion.Action.SWORD,0.48f,0,0).main();
      var rest=CombatMotion.sample(CombatMotion.Action.SWORD,1,0,0).main();
      if(wind.pitch()>=ready.pitch()-0.8f || hit.pitch()<=wind.pitch()+1 || Math.abs(rest.pitch()-ready.pitch())>1e-5 || Math.abs(rest.elbow()-ready.elbow())>1e-5) throw new AssertionError("missing attack phase or recovery pops at end");
      if(CombatMotion.sample(CombatMotion.Action.AXE,0.32f,0,0).main().pitch()>=wind.pitch()) throw new AssertionError("axe windup not distinct");
      if(wind.yaw()-hit.yaw()<1 || wind.roll()-hit.roll()<.5f) throw new AssertionError("weapon swing lacks diagonal sweep");
      var carry=CombatMotion.sample(CombatMotion.Action.CARRY,0,0,0);
      var guard=CombatMotion.sample(CombatMotion.Action.READY,0,0,0);
      if(carry.main().pitch()-guard.main().pitch()<.6f || Math.abs(guard.support().pitch())>.1f)
         throw new AssertionError("combat must raise weapon while leaving free hand relaxed");
   }
   @Test void crossbowSupportHandReachesInwardForEitherMainHand() {
      PoseSource physical=(part,delta,p,q)->{p[0]=0;p[1]=0;p[2]=0;q.identity();};
      for(boolean leftMain:new boolean[]{false,true}) for(var action:new CombatMotion.Action[]{CombatMotion.Action.CROSSBOW_CHARGE,CombatMotion.Action.CROSSBOW_HOLD}) {
         for(int i=0;i<=100;i++) {
            var pose=CombatPose.attach(physical,CombatMotion.sample(action,i/100f,0,0),leftMain,1);
            boolean left=!leftMain; double[] p=new double[3];Quaternionf q=new Quaternionf();
            pose.lerpPart(left?5:3,0,p,q);
            Vector3f wrist=new Vector3f(left?-6f/16:6f/16,-10f/16,0).rotate(q);
            double x=p[0]+wrist.x, shoulder=left?-5f/16:5f/16;
            if(left?x<=shoulder:x>=shoulder) throw new AssertionError("support hand opens away from crossbow at "+i+" "+action);
         }
      }
   }
   @Test void shotsReturnToTheMatchingRangedHold() {
      for(var release:new CombatMotion.Action[]{CombatMotion.Action.RELEASE,CombatMotion.Action.BOW_RELEASE}) {
         var hold=release==CombatMotion.Action.RELEASE?CombatMotion.Action.CROSSBOW_HOLD:CombatMotion.Action.BOW;
         float[] expected=angles(CombatMotion.sample(hold,1,0,0));
         for(float t:new float[]{0,1}) {
            float[] actual=angles(CombatMotion.sample(release,t,0,0));
            for(int i=0;i<actual.length;i++) if(Math.abs(actual[i]-expected[i])>1e-5) throw new AssertionError("shot does not return to hold");
         }
      }
   }
   @Test void crossbowRecoilIsReadableAndBowReleaseMovesTheDrawingArm() {
      var hold=CombatMotion.sample(CombatMotion.Action.CROSSBOW_HOLD,1,0,0);
      var peak=CombatMotion.sample(CombatMotion.Action.RELEASE,0.18f,0,0);
      var settling=CombatMotion.sample(CombatMotion.Action.RELEASE,0.5f,0,0);
      if(hold.main().pitch()-peak.main().pitch()<0.2f || hold.main().pitch()-settling.main().pitch()<0.1f)
         throw new AssertionError("crossbow recoil too small or recovery too abrupt");
      var bow=CombatMotion.sample(CombatMotion.Action.BOW,1,0,0);
      var release=CombatMotion.sample(CombatMotion.Action.BOW_RELEASE,0.18f,0,0);
      if(release.support().elbow()-bow.support().elbow()<0.25f) throw new AssertionError("bow drawing hand does not release");
   }
   @Test void combatRemainsPreciseFarFromWorldOrigin() {
      PoseSource origin=(part,delta,p,q)->{p[0]=0;p[1]=65;p[2]=0;q.identity();};
      PoseSource distant=(part,delta,p,q)->{p[0]=10000000;p[1]=65;p[2]=-10000000;q.identity();};
      var frame=CombatMotion.sample(CombatMotion.Action.CROSSBOW_CHARGE,0.5f,0,0);
      PoseSource a=CombatPose.attach(origin,frame,false,0.5f), b=CombatPose.attach(distant,frame,false,0.5f);
      for(int part=2;part<=5;part++) {
         double[] ap=new double[3],bp=new double[3];Quaternionf q=new Quaternionf();
         a.lerpPart(part,0,ap,q);b.lerpPart(part,0,bp,q);
         if(Math.abs(bp[0]-10000000-ap[0])>1e-7 || Math.abs(bp[2]+10000000-ap[2])>1e-7)
            throw new AssertionError("world coordinate precision lost in combat pose");
      }
   }
   @Test void animatedElbowAndShoulderStayConnectedForBothMainHands() {
      for(boolean leftMain:new boolean[]{false,true}) for(float yaw:new float[]{0,1.57f,3.14f}) {
         Quaternionf chest=new Quaternionf().rotationY(yaw);
         PoseSource physical=(part,delta,p,q)->{ p[0]=3;p[1]=65;p[2]=-2;q.set(chest); };
         for(float weight:new float[]{0,0.25f,0.5f,1}) for(var action:CombatMotion.Action.values()) {
            PoseSource pose=CombatPose.attach(physical,CombatMotion.sample(action,0.3f,0,0),leftMain,weight);
            for(boolean left:new boolean[]{false,true}) {
               double[] upper=new double[3],lower=new double[3]; Quaternionf uq=new Quaternionf(),lq=new Quaternionf();
               pose.lerpPart(left?4:2,0,upper,uq);pose.lerpPart(left?5:3,0,lower,lq);
               Vector3f elbow=new Vector3f(left?-6f/16:6f/16,-6f/16,0);
               Vector3f a=new Vector3f(elbow).rotate(uq).add((float)upper[0],(float)upper[1],(float)upper[2]);
               Vector3f b=new Vector3f(elbow).rotate(lq).add((float)lower[0],(float)lower[1],(float)lower[2]);
               if(a.distance(b)>1e-5) throw new AssertionError("elbow disconnected "+action);
            }
            double[] p=new double[3];Quaternionf q=new Quaternionf();pose.lerpPart(1,0,p,q);
            if(p[1]!=65 || Math.abs(q.dot(chest))<0.9999) throw new AssertionError("combat moved physical torso");
         }
      }
   }
}
