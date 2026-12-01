package dev.ragdoll.forge.body;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GaitCadenceTest {
    @Test void fastMovementUsesLongerStridesWithoutFranticCadence() {
        // Vanilla accumulates 0.6 * horizontal metres into walkDist each tick.
        double stepsPerSecond = AnimationFrames.phase((float) (.28 * .6 * 20), 1) / Math.PI;
        assertTrue(stepsPerSecond > 2.5 && stepsPerSecond < 3.5);
        double babySteps = AnimationFrames.phase((float) (.28 * .6 * 20), .5) / Math.PI;
        assertTrue(babySteps < 5, "baby cadence should not double");
    }

    @Test void phaseDependsOnDistanceRatherThanFrameRate() {
        float before = AnimationFrames.phase(20, 1);
        float after = AnimationFrames.phase(21, 1);
        float middle = AnimationFrames.phase(20.5f, 1);
        assertEquals((before + after) / 2, middle, 1e-6);
    }
}
