package dev.ragdoll.nm;

import java.util.Arrays;
import java.util.function.Consumer;

/** Continuous wound severity for the skin, infrequent changes to native joint drives. */
final class LimbInjuryState {
    private static final int LEVELS = 16;
    private static final String[][] MESSAGES = messages();
    private final double[] severity = new double[4];
    private final int[] sent = new int[4];
    private int changed, verify;

    private static String[][] messages() {
        String[] masks = {"ur", "ul", "lr", "ll"};
        String[][] out = new String[masks.length][LEVELS + 1];
        for (int i = 0; i < masks.length; i++) {
            // Legs already have shorter strides. Keep enough drive for a planted
            // foot to support a turn even when both legs have been wounded.
            double limit = i < 2 ? .24 : .10;
            for (int j = 0; j <= LEVELS; j++) {
                out[i][j] = "injury mask=" + masks[i] + " amount=" + (float) (limit * j / LEVELS);
            }
        }
        return out;
    }

    private int level(int limb) {
        return (int) Math.ceil(severity[limb] * LEVELS);
    }

    void set(int limb, double value) {
        if (severity[limb] == value) return;
        severity[limb] = value > 0 ? Math.min(1, value) : 0;
        int bit = 1 << limb;
        if (level(limb) == sent[limb]) changed &= ~bit;
        else changed |= bit;
    }

    void clear() {
        for (int i = 0; i < severity.length; i++) set(i, 0);
    }

    void newAgent() {
        Arrays.fill(sent, 0);
        changed = verify = 0;
        for (int i = 0; i < severity.length; i++) if (severity[i] > 0) changed |= 1 << i;
    }

    boolean active() {
        return severity[0] > 0 || severity[1] > 0 || severity[2] > 0 || severity[3] > 0;
    }

    double[][] pose(double[][] bones, boolean walking) {
        return McRig.injuredPose(bones, severity, walking);
    }

    double walkingScale() {
        return 1 - .4 * Math.max(severity[2], severity[3]);
    }

    boolean pending() {
        return (changed | verify) != 0;
    }

    /** stopAllBehaviours drops queued messages but preserves applied joint injuries.
     * A native task such as an explosion may issue that stop inside the solve itself.
     * Confirm only the affected limbs once the task has finished. */
    void flush(boolean taskRunning, Consumer<String> send) {
        int pending = taskRunning ? changed : changed | verify;
        while (pending != 0) {
            int limb = Integer.numberOfTrailingZeros(pending);
            int bit = 1 << limb;
            int level = level(limb);
            send.accept(MESSAGES[limb][level]);
            sent[limb] = level;
            if (taskRunning) verify |= bit;
            else verify &= ~bit;
            changed &= ~bit;
            pending &= ~bit;
        }
    }
}
