package dev.ragdoll.pose;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import org.joml.Quaternionf;

/**
 * Client-thread history of packed biped transforms. Receive owns a copy so callers may
 * reuse their packet arrays. A tick rotates slots and consumes only the latest packet.
 */
public class PoseBuffer implements PoseSource {
    public static final int LENGTH = Skeleton.PARTS * 7;

    private double[] previous = new double[LENGTH];
    private double[] current = new double[LENGTH];
    private double[] next = new double[LENGTH];
    private boolean pending, interpolating;
    private final Quaternionf target = new Quaternionf();

    public PoseBuffer(double[] first) {
        copy(first, current);
    }

    private static void copy(double[] state, double[] slot) {
        if (state.length != LENGTH) throw new IllegalArgumentException("Unexpected pose length " + state.length);
        System.arraycopy(state, 0, slot, 0, LENGTH);
    }

    public final void receive(double[] state) {
        copy(state, next);
        pending = true;
    }

    public final void advance() {
        // With no new packet both endpoints must be the last published pose.
        interpolating = pending;
        if (!pending) return;
        double[] spare = previous;
        previous = current;
        current = next;
        next = spare;
        pending = false;
    }

    /** Borrowed for bounds checks only. The next tick can recycle the array. */
    public final double[] current() { return current; }

    /** Borrowed to hand an early packet to a newly spawned corpse. */
    public final double[] latest() { return pending ? next : current; }

    @Override public final void lerpPart(int part, float delta, double[] p, Quaternionf q) {
        int i = part * 7;
        if (!interpolating) {
            System.arraycopy(current, i, p, 0, 3);
            rotation(current, i, q);
            return;
        }
        for (int a = i; a < i + 3; a++) p[a - i] = previous[a] + (current[a] - previous[a]) * delta;
        rotation(previous, i, q);
        rotation(current, i, target);
        q.slerp(target, delta);
    }

    private static void rotation(double[] pose, int i, Quaternionf q) {
        q.set((float) pose[i + 3], (float) pose[i + 4], (float) pose[i + 5], (float) pose[i + 6]);
    }
}
