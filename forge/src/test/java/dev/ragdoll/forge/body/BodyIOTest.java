package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BodyIOTest {
    @Test
    void packetSuppressionUsesWirePrecisionWithoutHidingPositionChanges() {
        double[] previous = new double[Skeleton.PARTS * 7];
        previous[3] = 1;
        double[] current = previous.clone();
        Net.State sent = new Net.State(1, previous, false, -1, 0);
        assertFalse(PoseUpdates.identical(null, current, false, -1));
        assertTrue(PoseUpdates.identical(sent, current, false, -1));

        current[0] = Math.nextUp(0.0);
        assertFalse(PoseUpdates.identical(sent, current, false, -1));
        current[0] = 0;
        current[3] = Math.nextUp(1.0);
        assertTrue(PoseUpdates.identical(sent, current, false, -1));
        current[3] = Math.nextUp(1.0f);
        assertFalse(PoseUpdates.identical(sent, current, false, -1));

        current[3] = previous[3];
        current[current.length - 1] = 0.1;
        assertFalse(PoseUpdates.identical(sent, current, false, -1));
    }

    @Test
    void combatAndShotChangesAreSentEvenWhenThePoseDoesNotChange() {
        double[] pose = new double[Skeleton.PARTS * 7];
        Net.State sent = new Net.State(1, pose, true, 0, 0);
        assertTrue(PoseUpdates.identical(sent, pose, true, 0));
        assertFalse(PoseUpdates.identical(sent, pose, false, 0));
        assertFalse(PoseUpdates.identical(sent, pose, true, 1));
        assertFalse(PoseUpdates.identical(sent, pose, true, -1));
    }
}

