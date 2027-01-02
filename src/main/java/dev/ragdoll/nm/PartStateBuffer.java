package dev.ragdoll.nm;

import com.sun.jna.Pointer;

import java.util.Arrays;

/**
 * Scratch memory owned by one NmBody. Each read refreshes the complete pose from
 * the current agent. Returned arrays are borrowed and must never enter a snapshot.
 */
final class PartStateBuffer {
    static final int TRANSFORM = 7, STATE = 13;
    private final NmSystem nm;
    final int count;
    final float[] linear = new float[3], angular = new float[3];
    private float[] transforms, states;

    PartStateBuffer(NmSystem nm, int count) {
        this.nm = nm;
        this.count = count;
    }

    float[] read(Pointer agent, String operation) {
        if (transforms == null) transforms = new float[count * TRANSFORM];
        nm.check(nm.lib.nm_agent_get_part_transforms(agent, transforms, count), operation);
        return transforms;
    }

    void readVelocity(Pointer agent, int part) {
        nm.check(nm.lib.nm_agent_get_part_velocity(agent, part, linear, angular), "read part velocity");
    }

    /** Expand the last read into SDK position, rotation, linear and angular velocity slots. */
    float[] withVelocities(Pointer agent) {
        float[] out = copyTransforms();
        for (int i = 0; i < count; i++) {
            readVelocity(agent, i);
            System.arraycopy(linear, 0, out, i * STATE + 7, 3);
            System.arraycopy(angular, 0, out, i * STATE + 10, 3);
        }
        return out;
    }

    /** An interrupted keyframe releases its pose but none of the clip's artificial velocity. */
    float[] stationary() {
        float[] out = copyTransforms();
        for (int i = 0; i < count; i++) Arrays.fill(out, i * STATE + TRANSFORM, (i + 1) * STATE, 0f);
        return out;
    }

    private float[] copyTransforms() {
        if (states == null) states = new float[count * STATE];
        for (int i = 0; i < count; i++) System.arraycopy(transforms, i * TRANSFORM, states, i * STATE, TRANSFORM);
        return states;
    }
}
