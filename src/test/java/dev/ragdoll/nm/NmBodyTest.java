package dev.ragdoll.nm;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class NmBodyTest {
    /** The config folder with the SDK library and any optional local export. */
    static final Path CFG = Path.of(System.getenv().getOrDefault("ACTIVERAGDOLL_CONFIG", "run/config/activeragdoll")).toAbsolutePath();

    static List<double[]> floor() {
        List<double[]> boxes = new ArrayList<>();
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) boxes.add(new double[]{x, 63, z, x + 1, 64, z + 1});
        return boxes;
    }

    static NmSystem nm() {
        NmSystem s = NmSystem.get(CFG);
        return s;
    }

    static NmBody stand(double yaw) {
        NmBody b = NmBody.takeOver(nm(), new double[]{0.5, 64, 0.5}, yaw, 0, 0, 0, new double[]{0, 0, 0}, floor());
        b.shove(null, new double[]{0, 0, 0}, null); // starts the balance task with no push
        return b;
    }

    static String line(NmBody b) {
        double[] h = b.hipsMc(), hd = b.headMc();
        return String.format("t=%3d hips=(%.2f,%.2f,%.2f) head.y=%.2f bal=%s fallen=%s settled=%s task=%s fb=[%s]",
                b.ticks, h[0], h[1], h[2], hd[1], b.balancing(), b.fallen(), b.settledStanding(), b.taskRunning(), b.feedback());
    }

    static void run(NmBody b, int ticks, int every) {
        for (int i = 0; i < ticks; i++) {
            b.tick();
            if (!b.finite()) throw new AssertionError("NaN");
            if (every > 0 && b.ticks % every == 0) System.out.println(line(b));
        }
    }

    @Test
    void setup() {
        NmSystem s = nm();
        System.out.println("NM version " + s.lib.nm_version() + " scale " + s.scale + " tune " + s.tuneResult + "/3 in " + s.tuneMillis + " ms");
        System.out.println("rig check: " + s.rigReport());
        StringBuilder sb = new StringBuilder("map:");
        for (int i = 0; i < McRig.BONES; i++) sb.append(' ').append(McRig.NAMES[i]).append('=').append(s.map[i]);
        System.out.println(sb);
        float[] m = new float[1], r = new float[1], h = new float[1];
        int[] p = new int[1];
        byte[] name = new byte[64];
        for (int i = 0; i < 21; i++) {
            s.lib.nm_build_part_info(s.build, i, m, r, h, p);
            s.lib.nm_part_name(i, name, name.length);
            System.out.printf("  part %2d %-14s mass %5.1f radius %.3f half %.3f parent %d%n", i, NmSystem.cstr(name), m[0], r[0], h[0], p[0]);
        }
        System.out.println("weight " + s.lib.nm_build_get_weight(s.build));
    }

    @Test
    void stands() {
        NmBody b = stand(0);
        System.out.println("[stand] check: " + b.check());
        run(b, 100, 20);
        double[] h = b.hipsMc();
        b.destroy();
        if (h[1] < 64.5) throw new AssertionError("did not stand: hips " + h[1]);
    }

    @Test
    void standingArmsHangNaturallyAndReleaseOnAShove() {
        NmBody b = stand(0);
        try {
            run(b, 70, 0);
            if (!b.idleArmsReady()) throw new AssertionError("arms never settled");
            double[] state = b.renderState();
            int chest = Skeleton.BODY * 7 + 3;
            double[] inverseChest = M.qConj(Arrays.copyOfRange(state, chest, chest + 4));
            for (int part : new int[]{Skeleton.L_LARM, Skeleton.R_LARM}) {
                int offset = part * 7 + 3;
                double[] local = M.qMul(inverseChest, Arrays.copyOfRange(state, offset, offset + 4));
                double[] down = M.rot(local, new double[]{0, -1, 0});
                double[] forward = M.rot(local, new double[]{0, 0, -1});
                if (down[1] > -0.9 || Math.abs(down[0]) > 0.18 || forward[2] > -0.85) {
                    throw new AssertionError("idle forearm is spread or twisted sideways: " + part);
                }
            }
            b.shove(null, new double[]{60, 0, 0}, null);
            b.tick();
            if (b.idleArmsReady()) throw new AssertionError("idle arm guidance persisted into a stagger");
        } finally {
            b.destroy();
        }
    }

    static String outcome(NmBody b, int ticks) {
        boolean fell = false;
        double[] h0 = b.hipsMc();
        for (int i = 0; i < ticks; i++) { b.tick(); fell |= b.fallen(); }
        double[] h1 = b.hipsMc();
        return String.format("%s moved %.2f", fell ? "FELL" : "kept its feet", Math.hypot(h1[0] - h0[0], h1[2] - h0[2]));
    }

    @Test
    void balanceExperiment() {
        nm().lib.nm_set_step_limit(0);
        for (String kind : new String[]{"blocks", "plane"}) {
            for (double push : new double[]{0, 30, 60, 100, 150, 200}) {
                NmBody b = NmBody.takeOver(nm(), new double[]{0.5, 64, 0.5}, 0, 0, 0, 0, new double[]{0, 0, 0},
                        kind.equals("blocks") ? floor() : List.of());
                if (kind.equals("plane")) b.addFloor(64);
                b.shove(null, new double[]{0, 0, 0}, null);
                for (int i = 0; i < 30; i++) b.tick();
                if (push > 0) b.shove(null, new double[]{push, 0, 0}, null);
                System.out.printf("floor=%-6s push %3.0f: %s  check=[%s]%n", kind, push, outcome(b, 100), b.check());
                b.destroy();
            }
        }
    }

    @Test
    void scaleDebug() throws Exception {
        NmBody b = stand(0);
        run(b, 30, 0);
        java.lang.reflect.Field fa = NmBody.class.getDeclaredField("agent");
        fa.setAccessible(true);
        com.sun.jna.Pointer a = (com.sun.jna.Pointer) fa.get(b);
        float[] t = new float[21 * 7];
        nm().lib.nm_agent_get_part_transforms(a, t, 21);
        System.out.printf("part z (NM local): pelvis %.3f  footL %.3f  head %.3f  thighL %.3f%n", t[2], t[3 * 7 + 2], t[12 * 7 + 2], t[7 + 2]);
        double[] h = b.hipsMc(), hd = b.headMc();
        System.out.printf("rig pose (MC): hips %.3f head %.3f (MC model: hips 0.75, head bone 1.625 above feet)%n", h[1] - 64, hd[1] - 64);
        float[] com = new float[3], v = new float[3];
        nm().lib.nm_agent_get_com(a, com, v);
        System.out.printf("com z %.3f%n", com[2]);
        b.destroy();
    }

    @Test
    void shoveStaggers() {
        NmBody b = stand(0);
        run(b, 30, 0);
        double[] h0 = b.hipsMc();
        System.out.println("[shove 60 N s at the chest along +x]");
        b.shove(null, new double[]{60, 0, 0}, null);
        run(b, 80, 5);
        double[] h1 = b.hipsMc();
        System.out.printf("[shove] moved %.2f blocks, fallen=%s%n", h1[0] - h0[0], b.fallen());
        b.destroy();
    }

    @Test
    void bigShoveFallsAndGetsUp() {
        NmBody b = stand(0);
        run(b, 30, 0);
        System.out.println("[shove 250]");
        b.shove(null, new double[]{0, 0, 250}, null);
        boolean down = false;
        for (int i = 0; i < 400; i++) {
            run(b, 1, 10);
            if (b.fallen()) down = true;
            if (b.shouldGetUp(1.0f)) { b.startGetUp(); System.out.println("-> get up (" + b.getUpName() + ") " + line(b)); }
            if (b.getUpDone()) { System.out.println("-> get-up clip done " + line(b)); break; }
        }
        double[] h = b.hipsMc();
        b.destroy();
        if (!down) throw new AssertionError("did not fall");
        if (h[1] < 64.55) throw new AssertionError("not standing after get-up: hips " + h[1]);
    }

    /** A player-sized box walking at 4.3 blocks/s into the body from behind, then on through where it stood. */
    static double walkInto(NmBody b, double speed) {
        double[] h0 = b.hipsMc();
        double z = h0[2] - 1.2;
        for (int i = 0; i < 40; i++) {
            if (i < 20) z += speed / 20;
            b.setMovers(List.of(new double[]{h0[0] + 0.05, 64.9, z, 0.3, 0.9, 0.3, 0, 0, i < 20 ? speed : 0}));
            b.tick();
            if (i % 5 == 4) System.out.println("  box z " + String.format("%.2f ", z) + line(b));
        }
        b.setMovers(List.of());
        double[] h1 = b.hipsMc();
        return Math.hypot(h1[0] - h0[0], h1[2] - h0[2]);
    }

    @Test
    void playerWalksIntoIt() {
        NmBody b = stand(0);
        run(b, 30, 0);
        double moved = walkInto(b, 4.3);
        System.out.printf("[standing] moved %.2f, fallen %s%n", moved, b.fallen());
        b.destroy();
        NmBody c = stand(0);
        run(c, 30, 0);
        c.die();
        run(c, 60, 0);
        double movedC = walkInto(c, 4.3);
        System.out.printf("[corpse] moved %.2f%n", movedC);
        c.destroy();
        if (moved < 0.2) throw new AssertionError("walking into it didn't push it");
        if (movedC < 0.1) throw new AssertionError("walking into a corpse didn't push it");
    }

    /** Both sources must go from the floor to the standing bind pose, on the front and back. */
    @Test
    void getUpFramesMatchTheActiveProfile() {
        GetUpClips c = nm().clips;
        if (nm().standalone && c != null && !c.captured()) throw new AssertionError("standalone loaded local clips");
        for (int k = 0; k < 2; k++) {
            double[][][] f;
            if (c != null) {
                f = c.frames[k];
            } else {
                f = new double[21][][];
                for (int i = 0; i < f.length; i++) {
                    f[i] = McRig.getUpPose(k == 0, i / 20.0, new double[]{0,0}, 0, 0);
                }
            }
            for (int i = 0; i < f.length; i += Math.max(1, f.length / 8)) report(f[i], i);
            report(f[f.length - 1], f.length - 1);
            double[][] e = f[f.length - 1];
            if (Math.abs(e[McRig.HEAD_B][2] - McRig.BIND[McRig.HEAD_B][2]) > 0.02) throw new AssertionError("end not standing");
            if (f[0][McRig.HEAD_B][2] > 0.8) throw new AssertionError("start not lying: head " + f[0][McRig.HEAD_B][2]);
        }
    }

    static void report(double[][] b, int i) {
        double low = 1e9;
        for (int j = 0; j < McRig.BONES; j++) low = Math.min(low, b[j][2] - McRig.THICK[j]);
        System.out.printf("  f%2d hips (%.2f %.2f %.2f) head z %.2f hands z %.2f %.2f feet z %.2f %.2f low %.2f%n", i,
                b[0][0], b[0][1], b[0][2], b[McRig.HEAD_B][2], b[McRig.L_HAND][2], b[McRig.R_HAND][2],
                b[McRig.L_FOOT][2], b[McRig.R_FOOT][2], low);
    }

    /** A body that gets up by itself (the dummy's path): does it stay up afterwards? */
    @Test
    void shotDownGetsUpAndStays() {
        NmBody b = stand(0);
        run(b, 30, 0);
        double[] chest = b.chestMc();
        b.shot(new double[]{chest[0], chest[1], chest[2] + 3}, new double[]{0, 0, -60}, 60, 60);
        int getups = 0;
        for (int i = 0; i < 600; i++) {
            b.tick();
            if (b.shouldGetUp(1.0f)) { getups++; b.startGetUp(); System.out.println("-> get up #" + getups + " (" + b.getUpName() + ") " + line(b)); }
            if (b.getUpDone()) { System.out.println("-> clip done " + line(b)); b.finishGetUpAndBalance(); }
            if (b.ticks % 20 == 0) System.out.println(line(b));
        }
        b.destroy();
        if (getups > 1) throw new AssertionError("fell again after getting up: " + getups + " get-ups");
    }

    @Test
    void twoMovingBodiesCollideWithoutPassingThroughEachOther() {
        NmBody a = NmBody.takeOver(nm(), new double[]{0.5, 64, -0.35}, 0, 0, 0, 0,
                new double[]{0, 0, 2.8}, floor());
        NmBody b = NmBody.takeOver(nm(), new double[]{0.5, 64, 0.55}, 180, 0, 0, 0,
                new double[]{0, 0, -2.8}, floor());
        try {
            a.startWalking();
            b.startWalking();
            boolean met = false;
            boolean hardImpact = false;
            for (int i = 0; i < 16; i++) {
                BodyContacts.resolve(List.of(a, b));
                if (a.hasPendingBodyContact() != b.hasPendingBodyContact()) {
                    throw new AssertionError("contact pushed only one body");
                }
                met |= a.hasPendingBodyContact();
                hardImpact |= a.hasPendingBodyImpact() && b.hasPendingBodyImpact();
                run(a, 1, 0);
                run(b, 1, 0);
                if (a.hipsMc()[2] > b.hipsMc()[2]) throw new AssertionError("the bodies passed through each other");
            }
            if (!met || !hardImpact) throw new AssertionError("fast, front-facing bodies did not register an impact");
        } finally {
            a.destroy();
            b.destroy();
        }
    }

    @Test
    void crowdContactsStillPushWithoutTakingOverWalking() {
        NmBody a = stand(0), b = NmBody.takeOver(nm(), new double[]{0.85, 64, 0.5}, 0, 0, 0, 0, new double[3], floor());
        try {
            b.startWalking();
            BodyContacts.resolve(List.of(a, b));
            if (!a.hasPendingBodyContact() || !b.hasPendingBodyContact()) {
                throw new AssertionError("the close bodies did not register physical contact");
            }
            if (a.hasPendingBodyImpact() || b.hasPendingBodyImpact()) {
                throw new AssertionError("ordinary crowd contact interrupted navigation");
            }
        } finally {
            a.destroy();
            b.destroy();
        }
    }

    @Test
    void walkingBodyCanMoveARestingCorpse() {
        NmBody corpse = stand(0);
        try {
            corpse.die();
            run(corpse, 70, 0);
            double[] start = corpse.hipsMc();
            NmBody walker = NmBody.takeOver(nm(), new double[]{start[0] - 1, 64, start[2]}, -90, 0, 0, 0,
                    new double[]{3.2, 0, 0}, floor());
            try {
                walker.startWalking();
                boolean met = false;
                double travel = 0;
                for (int i = 0; i < 35; i++) {
                    walker.walk(1, 0, 2.4);
                    BodyContacts.resolve(List.of(walker, corpse));
                    met |= corpse.hasPendingBodyContact();
                    run(walker, 1, 0);
                    run(corpse, 1, 0);
                    travel = Math.max(travel, corpse.hipsMc()[0] - start[0]);
                }
                // A shin grazing a body lying on the floor only moves it a few centimetres.
                if (!met || travel < 0.035) throw new AssertionError("corpse did not move: " + travel);
                if (corpse.phase != NmBody.Phase.DEAD || corpse.taskRunning()) {
                    throw new AssertionError("collision revived the corpse");
                }
            } finally {
                walker.destroy();
            }
        } finally {
            corpse.destroy();
        }
    }

    @Test
    void zombieBurnsThenExtinguishes() {
        NmBody b = NmBody.takeOver(nm(), new double[]{0.5, 64, 0.5}, 0, 0, 0, -1.4,
                new double[]{0, 0, 0}, floor());
        try {
            b.setBurning(true);
            run(b, 15, 0);
            if (!b.taskRunning()) throw new AssertionError("burning task stopped early");
            b.health = 180;
            b.setBurning(false);
            run(b, 80, 0);
            if (b.taskRunning()) throw new AssertionError("fire task outlived extinguishing");
        } finally {
            b.destroy();
        }
    }

    @Test
    void burningCorpseStopsItsFireTask() {
        NmBody b = stand(0);
        try {
            b.setBurning(true);
            run(b, 12, 0);
            if (!b.taskRunning()) throw new AssertionError("fire did not start");
            b.die();
            run(b, 60, 0);
            if (b.taskRunning() || b.phase != NmBody.Phase.DEAD || !b.movingSlowly(0.5)) {
                throw new AssertionError("corpse was still reacting to fire");
            }
        } finally {
            b.destroy();
        }
    }

    @Test
    void livingGetUpDurationFollowsHealthRatio() {
        double[] health = {200, 100, 20};
        int[] expectedTicks = {30, 32, 34};
        for (int i = 0; i < health.length; i++) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                b.shove(null, new double[]{0, 0, 250}, null);
                run(b, 45, 0);
                if (!b.fallen()) throw new AssertionError("test body stayed standing");
                b.updateLivingHealth(health[i]);
                double[] hips = b.hipsMc();
                b.startGetUp(new double[]{hips[0], 64, hips[2]});
                int elapsed = 0;
                while (!b.getUpDone() && elapsed < 120) {
                    run(b, 1, 0);
                    elapsed++;
                    if (elapsed == 20) b.updateLivingHealth(200); // healing doesn't speed up an ongoing rise
                }
                if (elapsed != expectedTicks[i]) {
                    throw new AssertionError("health " + health[i] + " took " + elapsed + " ticks");
                }
                double[] before = b.renderState();
                b.finishGetUpAndBalance();
                assertPoseContinuous(before, b.renderState());
                run(b, 10, 0);
                if (!b.uprightAt(64)) throw new AssertionError("delayed get-up failed to finish upright");
            } finally {
                b.destroy();
            }
        }
    }

    private static void assertPoseContinuous(double[] before, double[] after) {
        for (int i = 0; i < before.length; i += 7) {
            double delta = 0, dot = 0;
            for (int j = 0; j < 3; j++) delta += Math.pow(before[i + j] - after[i + j], 2);
            for (int j = 3; j < 7; j++) dot += before[i + j] * after[i + j];
            if (delta > .02 * .02 || Math.abs(dot) < .999)
                throw new AssertionError("snapped to the end frame at part " + i / 7);
        }
    }

    @Test
    void groundedTwitchingDoesNotBlockGetUp() {
        NmBody b = stand(0);
        try {
            run(b, 20, 0);
            b.shove(null, new double[]{0, 0, 240}, null);
            run(b, 65, 0);
            if (b.uprightAt(64)) throw new AssertionError("test body did not fall");
            int wait = 20;
            boolean ready = false;
            for (int i = 0; i < 70; i++) {
                b.tick();
                // Keep changing the facing of the motion, as when a grounded body's limbs keep kicking.
                double[] v = b.motionMc();
                b.kick(new double[]{(i % 2 == 0 ? 1.1 : -1.1) - v[0], -v[1], -v[2]});
                if (b.movingSlowly(0.75)) throw new AssertionError("test body isn't twitching");
                if (!b.readyToGetUp(64, wait)) continue;
                if (i < wait) throw new AssertionError("body rose without its recovery wait");
                ready = true;
                break;
            }
            if (!ready) throw new AssertionError("movement in place blocked get-up indefinitely");
            double[] hips = b.hipsMc();
            b.startGetUp(new double[]{hips[0], 64, hips[2]});
            run(b, 44, 0);
            if (!b.getUpDone()) throw new AssertionError("a grounded body could not finish the get-up");
        } finally {
            b.destroy();
        }
    }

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

    @Test
    void weakLivingBodyCanGetUpAfterAnArrow() {
        NmBody b = stand(0);
        try {
            run(b, 20, 0);
            double[] chest = b.chestMc();
            b.shot(M.add(chest, new double[]{0, 0, 2}), new double[]{0, 0, -40}, 25, 60);
            for (int i = 0; i < 140; i++) {
                run(b, 1, 0);
                if (!b.shouldGetUp(1.0f)) continue;
                b.startGetUp(new double[]{b.hipsMc()[0], 64, b.hipsMc()[2]});
                run(b, 15, 0); // interrupt during the weight shift
                if (b.interruptGetUpForHit()) throw new AssertionError("the early get-up had not reached its feet");
                if (b.phase != NmBody.Phase.ACTIVE) throw new AssertionError("get-up stayed keyframed");
                double[] before = b.hipsMc();
                b.shove(null, new double[]{100, 0, 0}, null);
                run(b, 12, 0);
                if (b.hipsMc()[0] - before[0] < 0.15) throw new AssertionError("hit did not move the rising body");
                return;
            }
            throw new AssertionError("the living, low-health body never got up");
        } finally {
            b.destroy();
        }
    }

    @Test
    void hitNearEndOfGetUpStaggersWithoutWeakLegs() {
        for (int direction : new int[]{-1, 1}) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                b.shove(null, new double[]{0, 0, direction * 250}, null);
                run(b, 45, 0);
                if (!b.fallen()) throw new AssertionError("test body stayed standing");
                double[] hips = b.hipsMc();
                b.startGetUp(new double[]{hips[0], 64, hips[2]}, 0);
                run(b, 34, 0); // 34 of 36 ticks
                if (!b.interruptGetUpForHit()) throw new AssertionError("upright get-up did not resume balance: " + line(b));
                double[] chest = b.chestMc();
                b.shot(M.add(chest, new double[]{3, 0, 0}), new double[]{-1, 0, 0}, 160, 42, true);
                double x = b.hipsMc()[0], travel = 0;
                for (int i = 0; i < 26; i++) {
                    run(b, 1, 0);
                    travel = Math.max(travel, x - b.hipsMc()[0]);
                    if (b.fallen()) throw new AssertionError("light hit collapsed the standing legs: " + line(b));
                }
                if (travel < 0.08 || !b.uprightAt(64)) throw new AssertionError("hit did not produce an upright stagger");
            } finally {
                b.destroy();
            }
        }
    }

    @Test
    void highFallAndCatchFallLandOnTheFloor() {
        NmBody b = NmBody.takeOver(nm(), new double[]{0.5, 70, 0.5}, 0, 0, 0, -1.4,
                new double[]{0, -6, 0}, floor());
        try {
            b.startHighFall();
            run(b, 10, 0);
            if (b.hipsMc()[1] > 68) throw new AssertionError("takeover lost the downward momentum");
            b.catchFall();
            run(b, 40, 0);
            double height = b.hipsMc()[1];
            if (height < 63.7 || height > 65) throw new AssertionError("body did not land: " + height);
        } finally {
            b.destroy();
        }
    }

    @Test
    void fastFallCannotTunnelThroughAThinPlatform() {
        List<double[]> platform = List.of(new double[]{-16, 64, -16, 16, 64.125, 16});
        NmBody b = NmBody.takeOver(nm(), new double[]{0.5, 69.5, 0.5}, 0, 0, 0, -1.4,
                new double[]{0, -55, 0}, List.of());
        try {
            b.startHighFall();
            b.catchFall();
            b.die();
            for (int i = 0; i < 40; i++) {
                double[] motion = b.motionMc();
                if (b.hipsMc()[1] - 2.5 + Math.min(0, motion[1] * NmBody.DT) <= 64.125) {
                    b.setTerrain(platform);
                    b.setFallTerrain(platform, motion);
                }
                run(b, 1, 0);
                if (b.hipsMc()[1] < 64.125) throw new AssertionError("passed below the platform at tick " + i);
            }
            double y = b.hipsMc()[1];
            if (y < 64.125 || y > 65.125) throw new AssertionError("corpse escaped the platform: " + y);
        } finally {
            b.destroy();
        }
    }

    @Test
    void reachesForAndHoldsALedge() {
        List<double[]> terrain = new ArrayList<>();
        for (double[] b : floor()) terrain.add(new double[]{b[0], 59, b[2], b[3], 60, b[5]});
        for (int z = -2; z < 3; z++) {
            for (int y = 64; y < 66; y++) terrain.add(new double[]{-1, y, z, 0, y + 1, z + 1});
        }
        NmBody b = NmBody.takeOver(nm(), new double[]{0.39, 64.65, 0.5}, 90, 0, 0, -1.4,
                new double[]{0, -7, 0}, terrain);
        try {
            b.grab(new double[]{0, 66, 0.70}, new double[]{0, 66, 0.30}, new double[]{1, 0, 0}, 3);
            boolean held = false;
            for (int i = 0; i < 20; i++) {
                run(b, 1, 0);
                held |= b.grabbed();
            }
            if (!held) throw new AssertionError("no native hand-attachment feedback");
            if (b.hipsMc()[1] < 64.25) throw new AssertionError("body did not hang: " + b.hipsMc()[1]);
            b.releaseGrab();
            b.startHighFall();
            run(b, 50, 0);
            double height = b.hipsMc()[1];
            if (height > 61) throw new AssertionError("body did not release the ledge: " + height);
        } finally {
            b.destroy();
        }
    }

    @Test
    void bracesForAndRegistersVehicleContact() {
        NmBody b = stand(0);
        try {
            run(b, 20, 0);
            b.startBrace();
            double damage = 0;
            for (int i = 0; i < 17; i++) {
                double z = 3.1 - i * 0.36;
                double[] center = {0.5, 64.35, z};
                b.setHostMovers(List.of(), new double[]{0.5, 64.35, z, 0.49, 0.35, 0.49, 0, 0, -7.2}, true);
                if (i < 7) b.controlBrace(center, new double[]{0, 0, -1}, new double[]{0.5, 64.8, 0.5});
                run(b, 1, 0);
                damage += b.vehicleImpact(3);
            }
            System.out.println("native cart damage: " + damage);
            if (damage <= 0) throw new AssertionError("no damage from a moving vehicle box");
        } finally {
            b.destroy();
        }
    }

    @Test
    void navigationJumpMovesTheExistingPhysicalPose() {
        NmBody b = stand(0);
        try {
            run(b, 15, 0);
            b.walk(0, 1, 2);
            run(b, 8, 0);
            double[] hips = b.hipsMc();
            double[] before = b.renderState();
            double[] jump = {0, 0.42, 0.10};
            b.followNavigation(M.add(hips, jump), new double[]{0, 8.4, 2});
            double[] after = b.renderState();
            for (int i = 0; i < after.length; i += 7) {
                for (int a = 0; a < 3; a++) {
                    if (Math.abs(after[i + a] - before[i + a] - jump[a]) > 1e-4) {
                        throw new AssertionError("navigation jump displaced a limb from its pose");
                    }
                }
                double dot = 0;
                for (int a = 3; a < 7; a++) dot += after[i + a] * before[i + a];
                if (Math.abs(dot) < 0.9999) throw new AssertionError("navigation jump changed limb rotation");
            }
            run(b, 4, 0);
        } finally {
            b.destroy();
        }
    }

    @Test
    void physicsWalkingFollowsStick() {
        NmBody b = stand(0);
        try {
            run(b, 15, 0);
            double[] start = b.hipsMc();
            b.startWalking();
            for (int i = 0; i < 35; i++) {
                b.walk(0, 1, 2.0);
                run(b, 1, 0);
                if (i % 5 == 4) System.out.println(line(b));
            }
            b.stopWalking();
            double[] end = b.hipsMc();
            if (end[2] - start[2] < 1.4 || b.fallen()) throw new AssertionError("stick did not produce a standing walk");
        } finally {
            b.destroy();
        }
    }

    static double facingDeg(NmBody b, double x, double z) {
        double[] f = b.facingMc();
        return Math.toDegrees(Math.acos(M.clamp((f[0] * x + f[1] * z) / Math.hypot(x, z), -1, 1)));
    }

    static void turnsInPlace(double x, double z, String name) {
        NmBody b = stand(0);
        try {
            run(b, 30, 0);
            double[] h = b.hipsMc();
            System.out.printf("[%s] start off by %.0f deg%n", name, facingDeg(b, x, z));
            b.faceToward(new double[]{h[0] + x * 4, 65.5, h[2] + z * 4});
            for (int i = 1; i <= 80; i++) {
                run(b, 1, 0);
                if (i % 10 == 0) System.out.printf("[%s] t=%d off %.0f deg  %s%n", name, i, facingDeg(b, x, z), line(b));
            }
            double off = facingDeg(b, x, z);
            if (b.fallen()) throw new AssertionError(name + ": fell turning");
            if (off > 25) throw new AssertionError(name + ": still " + Math.round(off) + " deg off");
        } finally {
            b.destroy();
        }
    }

    @Test
    void standingTurnsToFaceASideTarget() { turnsInPlace(1, 0, "turn90"); }

    @Test
    void standingTurnsToFaceATargetBehind() { turnsInPlace(0, -1, "turn180"); }

    @Test
    void archerTurnsToAimAtATargetBehindItsSide() {
        NmBody b = stand(0);
        try {
            run(b, 30, 0);
            double[] h = b.hipsMc();
            double[] target = {h[0] + 8, 66.0, h[2] - 3};   // to the right and a little behind
            for (int i = 1; i <= 90; i++) {
                b.aimAt(target);
                b.faceToward(target);
                run(b, 1, 0);
                if (i % 15 == 0) System.out.printf("[archer] t=%d off %.0f deg aiming=%s  %s%n", i,
                        facingDeg(b, target[0] - b.hipsMc()[0], target[2] - b.hipsMc()[2]), b.aiming(), line(b));
            }
            double[] now = b.hipsMc();
            double off = facingDeg(b, target[0] - now[0], target[2] - now[2]);
            if (b.fallen() || !b.aiming()) throw new AssertionError("archer fell or dropped its aim: " + line(b));
            if (off > 25) throw new AssertionError("archer still " + Math.round(off) + " deg off its target");
        } finally {
            b.destroy();
        }
    }

    /**
     * A skeleton's bow attack: it strafes (sideways, back and forth, no path) while aiming, so the host guides the
     * body along vanilla's position (followNavigation, as BodyManager.moveWithLocomotion does) and faces the target.
     */
    @Test
    void strafingArcherKeepsItsFeet() { strafe(true, true); }


    static void strafe(boolean face, boolean physical) {
        NmBody b = stand(0);
        try {
            run(b, 30, 0);
            double[] feet = {0.5, 64, 0.5};
            double hipHeight = Math.max(0.65, Math.min(0.79, b.hipsMc()[1] - 64));
            double[] target = {6.5, 66.0, 8.5};   // ahead and to the right
            // strafe pattern: left, back, right, forward-right... ~1.2 blocks/s, switching every second
            double[][] moves = {{-1, 0}, {0, -1}, {1, 0}, {1, 1}, {-1, 0}, {0, -1}, {1, 0}, {-1, -1}};
            int tick = 0;
            for (double[] m : moves) {
                double len = Math.hypot(m[0], m[1]);
                for (int i = 0; i < 20; i++, tick++) {
                    double vx = m[0] / len * 1.2, vz = m[1] / len * 1.2;
                    double[] hips = b.hipsMc();
                    // the host lets the mob follow the pelvis, then moves it on by vanilla's step
                    feet = new double[]{hips[0] + vx * 0.05, 64, hips[2] + vz * 0.05};
                    b.aimAt(target);
                    if (face) b.faceToward(target);
                    if (physical) b.strafe(vx, vz, 1.2);
                    else b.followNavigation(new double[]{feet[0], 64 + hipHeight, feet[2]}, new double[]{vx, 0, vz});
                    run(b, 1, 0);
                    if (b.fallen()) throw new AssertionError("strafing archer fell at tick " + tick + ": " + line(b));
                }
                double[] h = b.hipsMc();
                System.out.printf("[strafe] t=%d off %.0f deg turnStick=%s %s%n", tick,
                        facingDeg(b, target[0] - h[0], target[2] - h[2]), b.turningOnTheSpot(), line(b));
            }
        } finally {
            b.destroy();
        }
    }

    /** How far an explosion 1.5 blocks off throws a body: alive, killed by it (die() right after, as the host does), a corpse. */
    @Test
    void explosionThrowExperiment() {
        for (int mode = 0; mode < 5; mode++) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                if (mode == 2) { b.die(); run(b, 30, 0); }
                double[] h0 = b.hipsMc();
                b.explosion(new double[]{h0[0] - 1.5, h0[1] - 0.5, h0[2]}, 5, 15);
                if (mode == 1 || mode == 4) b.die();
                if (mode >= 3) b.gunShot(new double[]{h0[0] - 3, h0[1] + 0.4, h0[2]}, new double[]{1, 0, 0}, mode == 4 ? 0 : 150, 40, "POWERFUL_WEAPON", 500, mode == 3);
                double top = h0[1];
                for (int i = 0; i < 30; i++) { run(b, 1, 0); top = Math.max(top, b.hipsMc()[1]); }
                double[] h = b.hipsMc();
                System.out.printf("[blast] %s: moved %.2f, rose %.2f%n", new String[]{"alive", "killed", "corpse", "alive+shot", "killed+shot"}[mode],
                        Math.hypot(h[0] - h0[0], h[2] - h0[2]), top - h0[1]);
            } finally {
                b.destroy();
            }
        }
    }

    /**
     * A shotgun's killing blast lands on the fresh corpse: pellet pushes alone barely move a limp body (each flings
     * only the limb it strikes); the host's whole-body kick (BodyManager.applyGunBatch: 8 x 22 N s -> about 3 m/s)
     * carries it off.
     */
    @Test
    void killingShotgunBlastThrowsTheCorpse() {
        double[] pushes = {0, 22, 22};
        double[] kicks = {0, 0, 2.9};
        double[] moved = new double[pushes.length];
        for (int mode = 0; mode < pushes.length; mode++) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                double[] h0 = b.hipsMc();
                b.die();
                List<double[]> pellets = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    double dy = 0.25 + 0.08 * (i % 4), dz = (i / 4 - 0.5) * 0.12;
                    pellets.add(new double[]{h0[0] - 3, h0[1] + dy, h0[2] + dz, 1, 0, 0});
                }
                b.gunShotgun(pellets, 0, pushes[mode], "POWERFUL_WEAPON", 68, false);
                if (kicks[mode] > 0) b.kick(new double[]{kicks[mode], kicks[mode] * 0.15, 0});
                run(b, 25, 0);
                double[] h = b.hipsMc();
                moved[mode] = h[0] - h0[0];
                System.out.printf("[shotgun kill] push %.0f/pellet kick %.1f: moved %.2f along the shot, fallen %s%n",
                        pushes[mode], kicks[mode], moved[mode], b.fallen());
            } finally {
                b.destroy();
            }
        }
        if (moved[2] < moved[0] + 1.0) throw new AssertionError("the killing blast doesn't carry the corpse off");
    }

    @Test
    void babyZombieFitsWalksAndGetsUpAtItsOwnScale() {
        NmSystem system = nm();
        NmSystem.FittedBody baby = system.body(BipedSize.BABY);
        if (Math.abs(baby.scale() / system.scale - 0.5) > 0.015
                || system.lib.nm_build_get_weight(baby.build()) >= system.lib.nm_build_get_weight(system.build) * 0.5) {
            throw new AssertionError("the native fit did not shrink the world scale and mass");
        }
        NmBody body = NmBody.takeOver(system, new double[]{0.5, 64, 0.5}, 0, 0, 0, 0, new double[3],
                floor(), BipedSize.BABY);
        try {
            body.startWalking();
            run(body, 20, 0);
            if (!body.uprightAt(64) || body.headMc()[1] > 65) throw new AssertionError("baby did not stand at baby height: " + line(body));
            double start = body.hipsMc()[2];
            for (int i = 0; i < 40; i++) {
                body.walk(0, 1, 1.2);
                body.tick(false);
            }
            if (body.fallen() || body.hipsMc()[2] - start < 1.0) throw new AssertionError("baby did not walk: " + line(body));
            body.stopWalking();
            body.shove(null, new double[]{240, 0, 0}, null);
            run(body, 55, 0);
            if (body.uprightAt(64)) throw new AssertionError("baby did not fall after a strong shove");
            double[] h = body.hipsMc();
            body.startGetUp(new double[]{h[0], 64, h[2]});
            run(body, 42, 0);
            if (!body.getUpDone()) throw new AssertionError("baby get-up did not finish");
            body.finishGetUpAndBalance();
            run(body, 15, 0);
            if (!body.uprightAt(64) || body.headMc()[1] > 65) throw new AssertionError("baby did not recover at its own height: " + line(body));
        } finally {
            body.destroy();
        }
    }

    @Test
    void nativeBalanceWalksAcrossUnevenTerrain() {
        for (double rise : new double[]{NmBody.BALANCE_STEP_UP, -NmBody.BALANCE_STEP_DOWN}) {
            double near = 64 + Math.max(0, -rise), far = near + rise;
            NmBody b = NmBody.takeOver(nm(), new double[]{0.5, near, 0.5}, 0, 0, 0, 0, new double[3],
                    List.of(new double[]{-4, 63, -5, 4, near, 2}, new double[]{-4, 63, 2, 4, far, 8}));
            try {
                if (Math.abs(b.groundHeight(0.5, 1.5, 63.9, 64.6) - near) > 1e-5
                        || Math.abs(b.groundHeight(0.5, 2.5, 63.9, 64.6) - far) > 1e-5
                        || Double.isFinite(b.groundHeight(4.5, 2.5, 63.9, 64.6))) {
                    throw new AssertionError("native probes did not distinguish the two treads and the drop");
                }
                b.startWalking();
                run(b, 20, 0);
                for (int i = 0; i < 110 && b.hipsMc()[2] < 3.5; i++) {
                    b.walk(0, 1, 1.15);
                    b.tick(false);
                    if (b.fallen()) throw new AssertionError("balancer fell on a " + rise + " block step");
                }
                double[] hips = b.hipsMc();
                if (hips[2] < 3.5 || Math.abs(hips[1] - (far + 0.72)) > 0.15) {
                    throw new AssertionError("balancer did not reach the second tread: " + line(b));
                }
            } finally {
                b.destroy();
            }
        }
    }

    @Test
    void walkingTurnsWithTheStick() {
        NmBody b = stand(0);
        try {
            run(b, 15, 0);
            b.startWalking();
            for (int i = 0; i < 20; i++) { b.walk(0, 1, 1.5); run(b, 1, 0); }
            for (int i = 1; i <= 50; i++) {
                b.walk(1, 0, 1.5);
                run(b, 1, 0);
                if (i % 10 == 0) System.out.printf("[walkturn] t=%d off %.0f deg  %s%n", i, facingDeg(b, 1, 0), line(b));
            }
            double off = facingDeg(b, 1, 0);
            b.stopWalking();
            if (b.fallen()) throw new AssertionError("fell turning while walking");
            if (off > 30) throw new AssertionError("walk did not turn: " + Math.round(off) + " deg off");
        } finally {
            b.destroy();
        }
    }


    @ParameterizedTest
    @CsvSource({"90,false", "-90,false", "180,false", "90,true", "-90,true", "180,true"})
    void forwardWalkingTurnsBeforeFollowingAChangedRoute(double turn, boolean physicalTurn) {
        for (double yaw : new double[]{0, 90, 180, -90}) {
            NmBody body = stand(yaw);
            try {
                run(body, 20, 0);
                body.startWalking();
                double dx = -Math.sin(Math.toRadians(yaw)), dz = Math.cos(Math.toRadians(yaw));
                for (int tick = 0; tick < 20; tick++) {
                    body.walkForward(dx, dz, 1.7, physicalTurn);
                    body.tick(false);
                }
                double nextYaw = Math.toRadians(yaw + turn);
                double nextX = -Math.sin(nextYaw), nextZ = Math.cos(nextYaw);
                double[] startTurn = body.hipsMc();
                boolean turned = false;
                for (int tick = 0; tick < 100; tick++) {
                    body.walkForward(nextX, nextZ, 1.7, physicalTurn);
                    body.tick(false);
                    if (body.fallen()) throw new AssertionError("fell on a changed route at yaw " + yaw + ": " + line(body));
                    double[] current = body.hipsMc();
                    double progress = (current[0] - startTurn[0]) * nextX + (current[2] - startTurn[2]) * nextZ;
                    double error = facingDeg(body, nextX, nextZ);
                    turned |= error < 30;
                    if (!turned && progress > 0.4) {
                        throw new AssertionError("walked " + progress + " blocks before turning at yaw " + yaw + ", " + error + " degrees off");
                    }
                    if (turned && progress > 0.75) break;
                    if (tick == 99) throw new AssertionError("did not turn and follow the changed route at yaw " + yaw
                            + ": " + error + " degrees off, progress " + progress);
                }
            } finally {
                body.destroy();
            }
        }
    }
    /** How far a hand sits outward of its shoulder, in the chest frame (negative: in towards the body). */
    @Test
    void aimsABowWithBothHandsAndKeepsStanding() {
        NmBody b = stand(0);
        try {
            run(b, 40, 0);
            double[] target = {0.5, 66.0, 10.5};   // ahead (+Z) and a little up
            b.aimAt(target);
            run(b, 50, 10);
            if (!b.aiming()) throw new AssertionError("never aimed");
            if (b.fallen() || !b.balancing()) throw new AssertionError("aiming knocked it over: " + line(b));
            double[][] p = b.bonePose();
            double[] l = Arrays.copyOf(p[McRig.L_HAND], 3), r = Arrays.copyOf(p[McRig.R_HAND], 3);
            double[] mid = M.mul(M.add(Arrays.copyOf(p[McRig.L_ARM], 3), Arrays.copyOf(p[McRig.R_ARM], 3)), 0.5);
            double[] out = M.sub(M.mul(M.add(l, r), 0.5), mid);
            double[] aim = M.norm(b.dirToNm(M.sub(target, b.chestMc())));
            double gap = M.len(M.sub(l, r));
            System.out.printf("[aim] hands out %.2f along %.2f gap %.2f%n", M.len(out), M.dot(M.norm(out), aim), gap);
            if (M.dot(M.norm(out), aim) < 0.85 || M.len(out) < 0.25) throw new AssertionError("hands not out toward the target");
            if (gap > 0.25) throw new AssertionError("hands apart: " + gap);
            b.aimAt(null);
            run(b, 40, 0);
            if (b.aiming()) throw new AssertionError("still aiming after lowering");
            if (handOut(b, McRig.L_ARM) > 0.25) throw new AssertionError("arms stayed up");
        } finally {
            b.destroy();
        }
    }

    static double handOut(NmBody b, int shoulder) {
        double[][] p = b.bonePose();
        double[] chest = {p[McRig.SPINE2][3], p[McRig.SPINE2][4], p[McRig.SPINE2][5], p[McRig.SPINE2][6]};
        double[] hand = M.sub(new double[]{p[shoulder + 2][0], p[shoulder + 2][1], p[shoulder + 2][2]},
                new double[]{p[shoulder][0], p[shoulder][1], p[shoulder][2]});
        return M.rot(M.qConj(chest), hand)[0] * Math.signum(McRig.BIND[shoulder][0]);
    }

    @Test
    void walkingForearmsDoNotFoldOntoTheHips() {
        NmBody b = stand(0);
        try {
            run(b, 15, 0);
            b.startWalking();
            double least = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 60; i++) {
                b.walk(0, 1, 1.2);
                run(b, 1, 0);
                if (i >= 24) least = Math.min(least, Math.min(handOut(b, McRig.L_ARM), handOut(b, McRig.R_ARM)));
            }
            System.out.printf("least hand offset outward of the shoulder while walking: %.3f%n", least);
            if (least < -0.025) throw new AssertionError("a walking forearm folds in across the body: " + least);
        } finally {
            b.destroy();
        }
    }

    @Test
    void punchToTheHead() {
        NmBody b = stand(0);   // facing +z
        run(b, 30, 0);
        double[] head = b.headMc();
        double[] eye = {head[0], head[1] + 0.1, head[2] + 2.0};   // in front of him
        double[] look = M.norm(M.sub(head, eye));
        int part = b.melee(eye, look, 60);
        System.out.println("[punch to the head] struck NM part " + part);
        run(b, 60, 10);
        b.destroy();
    }

    interface FlinchParameters extends com.sun.jna.Library {
        int nm_agent_get_param(com.sun.jna.Pointer agent, String behavior, String parameter, float[] out);
    }

    @Test
    void meleeWithoutHandCoverStillMovesTheBody() throws ReflectiveOperationException, java.io.IOException {
        NmBody body = stand(0);
        try {
            run(body, 25, 0);
            double[] start = body.hipsMc();
            double[] head = body.headMc();
            double[] eye = M.add(head, new double[]{0, 0.05, 1.3});
            body.meleeWithoutGuard(eye, M.sub(head, eye), 52);

            var field = NmBody.class.getDeclaredField("agent");
            field.setAccessible(true);
            var agent = (com.sun.jna.Pointer) field.get(body);
            var parameters = com.sun.jna.Native.load(SdkLibrary.resolve(CFG).path().toString(), FlinchParameters.class);
            run(body, 12, 0);
            float[] enabled = new float[1];
            for (String arm : List.of("useLeftArm", "useRightArm")) {
                nm().check(parameters.nm_agent_get_param(agent, "upperBodyFlinch", arm, enabled), "read flinch arm");
                if (enabled[0] != 0) throw new AssertionError(arm + " can still cover the face");
            }
            if (start[2] - body.hipsMc()[2] < 0.15) throw new AssertionError("the melee hit lost its physical push");
        } finally {
            body.destroy();
        }
    }

    @Test
    void arrowToTheChest() {
        NmBody b = stand(90);   // facing -x
        run(b, 30, 0);
        double[] chest = b.chestMc();
        double[] from = {chest[0] - 3, chest[1], chest[2]};
        int part = b.shot(from, new double[]{60, 0, 0}, 150, 40);
        System.out.println("[arrow into the chest from the front, health 150] struck NM part " + part);
        run(b, 80, 10);
        b.destroy();
    }

    /** World point of absolute model px (mx, my, mz) on drawn box `part` of a render state. */
    static double[] modelPoint(double[] state, int part, double mx, double my, double mz) {
        int o = part * 7;
        double[] q = {state[o + 3], state[o + 4], state[o + 5], state[o + 6]};
        double[] pv = Skeleton.PIVOT[part];
        double[] l = {-(mx - pv[0]) / 16.0, -(my - pv[1]) / 16.0, (mz - pv[2]) / 16.0};
        return M.add(new double[]{state[o], state[o + 1], state[o + 2]}, M.rot(q, l));
    }


    /** The highest either hand gets above the drawn neck (0 the neck, 0.5 the top of Minecraft's head), 0.5-3 s after `hit`. */
    static double highestHand(String name, java.util.function.Consumer<NmBody> hit) {
        NmBody b = stand(90);   // facing -x
        try {
            run(b, 30, 0);
            hit.accept(b);
            double highest = -9;
            for (int t = 1; t <= 60; t++) {
                b.tick(false);   // as the game ticks a host it has just hit (no idle-arm hold)
                if (t < 10) continue;
                double[] s = b.renderState();
                double[] neck = modelPoint(s, Skeleton.HEAD, 0, 0, 0);
                double[] up = M.norm(M.sub(modelPoint(s, Skeleton.HEAD, 0, -8, 0), neck));
                for (double[] hand : new double[][]{modelPoint(s, Skeleton.R_LARM, -6, 12, 0), modelPoint(s, Skeleton.L_LARM, 6, 12, 0)}) {
                    highest = Math.max(highest, M.dot(M.sub(hand, neck), up));
                }
            }
            System.out.printf("[hands] %s: highest hand %.2f m from the neck%n", name, highest);
            return highest;
        } finally {
            b.destroy();
        }
    }

    /**
     * GTA IV's shot reaction reaches for the wound. For a head hit the hand goes to the head joint at the jaw, which on
     * Minecraft's big head reads as clutching the neck (GTA itself never shows it: its head hits kill). A living host
     * shot in the head keeps the rest of the reaction; a chest hit still reaches for the chest.
     */
    @Test
    void headShotDoesNotClutchTheNeck() {
        double[] eye = {0.5 - 1.1, 64 + 1.62, 0.5};
        double head = highestHand("rifle to the head", b -> b.gunShot(eye, M.norm(M.sub(b.headMc(), eye)), 180, 30, "*", 400, true));
        double arrow = highestHand("arrow to the head", b -> b.shot(eye, M.mul(M.norm(M.sub(b.headMc(), eye)), 50), 180, 40, true));
        double chest = highestHand("rifle to the chest", b -> b.gunShot(eye, M.norm(M.sub(b.chestMc(), eye)), 180, 30, "*", 400, true));
        if (head > -0.38 || arrow > -0.38) throw new AssertionError("hands came up to the neck after a head hit: " + head + ", " + arrow);
        if (chest < -0.45) throw new AssertionError("a chest hit no longer reaches for the wound: " + chest);
    }

    /** A lying corpse shot in the chest: how far its parts move in 1.5 s, and whether it stays down. */
    static double[] shootLyingCorpse(String name, java.util.function.BiConsumer<NmBody, double[]> shoot) {
        NmBody b = stand(90);
        try {
            b.die();
            run(b, 80, 0);
            double[] before = b.renderState(), chest = b.chestMc();
            shoot.accept(b, new double[]{chest[0] - 10, chest[1] + 0.3, chest[2]});
            double moved = 0;
            for (int t = 0; t < 30; t++) {
                b.tick();
                double[] s = b.renderState();
                for (int p = 0; p < Skeleton.PARTS; p++) {
                    int o = p * 7;
                    moved = Math.max(moved, Math.hypot(Math.hypot(s[o] - before[o], s[o + 1] - before[o + 1]), s[o + 2] - before[o + 2]));
                }
            }
            double rise = b.headMc()[1] - b.hipsMc()[1];
            System.out.printf("[corpse] %s: a part moved up to %.2f m, head %.2f above the hips%n", name, moved, rise);
            return new double[]{moved, rise};
        } finally {
            b.destroy();
        }
    }

    @Test
    void shotCorpseJerksAndStaysDown() {
        double[] push = shootLyingCorpse("arrow push only", (b, from) -> b.shot(from, M.mul(M.norm(M.sub(b.chestMc(), from)), 60), 0, 40));
        double[] gun = shootLyingCorpse("rifle push only", (b, from) ->
                b.gunShot(from, M.norm(M.sub(b.chestMc(), from)), 0, 45, "POWERFUL_WEAPON", 600, false));
        double[] headPush = shootLyingCorpse("head, push only", (b, from) -> b.shot(from, M.mul(M.norm(M.sub(b.headMc(), from)), 60), 0, 27));
        double[] head = shootLyingCorpse("rifle head push only", (b, from) ->
                b.gunShot(from, M.norm(M.sub(b.headMc(), from)), 0, 27, "POWERFUL_WEAPON", 600, false));
        if (gun[1] > 0.5 || head[1] > 0.5) throw new AssertionError("a shot corpse sat up");
        if (gun[0] < 0.05) throw new AssertionError("a shot corpse barely moved: " + gun[0] + " m");
    }

    @Test
    void aCorpseKeepsItsMomentumWithoutRestartingLivingTasks() {
        NmBody body = stand(0);
        try {
            body.startWalking();
            for (int i = 0; i < 24; i++) {
                body.walk(0, 1, 1.35);
                body.tick(false);
            }
            body.die();
            if (body.aiming() || body.turningOnTheSpot() || body.taskRunning()) {
                throw new AssertionError("the kill left living controls active");
            }
            double[] before = body.hipsMc();
            run(body, 45, 0);
            double[] settled = body.hipsMc();
            if (settled[2] <= before[2] + 0.08 || settled[1] > 64.5 || body.balancing()) {
                throw new AssertionError("the body did not fall passively from its walking pose: " + line(body));
            }
            double[] chest = body.chestMc();
            body.gunShot(M.add(chest, new double[]{0, 0, -3}), new double[]{0, 0, 1}, 0, 65,
                    "POWERFUL_WEAPON", 600, false);
            if (body.taskRunning()) throw new AssertionError("the gunshot restarted a living task on the corpse");
            body.explosion(M.add(chest, new double[]{-1.5, 0, 0}), 5, 15);
            if (body.taskRunning()) throw new AssertionError("the blast restarted a living task on the corpse");
            run(body, 15, 0);
            if (body.hipsMc()[0] - settled[0] < 0.3) throw new AssertionError("the limp corpse lost the blast impulse");
        } finally {
            body.destroy();
        }
    }

    /** Hips travel and whether it went down, `ticks` after a gun hit applied by `hit`. */
    private static double[] afterGunHit(String name, java.util.function.Consumer<NmBody> hit, int ticks) {
        NmBody b = stand(90);   // facing -x, shot from the front (-x side)
        try {
            run(b, 30, 0);
            double[] start = b.hipsMc();
            hit.accept(b);
            boolean wentDown = false;
            for (int i = 0; i < ticks; i++) {
                b.tick();
                if (!b.finite()) throw new AssertionError(name + ": NaN");
                wentDown |= b.fallen() || b.headMc()[1] - b.hipsMc()[1] < 0.40;
                if (i % 20 == 0) System.out.println("[" + name + "] " + line(b));
            }
            double[] end = b.hipsMc();
            double travel = Math.hypot(end[0] - start[0], end[2] - start[2]);
            System.out.printf("[%s] travel %.2f m, went down %s, last hit %s%n", name, travel, wentDown, Arrays.toString(b.lastHit));
            return new double[]{travel, wentDown ? 1 : 0};
        } finally {
            b.destroy();
        }
    }

    @Test
    void gunHitsReactByWeapon() {
        double[] pistol = afterGunHit("pistol", b -> {
            double[] c = b.chestMc();
            int part = b.gunShot(new double[]{c[0] - 10, c[1], c[2]}, new double[]{1, 0, 0}, 180, 30, "PISTOL_WEAPON", 400, true);
            System.out.println("[pistol] struck NM part " + part);
        }, 80);
        double[] rifle = afterGunHit("rifle", b -> {
            double[] c = b.chestMc();
            b.gunShot(new double[]{c[0] - 10, c[1], c[2]}, new double[]{1, 0, 0}, 160, 40, "POWERFUL_WEAPON", 600, true);
        }, 80);
        double[] head = afterGunHit("headshot", b -> {
            double[] h = b.headMc();
            int part = b.gunShot(new double[]{h[0] - 10, h[1], h[2]}, new double[]{1, 0, 0}, 160, 30, "POWERFUL_WEAPON", 500, true);
            System.out.println("[headshot] struck NM part " + part + " (head " + NmBody.HEAD_PART + ")");
            if (part != NmBody.HEAD_PART) throw new AssertionError("a ray at the head struck part " + part);
        }, 80);
        double[] shotgun = afterGunHit("shotgun", b -> {
            double[] c = b.chestMc();
            List<double[]> pellets = new ArrayList<>();
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < 8; i++) {
                pellets.add(new double[]{c[0] - 4, c[1] + (r.nextDouble() - 0.5) * 0.5, c[2] + (r.nextDouble() - 0.5) * 0.5, 1, 0, 0});
            }
            System.out.println("[shotgun] pellets struck " + b.gunShotgun(pellets, 120, 0, "POWERFUL_WEAPON", 60, true));
        }, 100);
        double[] corpse = afterGunHit("corpse", b -> {
            b.die();
            double[] c = b.chestMc();
            b.gunShot(new double[]{c[0] - 10, c[1], c[2]}, new double[]{1, 0, 0}, 0, 40, "POWERFUL_WEAPON", 600, false);
        }, 60);
        if (pistol[1] > 0) throw new AssertionError("a healthy body went down from one pistol round");
        if (shotgun[1] == 0) throw new AssertionError("a close shotgun blast to the chest did not knock it down");
        for (double[] r : new double[][]{pistol, rifle, head, shotgun, corpse}) {
            if (r[0] > 4) throw new AssertionError("a gun hit threw the body " + r[0] + " m");
        }
        if (corpse[0] < 0.05) throw new AssertionError("a shot corpse did not move");
    }
}
