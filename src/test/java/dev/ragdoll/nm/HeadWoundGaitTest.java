package dev.ragdoll.nm;

import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;
import static dev.ragdoll.nm.NmBodyTest.*;

/** This scenario consumes the SDK's process-wide reaction RNG: give it a fresh test worker. */
class HeadWoundGaitTest {
    @Test
    void standingWoundedZombieCanStepAfterAHeadHit() {
        NmBody b = stand(0);
        try {
            run(b, 20, 0);
            double[] start = b.hipsMc();
            double[] head = b.headMc();
            int part = b.shot(M.add(head, new double[]{0, 0, 3}), new double[]{0, 0, -60}, 25, 48, true);
            if (part != nm().map[McRig.HEAD_B]) throw new AssertionError("headshot did not hit the head: " + part);
            int uprightMoving = 0;
            int leftFoot = nm().map[McRig.L_FOOT], rightFoot = nm().map[McRig.R_FOOT];
            BodyContacts.Part[] stance = b.contactParts();
            double initialStride = stance[leftFoot].center.z - stance[rightFoot].center.z;
            double strideChange = 0;
            for (int i = 0; i < 15; i++) {
                run(b, 1, 0);
                if (b.balancing() && b.uprightAt(64) && start[2] - b.hipsMc()[2] > 0.10) {
                    uprightMoving++;
                    BodyContacts.Part[] parts = b.contactParts();
                    double stride = parts[leftFoot].center.z - parts[rightFoot].center.z;
                    strideChange = Math.max(strideChange, Math.abs(stride - initialStride));
                }
            }
            if (uprightMoving < 4 || strideChange < 0.08 || b.health != 25) {
                throw new AssertionError("non-lethal headshot did not produce balance steps: " + uprightMoving + ", " + strideChange);
            }
        } finally {
            b.destroy();
        }
    }

}
