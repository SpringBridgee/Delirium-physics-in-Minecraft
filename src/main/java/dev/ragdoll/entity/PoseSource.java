package dev.ragdoll.entity;

import dev.ragdoll.physics.BipedSize;
import org.joml.Quaternionf;

/** Interpolated world transforms and proportions of a biped's render parts. */
public interface PoseSource {
    /** tOut = world translation, qOut = world rotation of part (L space -> world). */
    void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut);

    default BipedSize size() { return BipedSize.ADULT; }

    /** The same packed part transforms are used for drawing and projectile contacts. */
    static PoseSource fromState(double[] state, BipedSize size) {
        return sized((part, delta, p, q) -> {
            int o = part * 7;
            System.arraycopy(state, o, p, 0, 3);
            q.set((float) state[o+3], (float) state[o+4], (float) state[o+5], (float) state[o+6]);
        }, size);
    }

    static PoseSource sized(PoseSource pose, BipedSize size) {
        if (pose.size() == size) return pose;
        return new PoseSource() {
            @Override public BipedSize size() { return size; }

            @Override public void lerpPart(int part, float delta, double[] t, Quaternionf q) {
                pose.lerpPart(part, delta, t, q);
            }
        };
    }
}
