package dev.ragdoll.nm;

import dev.ragdoll.physics.BipedSize;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BabyFittingTest {
    @Test void babyWalksTurnsAndGetsUpAtItsOwnHeight() {
        NmBody body=NmBody.takeOver(NmBodyTest.nm(),new double[]{.5,64,.5},0,0,0,0,new double[3],NmBodyTest.floor(),BipedSize.BABY);
        try {
            body.startWalking();NmBodyTest.run(body,20,0);
            double[] start=body.hipsMc();
            for(int i=0;i<60;i++) {
                double yaw=Math.min(1,(double)i/40)*Math.PI/2;
                body.walk(Math.sin(yaw),Math.cos(yaw),1.5);body.tick(false);
                assertTrue(body.finite());assertFalse(body.fallen(),"baby fell during curved walk at "+i);
            }
            assertTrue(Math.hypot(body.hipsMc()[0]-start[0],body.hipsMc()[2]-start[2])>.3);
            body.stopWalking();body.shove(null,new double[]{0,0,250},null);
            NmBodyTest.run(body,60,0);
            assertFalse(body.uprightAt(64),"test shove did not knock baby down");
            double[] hips=body.hipsMc();body.startGetUp(new double[]{hips[0],64,hips[2]},0);
            NmBodyTest.run(body,45,0);assertTrue(body.getUpDone());body.finishGetUpAndBalance();
            NmBodyTest.run(body,20,0);assertTrue(body.uprightAt(64),"baby did not recover at baby height");
        } finally {body.destroy();}
    }

    @Test void babyBodyKeepsScaleThroughDeathAndDetachedReload() {
        NmSystem system = NmBodyTest.nm();
        NmBody baby = NmBody.takeOver(system, new double[]{0.5,64,0.5}, 0,0,0,0,
            new double[3], NmBodyTest.floor(), BipedSize.BABY);
        NmBody restored = NmBody.takeOver(system, new double[]{3.5,64,0.5}, 0,0,0,0,
            new double[3], NmBodyTest.floor(), BipedSize.BABY);
        try {
            assertEquals(64.375, baby.hipsMc()[1], 0.02);
            assertTrue(baby.headMc()[1] < 65.1);
            baby.startWalking();
            NmBodyTest.run(baby, 25, 0);
            assertTrue(baby.uprightAt(64));
            assertTrue(baby.severLimb(2));
            NmBodyTest.run(baby, 12, 0);
            double[] pose = baby.renderState();
            restored.restoreDetachedState(baby.severedMask(), baby.saveDetachedState());
            double[] restoredPose = restored.renderState();
            for (int i=14; i<28; i++) assertEquals(pose[i], restoredPose[i], 0.001);
            baby.die(); restored.die();
            NmBodyTest.run(baby, 40, 0); NmBodyTest.run(restored, 40, 0);
            assertEquals(BipedSize.BABY, baby.size());
            assertEquals(12, baby.severedMask());
            assertTrue(baby.finite()); assertTrue(restored.finite());
            assertFalse(baby.shouldGetUp(1));
        } finally { baby.destroy(); restored.destroy(); }
    }

    @Test void babyUsesDistinctNativeBuildAndScaledMass() {
        NmSystem system = NmBodyTest.nm();
        var adult = system.body(BipedSize.ADULT);
        var baby = system.body(BipedSize.BABY);
        assertSame(baby, system.body(BipedSize.BABY));
        assertNotEquals(adult.build(), baby.build());
        assertEquals(adult.scale() * 0.5, baby.scale(), 0.015);
        assertEquals(adult.contactShapes().length, baby.contactShapes().length);
        assertTrue(baby.inverseBodyMass() > adult.inverseBodyMass() * 4);
        assertEquals(0.75, BipedSize.BABY.part(dev.ragdoll.physics.Skeleton.HEAD));
        assertEquals(0.5, BipedSize.BABY.part(1));
    }
}
