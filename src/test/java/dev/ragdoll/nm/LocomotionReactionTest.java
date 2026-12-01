package dev.ragdoll.nm;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LocomotionReactionTest {
    @Test void walkingSwingsOppositeArmsAndKeepsElbowsConnected() {
        var a = McRig.walkingPose(new double[]{0,0,.75}, 0, 0, 1);
        var b = McRig.walkingPose(new double[]{0,0,.75}, 0, Math.PI, 1);
        assertTrue(Math.abs(a[McRig.R_ARM][3]-b[McRig.R_ARM][3]) > .3);
        assertEquals(-a[McRig.R_ARM][3], a[McRig.L_ARM][3], 1e-6);
        for (var pose : new double[][][]{a,b}) {
            for (int shoulder : new int[]{McRig.L_ARM,McRig.R_ARM}) {
                double length=M.len(M.sub(McRig.BIND[shoulder+1],McRig.BIND[shoulder]));
                assertEquals(length,M.len(M.sub(java.util.Arrays.copyOf(pose[shoulder+1],3),java.util.Arrays.copyOf(pose[shoulder],3))),1e-6);
            }
        }
    }

    @Test void abruptClipChangeCannotLaunchTheBodyDuringLocomotionHandoff() {
        for (var size : BipedSize.values()) {
            var body=NmBody.takeOver(NmBodyTest.nm(),new double[]{.5,64,.5},0,0,0,0,new double[3],NmBodyTest.floor(),size);
            try {
                var root=body.toRig(new double[]{.5,64+body.standingHipHeight(),.5});
                var now=McRig.walkingPose(root,179,Math.PI,1);
                var before=McRig.bipedPose(root,-179,0,0,-1.5);
                assertTrue(body.takeLocomotionPose(now,before,.05f,new double[]{.5,0,0}));
                assertArrayEquals(new double[]{.5,0,0},body.motionMc(),.02);
                for(int tick=0;tick<8;tick++) {
                    body.tick(false);
                    assertTrue(body.finite());
                    assertTrue(Math.abs(body.motionMc()[1]) < 4,"handoff generated a launch");
                    assertTrue(body.hipsMc()[1] < 64+1.5*size.body,"handoff flew above standing height");
                }
            } finally {body.destroy();}
        }
    }

    @Test void reachingUsesSimulatedArmsAndAcceptsHits() {
        var body=NmBodyTest.stand(0);
        try {
            NmBodyTest.run(body,20,0);
            double[] target={.5,65.2,3};
            for(int tick=0;tick<30;tick++) {body.reachAt(target);body.tick(false);}
            assertTrue(body.aiming());
            assertFalse(body.fallen());
            var before=body.renderState();
            body.strikeReach(target);
            body.shove(null,new double[]{15,0,0},null);
            body.tick(false);
            assertTrue(body.finite());
            assertFalse(java.util.Arrays.equals(before,body.renderState()),"physical reach ignored the hit");
            body.reachAt(null);body.tick(false);
            assertFalse(body.aiming());
        } finally {body.destroy();}
    }
}
