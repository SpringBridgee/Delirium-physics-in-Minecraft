package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LimbInjuryStateTest {
    @Test
    void mapsTheFourSidesAndSendsOnlyTheChanges() {
        var state = new LimbInjuryState();
        var sent = new ArrayList<String>();
        state.newAgent();
        assertFalse(state.pending());
        for (int i = 0; i < 4; i++) state.set(i, 1);
        state.flush(false, sent::add);
        assertEquals(List.of("injury mask=ur amount=0.24", "injury mask=ul amount=0.24",
                "injury mask=lr amount=0.1", "injury mask=ll amount=0.1"), sent);
        assertEquals(.6, state.walkingScale(), 1e-7);
        sent.clear();
        for (int remaining = 1199; remaining >= 0; remaining--) {
            state.set(0, remaining / 1200.0);
            if (state.pending()) state.flush(false, sent::add);
        }
        assertEquals(16, sent.size(), "should send once per recovery level, including healing");
        assertEquals("injury mask=ur amount=0.0", sent.get(15));
        assertFalse(state.pending());
        state.newAgent();
        sent.clear();
        state.flush(false, sent::add);
        assertEquals(List.of("injury mask=ul amount=0.24", "injury mask=lr amount=0.1",
                "injury mask=ll amount=0.1"), sent);
        state.clear();
        sent.clear();
        state.flush(false, sent::add);
        assertEquals(List.of("injury mask=ul amount=0.0", "injury mask=lr amount=0.0",
                "injury mask=ll amount=0.0"), sent);
        assertFalse(state.active());
        assertFalse(state.pending());
        assertEquals(1, state.walkingScale());
    }

    @Test
    void aTaskThatCanClearTheNativeQueueNeedsOneConfirmationAfterItEnds() {
        var state = new LimbInjuryState();
        var sent = new ArrayList<String>();
        state.set(0, .5);
        state.flush(true, sent::add);
        for (int i = 0; i < 20; i++) state.flush(true, sent::add);
        assertEquals(List.of("injury mask=ur amount=0.12"), sent);
        state.clear();
        state.flush(true, sent::add);
        state.flush(false, sent::add);
        state.flush(false, sent::add);
        assertEquals(List.of("injury mask=ur amount=0.12", "injury mask=ur amount=0.0",
                "injury mask=ur amount=0.0"), sent);
        assertFalse(state.pending());
    }

    @Test
    void onlyTheInjuredWristLagsOnTheNewRigAfterStopAllBehaviours() {
        var healthy = reachAfterLanding(-1);
        var right = reachAfterLanding(0);
        var left = reachAfterLanding(1);
        assertTrue(right[McRig.R_HAND][2] < healthy[McRig.R_HAND][2] - .005);
        assertTrue(left[McRig.L_HAND][2] < healthy[McRig.L_HAND][2] - .005);
        assertTrue(right[McRig.R_HAND][2] < left[McRig.R_HAND][2]);
        assertTrue(left[McRig.L_HAND][2] < right[McRig.L_HAND][2]);
    }

    private static double[][] reachAfterLanding(int injuredArm) {
        var b = NmBodyTest.stand(0);
        try {
            NmBodyTest.run(b, 15, 0);
            if (injuredArm >= 0) b.setLimbInjury(injuredArm, 1);
            b.tick(false);
            b.startNavigationLanding();
            for (int i = 0; i < 5; i++) {
                b.guideNavigationLanding(new double[]{.5, 64, .5}, 0);
                b.tick(false);
            }
            assertFalse(b.navigationLanding());
            NmBodyTest.run(b, 15, 0);
            b.startWalking(); // task_balance issues stopAllBehaviours.
            for (int i = 0; i < 4; i++) {
                b.reachAt(new double[]{.5, 65.3, 3.5});
                b.requestPartial(null);
                b.tick(false);
            }
            return b.poseForAnimation(); // Raw physical bones before any skin adjustment.
        } finally {
            b.destroy();
        }
    }

    @Test
    void woundedLegsKeepSupportingTheWalkerThroughABalanceRestartAndRigRebuild() {
        var b = NmBodyTest.stand(0);
        try {
            NmBodyTest.run(b, 15, 0);
            for (int limb = 0; limb < 4; limb++) b.setLimbInjury(limb, 1);
            b.startWalking();
            for (int i = 0; i < 40; i++) {
                b.walkForward(0, 1, 1.4);
                b.requestPartial(null);
                b.tick(false);
                assertTrue(b.finite() && !b.fallen(), "injury alone toppled a walking biped");
            }
            assertTrue(b.hipsMc()[2] > 1.4, "double leg wounds blocked movement");
            b.stopWalking();
            b.startNavigationLanding();
            double[] feet = {.5, 64, b.hipsMc()[2]};
            for (int i = 0; i < 5; i++) {
                b.guideNavigationLanding(feet, 0);
                b.tick(false);
            }
            assertFalse(b.navigationLanding());
            b.startWalking();
            NmBodyTest.run(b, 10, 0);
            assertTrue(b.balancing() && !b.fallen());
            b.die();
            NmBodyTest.run(b, 4, 0);
            assertEquals(NmBody.Phase.DEAD, b.phase);
        } finally {
            b.destroy();
        }
    }
}
