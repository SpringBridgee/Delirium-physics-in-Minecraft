package dev.ragdoll.nm;

import com.sun.jna.Pointer;
import dev.ragdoll.pose.M;

/** Bridge between a hit on the rendered skin and the injuredOnGround task's part-local metres. */
final class GroundInjury {
    private GroundInjury() {}

    static boolean start(NmSystem nm, Pointer agent, Pointer world, float scale, int renderPart, double[] point) {
        String message = "injuredOnGround start=true";
        if (point != null && renderPart >= 0 && renderPart < McRig.PART_BONE.length) {
            int part = nm.map[McRig.PART_BONE[renderPart]];
            if (part >= 0) {
                float[] position = new float[3], rotation = new float[4];
                nm.check(nm.lib.nm_agent_get_part_transform(agent, part, position, rotation), "ground wound frame");
                double[] offset = {point[0] - position[0], point[1] - position[1], point[2] - position[2]};
                double[] q = {rotation[0], rotation[1], rotation[2], rotation[3]};
                double[] local = M.mul(M.rot(M.qConj(q), offset), 1.0 / scale);
                if (M.len(local) < 1.5) {
                    message += " numInjuries=1 injury1Component=" + part
                            + " injury1LocalPosition=" + local[0] + "," + local[1] + "," + local[2];
                }
            }
        }
        // A running shot task can re-enable balance or replace the reach on the next native frame.
        nm.check(nm.lib.nm_agent_task_stop(agent), "end the preceding hit");
        nm.check(nm.lib.nm_msg_send_text(agent, world, "stopAllBehaviours"), "release standing balance");
        return nm.lib.nm_msg_send_text(agent, world, message) >= 0;
    }

    static void stop(NmSystem nm, Pointer agent, Pointer world) {
        // The extra also starts headLook and pedalLegs. Release these on revival.
        nm.check(nm.lib.nm_msg_send_text(agent, world, "stopAllBehaviours"), "release the ground injury");
    }
}
