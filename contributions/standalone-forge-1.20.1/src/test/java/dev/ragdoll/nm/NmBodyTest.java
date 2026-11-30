package dev.ragdoll.nm;

import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class NmBodyTest {
    /** The config folder with the SDK library and your exported files: ACTIVERAGDOLL_CONFIG, else run/config/activeragdoll. */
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
    void acquiringTargetBehindWhileMovingDoesNotFall() {
        for (double initialYaw : new double[]{0, 90, 180, -90}) {
            NmBody b = stand(initialYaw);
            try {
                b.addFloor(64);
                run(b, 30, 0);
                b.startWalking();
                double r = Math.toRadians(initialYaw);
                double dx = -Math.sin(r), dz = Math.cos(r);
                for (int i=0; i<100; i++) {
                    double sign = i < 25 ? 1 : -1;
                    b.walk(sign*dx, sign*dz, 2.4);
                    b.tick(false);
                    if (b.fallen() || b.headMc()[1]-b.hipsMc()[1] < 0.4)
                        throw new AssertionError("rear target toppled yaw="+initialYaw+" step="+i+" "+line(b));
                }
                if (b.navigationTurning()) {
                    double[] state=b.renderState();
                    throw new AssertionError("rear target turn never completed yaw="+initialYaw+" chest="+Arrays.toString(M.rot(Arrays.copyOfRange(state,10,14),new double[]{0,0,-1}))+" "+line(b));
                }
                double alignment = 0;
                for (int part : new int[]{Skeleton.HEAD, Skeleton.BODY}) {
                    double[] state = b.renderState();
                    double[] forward = M.rot(Arrays.copyOfRange(state, part*7+3, part*7+7), new double[]{0,0,-1});
                    alignment = (-dx*forward[0]-dz*forward[2])/Math.hypot(forward[0],forward[2]);
                    if (alignment < 0.9) throw new AssertionError("rear target facing was lost: " + alignment);
                }
            } finally { b.destroy(); }
        }
    }

    @Test
    void briskWalkingAndRepeatedCornersRemainUpright() {
        NmBody b = stand(0);
        try {
            b.addFloor(64);
            run(b, 30, 0);
            b.startWalking();
            double[][] directions = {{0,1},{1,0},{0,-1},{-1,0},{1,0},{0,1}};
            for (double[] direction : directions) {
                for (int i = 0; i < 30; i++) {
                    b.walk(direction[0], direction[1], 2.4);
                    b.tick(false);
                    if (b.fallen() || b.headMc()[1] - b.hipsMc()[1] < 0.4)
                        throw new AssertionError("ordinary navigation toppled at direction " + Arrays.toString(direction) + " step " + i + ": " + line(b));
                }
            }
        } finally { b.destroy(); }
    }

    @Test
    void walkingTurnsHeadAndChestToAllCardinalDirections() {
        for (double[] direction : new double[][]{{0,1},{1,0},{0,-1},{-1,0}}) {
            NmBody b = stand(0);
            try {
                run(b, 20, 0);
                b.startWalking();
                for (int i=0;i<60;i++) { b.walk(direction[0],direction[1],1.2); b.tick(); }
                for (int part : new int[]{0,1}) {
                    double[] state=b.renderState();
                    double[] forward=M.rot(Arrays.copyOfRange(state,part*7+3,part*7+7),new double[]{0,0,-1});
                    System.out.println("HEADING "+Arrays.toString(direction)+" part="+part+" forward="+Arrays.toString(forward));
                    double alignment=(forward[0]*direction[0]+forward[2]*direction[1])/Math.hypot(forward[0],forward[2]);
                    if(alignment < 0.9 || Math.abs(forward[1]) > 0.45) throw new AssertionError("physical part faces away from walking direction: "+alignment);
                }
            } finally { b.destroy(); }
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
        nm();
        setStepLimit(0);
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

    interface StepLimit extends com.sun.jna.Library { void nm_set_step_limit(int on); }

    static void setStepLimit(int on) {
        StepLimit s = com.sun.jna.Native.load(CFG.resolve("delirium_physics.dll").toString(), StepLimit.class);
        s.nm_set_step_limit(on);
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

    /** GTA's get-up clips on our rig: lying at the start, standing on the bind pose at the end. */
    @Test
    void gtaClipsRetarget() {
        GetUpClips c = GetUpClips.load(CFG.resolve("nm").resolve("getup.txt"));
        if (c == null) throw new AssertionError("getup.txt did not load");
        for (int k = 0; k < 2; k++) {
            double[][][] f = c.frames[k];
            System.out.printf("clip %s %.2fs %d frames%n", k == 0 ? "front" : "back", c.duration[k], f.length);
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
            for (int i = 0; i < 16; i++) {
                BodyContacts.resolve(List.of(a, b));
                if (a.hasPendingBodyContact() != b.hasPendingBodyContact()) {
                    throw new AssertionError("contact pushed only one body");
                }
                met |= a.hasPendingBodyContact();
                run(a, 1, 0);
                run(b, 1, 0);
                if (a.hipsMc()[2] > b.hipsMc()[2]) throw new AssertionError("the bodies passed through each other");
            }
            if (!met) throw new AssertionError("the front-facing bodies did not make contact");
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
        int[] expectedTicks = {36, 39, 42};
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
                b.finishGetUpAndBalance();
                run(b, 10, 0);
                if (!b.uprightAt(64)) throw new AssertionError("delayed get-up failed to finish upright");
            } finally {
                b.destroy();
            }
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
            for (int i = 0; i < 30; i++) {
                run(b, 1, 0);
                if (b.balancing() && b.uprightAt(64) && start[2] - b.hipsMc()[2] > 0.10) {
                    uprightMoving++;
                    BodyContacts.Part[] parts = b.contactParts();
                    double stride = parts[leftFoot].center.z - parts[rightFoot].center.z;
                    strideChange = Math.max(strideChange, Math.abs(stride - initialStride));
                }
            }
            if (uprightMoving < 4 || strideChange < 0.05 || b.health != 25) {
                throw new AssertionError("non-lethal headshot did not produce balance steps: " + uprightMoving + ", " + strideChange);
            }
        } finally {
            b.destroy();
        }
    }

    @Test
    void nearMissLeavesTheBodyStable() {
        NmBody b = stand(0);
        try {
            run(b, 10, 0);
            double[] head = b.headMc();
            b.nearMiss(new double[]{head[0] - 3, head[1], head[2] + 0.8}, new double[]{1, 0, 0});
            run(b, 25, 0);
            if (!b.finite()) throw new AssertionError("near miss produced a non-finite pose");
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
                b.cancelGetUp();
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

    /** How far a hand sits outward of its shoulder, in the chest frame (negative: in towards the body). */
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
}
