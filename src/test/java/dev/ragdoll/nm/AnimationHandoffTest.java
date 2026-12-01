package dev.ragdoll.nm;
import dev.ragdoll.physics.BipedSize;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class AnimationHandoffTest {
 @Test void clipChangeRetainsIncomingMotionWithoutLaunchingAdultOrBaby() {
  for (var size : BipedSize.values()) {
   NmBody body = NmBody.takeOver(NmBodyTest.nm(), new double[]{.5,64,.5}, 0, 0, 0, 0,
           new double[3], NmBodyTest.floor(), size);
   try {
    double[] root = body.toRig(body.hipsMc());
    var current = McRig.bipedPose(root, 179, Math.PI, 1, 0);
    var previous = McRig.bipedPose(root, -179, 0, 0, -1.5);
    double[] incoming = {.5, 0, 0};
    assertTrue(body.takeLocomotionPose(current, previous, NmBody.DT, incoming));
    assertArrayEquals(incoming, body.motionMc(), .03);
    for (int tick = 0; tick < 8; tick++) {
     body.tick(false);
     assertTrue(body.finite());
     assertTrue(Math.abs(body.motionMc()[1]) < 4, "clip switch generated a launch");
     assertTrue(body.hipsMc()[1] < 64 + 1.5 * size.body, "clip switch flew above standing height");
    }
   } finally {
    body.destroy();
   }
  }
 }

 @Test void anInvalidLocomotionVelocityCannotChangeTheBody() {
  NmBody body = NmBodyTest.stand(0);
  try {
   double[][] frame = McRig.bipedPose(body.toRig(body.hipsMc()), 0, 0, 0, 0);
   double[] before = body.renderState(), velocity = body.motionMc();
   assertThrows(IllegalArgumentException.class,
           () -> body.takeLocomotionPose(frame, frame, NmBody.DT, new double[]{Double.MAX_VALUE, 0, 0}));
   assertArrayEquals(before, body.renderState(), 0);
   assertArrayEquals(velocity, body.motionMc(), 0);
  } finally {
   body.destroy();
  }
 }

 @Test void handoffPreservesMotionAtBothSizes() {
  for(var size:BipedSize.values()) {
   NmBody body=NmBody.takeOver(NmBodyTest.nm(),new double[]{.5,64,.5},0,0,0,0,new double[3],NmBodyTest.floor(),size);
   try {
    double[][] now=McRig.bipedPose(body.toRig(body.hipsMc()),0,0,0,0),previous=new double[now.length][];
    for(int i=0;i<now.length;i++){previous[i]=now[i].clone();previous[i][1]+=.05/size.body;}
    assertTrue(body.takeAnimationPose(now,previous,.05f));
    assertEquals(1,body.motionMc()[2],.15);
    NmBodyTest.run(body,5,0);assertTrue(body.finite());
   }finally{body.destroy();}
  }
 }
 @Test void overflowingVelocityLeavesNativeStateUntouched() {
    NmBody body = NmBodyTest.stand(0);
    try {
        double[][] now = McRig.bipedPose(body.toRig(body.hipsMc()), 0, 0, 0, 0);
        double[][] previous = McRig.bipedPose(body.toRig(body.hipsMc()), 0, 0, 0, 0);
        previous[0][0] += 1;
        double[] before = body.renderState();
        double[] velocity = body.motionMc();
        assertThrows(IllegalArgumentException.class, () -> body.takeAnimationPose(now, previous, Float.MIN_VALUE));
        assertArrayEquals(before, body.renderState(), 0);
        assertArrayEquals(velocity, body.motionMc(), 0);
    } finally {
        body.destroy();
    }
 }
 @Test void invalidCurrentOrPreviousFloatFramesLeaveNativeStateUntouched() {
  NmBody body=NmBodyTest.stand(0);
  try {
   for(boolean previous:new boolean[]{false,true}) {
    double[][] valid=McRig.bipedPose(body.toRig(body.hipsMc()),0,0,0,0);
    double[][] invalid=McRig.bipedPose(body.toRig(body.hipsMc()),0,0,0,0);invalid[0][0]=Double.MAX_VALUE;
    double[] before=body.renderState(),velocity=body.motionMc();
    assertThrows(IllegalArgumentException.class,()->body.takeAnimationPose(previous?valid:invalid,previous?invalid:valid,.05f));
    assertArrayEquals(before,body.renderState(),0);assertArrayEquals(velocity,body.motionMc(),0);
   }
  }finally{body.destroy();}
 }
}
