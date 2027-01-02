package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Arrows stuck where they really hit (on the struck body box, in its model space, so they ride
 * along with the ragdoll and with the vanilla animation) and blood spraying from hits.
 */
public final class Wounds {
    private Wounds() {}

    public static final int MAX_ARROWS = 64;

    /** One stuck arrow: render box index, point in absolute model px, flight direction in model space. */
    public record Arrow(int part, float px, float py, float pz, float dx, float dy, float dz) {}

    private static final Map<Entity, List<Arrow>> ARROWS = new WeakHashMap<>();

    /** Where a ray first enters the drawn body: box index, world point, local L point, local direction. */
    public record Entry(int part, double[] world, double[] local, double[] localDir) {}

    /**
     * The ray `from` + s * dir (s in 0..maxLen) against the drawn body boxes (the Euphoria capsules
     * are thinner than Minecraft's boxes: hits and blood belong on the boxes' surface).
     * @param state render state (7 doubles per box: t, q; world = t + q * L)
     */
    public static Entry entry(double[] state, double[] from, double[] dir, double maxLen) {
        return entry(state, from, dir, maxLen, BipedSize.ADULT);
    }

    public static Entry entry(double[] state, double[] from, double[] dir, double maxLen, BipedSize size) {
        return entry(state, from, dir, maxLen, size, false);
    }

    public static Entry entry(double[] state, Vec3 from, Vec3 to, BipedSize size) {
        Vec3 direction = to.subtract(from);
        double length = direction.length();
        return length < 1e-6 ? null : entry(state, HostEnvironment.xyz(from), HostEnvironment.xyz(direction), length, size);
    }

    /** Closest exposed point on any oriented part box, for AI attacks that aim at a target rather than a crosshair. */
    static Entry nearest(double[] state, Vec3 from, double reach, BipedSize size, Predicate<Vec3> exposed) {
        double bestDistance = reach * reach;
        Entry best = null;
        double[] start = HostEnvironment.xyz(from);
        for (int part = 0; part < Skeleton.PARTS; part++) {
            int offset = part * 7;
            double[] position = {state[offset], state[offset + 1], state[offset + 2]};
            double[] rotation = {state[offset + 3], state[offset + 4], state[offset + 5], state[offset + 6]};
            double scale = size.part(part);
            double[] local = M.mul(M.rot(M.qConj(rotation), M.sub(start, position)), 1 / scale);
            for (int axis = 0; axis < 3; axis++) {
                local[axis] = M.clamp(local[axis], Skeleton.LMIN[part][axis], Skeleton.LMAX[part][axis]);
            }
            double[] world = M.add(position, M.rot(rotation, M.mul(local, scale)));
            Vec3 point = HostEnvironment.vector(world);
            double distance = from.distanceToSqr(point);
            if (distance < bestDistance && exposed.test(point)) {
                double[] direction = M.rot(M.qConj(rotation), M.norm(M.sub(world, start)));
                best = new Entry(part, world, local, direction);
                bestDistance = distance;
            }
        }
        return best;
    }

    public static Entry entry(double[] state, double[] from, double[] dir, double maxLen, BipedSize size, boolean slimLimbs) {
        if (state == null) return null;
        double[] d = M.norm(dir);
        Entry best = null;
        double bestS = 1e9;
        for (int p = 0; p < Skeleton.PARTS; p++) {
            int o = p * 7;
            double[] qi = M.qConj(new double[]{state[o + 3], state[o + 4], state[o + 5], state[o + 6]});
            double scale = size.part(p);
            double[] lo = M.mul(M.rot(qi, M.sub(from, new double[]{state[o], state[o + 1], state[o + 2]})), 1 / scale);
            double[] localDir = M.rot(qi, d);
            double[] ld = M.mul(localDir, 1 / scale);
            double s0 = 0, s1 = maxLen;
            boolean miss = false;
            for (int a = 0; a < 3 && !miss; a++) {
                double mn = Skeleton.LMIN[p][a], mx = Skeleton.LMAX[p][a];
                if (slimLimbs && p >= Skeleton.R_UARM && a != 1) {
                    double center = (mn + mx) * 0.5;
                    mn = (mn + center) * 0.5;
                    mx = (mx + center) * 0.5;
                }
                if (Math.abs(ld[a]) < 1e-9) {
                    if (lo[a] < mn || lo[a] > mx) miss = true;
                } else {
                    double ta = (mn - lo[a]) / ld[a], tb = (mx - lo[a]) / ld[a];
                    if (ta > tb) { double t = ta; ta = tb; tb = t; }
                    s0 = Math.max(s0, ta);
                    s1 = Math.min(s1, tb);
                    if (s0 > s1) miss = true;
                }
            }
            if (!miss && s0 < bestS) {
                bestS = s0;
                best = new Entry(p, M.add(from, M.mul(d, s0)), M.add(lo, M.mul(ld, s0)), localDir);
            }
        }
        return best;
    }

