package dev.ragdoll.nm;
import dev.ragdoll.physics.BipedSize;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnimationHandoffTest {
    @Test void handoffKeepsPoseAndMotionAtBothSizesWithoutReattachingLimbs() {
        for(var size:BipedSize.values()) {
            NmBody body=NmBody.takeOver(NmBodyTest.nm(),new double[]{.5,64,.5},0,0,0,0,new double[3],NmBodyTest.floor(),size);
            try {
                double[] root=body.toRig(new double[]{.5,64+body.standingHipHeight(),.5});
                double[][] now=McRig.bipedPose(root,0,0,0,0),before=new double[now.length][];
                for(int i=0;i<now.length;i++) {before[i]=now[i].clone();before[i][1]+=.05/size.body;}
                assertTrue(body.takeAnimationPose(now,before,.05f));
                assertEquals(.5,body.hipsMc()[2],.015);
                assertEquals(1,body.motionMc()[2],.15,"animation velocity lost");
                body.shove(null,new double[]{10,0,0},null);
                NmBodyTest.run(body,5,0);assertTrue(body.finite());
                assertTrue(body.severLimb(2));double[] saved=body.saveBodyState();
                assertFalse(body.takeAnimationPose(now,before,.05f));
                assertArrayEquals(saved,body.saveBodyState(),1e-6);
            } finally {body.destroy();}
        }
    }
    @Test void overflowingFloatFrameDoesNotChangeNativeState() {
        NmBody body=NmBodyTest.stand(0);
        try {
            double[][] frame=McRig.bipedPose(body.toRig(body.hipsMc()),0,0,0,0);
            double[] before=body.saveBodyState();
            frame[0][0]=Double.MAX_VALUE;
            assertThrows(IllegalArgumentException.class,()->body.takeAnimationPose(frame,null,.05f));
            assertArrayEquals(before,body.saveBodyState(),1e-6);
        } finally {body.destroy();}
    }
}