    /** Sticks an arrow where its flight line enters the drawn body, its head 1.5 px in. */
    public static Entry addArrow(Entity owner, double[] state, double[] fromMc, double[] dirMc, BipedSize size) {
        Entry e = entry(state, fromMc, dirMc, 12, size);
        if (e != null) addArrow(owner, e);
        return e;
    }

    public static void addArrow(Entity owner, Entry e) {
        double[] l = M.add(e.local(), M.mul(e.localDir(), 1.5 / 16));
        double[] ld = e.localDir();
        // L space -> absolute model px: (-16x, -16y, 16z); directions likewise
        Arrow arrow = new Arrow(e.part(), (float) (-16 * l[0]), (float) (-16 * l[1]), (float) (16 * l[2]),
                (float) -ld[0], (float) -ld[1], (float) ld[2]);
        List<Arrow> list = ARROWS.computeIfAbsent(owner, k -> new ArrayList<>());
        if (list.size() >= MAX_ARROWS) list.remove(0);
        list.add(arrow);
        sendTracking(owner);
    }

    private static final CombatHit IMPACT = new CombatHit("blood");

    /** Blood where a blow along `dirMc` from `fromMc` meets the drawn body (or at `fallback`). */
    public static void bleedAt(Entity owner, double[] state, double[] fromMc, double[] dirMc, double[] fallback,
                               double strength, BipedSize size) {
        bleedAt(owner, state, fromMc, dirMc, fallback, strength, size, IMPACT);
    }

    static void bleedAt(Entity owner, double[] state, double[] fromMc, double[] dirMc, double[] fallback,
                        double strength, BipedSize size, CombatHit hit) {
        Entry e = entry(state, fromMc, dirMc, 12, size);
        double[] at = sprayPoint(e, dirMc, fallback);
        bleed(owner, at, dirMc, strength, hit);
    }

    static double[] sprayPoint(Entry e, double[] dirMc, double[] fallback) {
        return e != null ? M.sub(e.world(), M.mul(M.norm(dirMc), 0.04)) : fallback;
    }

    /** A dead host's arrows go with its corpse. */
    public static void transfer(Entity from, Entity to) {
        List<Arrow> list = ARROWS.remove(from);
        if (list == null) return;
        ARROWS.put(to, list);
        sendTracking(from);
        sendTracking(to);
    }

    private static Net.Wounds message(Entity e) {
        List<float[]> out = new ArrayList<>();
        for (Arrow a : ARROWS.getOrDefault(e, List.of())) out.add(new float[]{a.part(), a.px(), a.py(), a.pz(), a.dx(), a.dy(), a.dz()});
        return new Net.Wounds(e.getId(), out);
    }

    public static void sendTracking(Entity e) {
        Net.toTracking(e, message(e));
    }

    public static void send(Entity e, ServerPlayer player) {
        Net.toPlayer(player, message(e));
    }

    public static boolean has(Entity e) {
        List<Arrow> l = ARROWS.get(e);
        return l != null && !l.isEmpty();
    }

    // ------------------------------------------------------------------ blood

    /**
     * Blood from a hit at `at`, sprayed back out of the wound against the blow `dirMc`
     * (strength: 1 an arrow, about 0.4 a punch).
     */
    public static void bleed(Entity owner, double[] at, double[] dirMc, double strength) {
        bleed(owner, at, dirMc, strength, IMPACT);
    }

    static void bleed(Entity owner, double[] at, double[] dirMc, double strength, CombatHit hit) {
        if (!(owner.level() instanceof ServerLevel level) || at == null || !Double.isFinite(at[0] + at[1] + at[2])) return;
        double[] back = M.mul(M.norm(dirMc), -1.0);
        int droplets = (int) Math.round(10 * strength) + 2;
        Net.impactBurst(level, at, new double[]{back[0] * .14, back[1] * .14 + .04, back[2] * .14},
                droplets, ImpactMaterial.of(owner), Net.Burst.melee(hit.kind()), hit.sweep());
    }
}
