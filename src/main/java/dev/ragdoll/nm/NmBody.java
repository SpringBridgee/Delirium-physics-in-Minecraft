package dev.ragdoll.nm;

import com.sun.jna.Pointer;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

/**
 * One Delirium (Euphoria) agent driving a Minecraft biped, in its own small NM world whose origin
 * sits at the block where it was taken over (NM runs in single precision).
 * Follows the "any engine, step by step" recipe of delirium-physics' modding guide.
 */
public final class NmBody {
    public enum Phase { ACTIVE, GETUP, DEAD }

    public static final float DT = 0.05f;               // one Minecraft tick = 3 NM substeps
    public static final double GETUP_TIME = 1.9, GETUP_BLEND = 0.35;
    private static final int TWITCH_GETUP_GRACE = 30;
    private static final double GETUP_DRIFT = 0.7;
    /** Share of the fitted bind's shoulder twist (past GTA's range) left on the arm at rest. */
    private static final double SHOULDER_TWIST_KEPT = 0.15;

    private final NmSystem nm;
    private final NmLib L;
    private final NmSystem.FittedBody fitted;
    private final BipedSize size;
    private Pointer world, agent, rig;
    /** Minecraft world position of the NM origin. */
    public final double[] origin;
    public Phase phase = Phase.ACTIVE;
    public int ticks;
    public double health = 200;
    private float strength = 1;
    private final float[] poseBuf = new float[McRig.BONES * 4 + 3];
    private final float[] velocity = new float[3];
    private double[][] bones;
    private boolean bodyContact, bodyImpact;
    private double bodyClosingSpeed;
    private int idleArmTicks;
    /** Where the arms aim (MC world), or null; and whether the aiming hold is on. */
    private double[] aimMc, faceMc;
    private double[] gazeRotation;
    private double gazeYaw, gazePitch;
    private boolean gunPose, gunLeftMain, humanoidGun, pistolGrip;
    private double gunElevation;
    private boolean aimHeld, reaching;
    private boolean partial, requestUpper;
    private double[][] upperPose;
    private int partialRetryAt;
    private int reachStrikeUntil;
    private final float[] partTransforms;
    private final PartStateBuffer partBuffer;
    private double[] leftGrip, rightGrip, gripOutward;
    private double[] releasedEdge, releasedNormal;
    private int retractTicks;
    private boolean ledgeCaught;
    private static final int NAVIGATION_LANDING_TICKS = 5;
    private double[][] landingFrom;
    private int landingTick;

    private GetUpMotion getUp;
    private int downSince = -1;
    private double downX, downZ;

    private NmBody(NmSystem nm, double[] origin, BipedSize size) {
        this.nm = nm;
        this.L = nm.lib;
        this.origin = origin;
        this.size = size;
        this.fitted = nm.body(size);
        this.partTransforms = new float[fitted.contactShapes().length * 7];
        this.partBuffer = new PartStateBuffer(nm, fitted.contactShapes().length);
    }

    public BipedSize size() { return size; }

    public double standingHipHeight() { return 0.75 * size.body; }

    /**
     * Takes a standing / walking biped over without a snap (nm_rig_take from its animated pose).
     *
     * @param feetMc    the entity's position (feet)
     * @param velMc     its velocity, blocks per second
     * @param armPitch  vanilla arm pitch (zombie arms forward: about -1.4; 0 arms down)
     */
    public static NmBody takeOver(NmSystem nm, double[] feetMc, double mcYaw, double limbPos, double limbSpeed,
                                  double armPitch, double[] velMc, List<double[]> terrain) {
        return takeOver(nm, feetMc, mcYaw, limbPos, limbSpeed, armPitch, velMc, terrain, BipedSize.ADULT);
    }

    public static NmBody takeOver(NmSystem nm, double[] feetMc, double mcYaw, double limbPos, double limbSpeed,
                                  double armPitch, double[] velMc, List<double[]> terrain, BipedSize size) {
        NmBody b = new NmBody(nm, new double[]{Math.floor(feetMc[0]), Math.floor(feetMc[1]), Math.floor(feetMc[2])}, size);
        NmLib L = nm.lib;
        try {
            b.world = L.nm_world_create();
            if (b.world == null) throw new IllegalStateException("nm_world_create: " + nm.lastError());
            nm.check(L.nm_world_set_scale(b.world, b.fitted.scale()), "set body world scale");
            b.setTerrain(terrain);
            double[] hips = b.toRig(new double[]{feetMc[0], feetMc[1] + b.standingHipHeight(), feetMc[2]});
            double[][] now = McRig.bipedPose(hips, mcYaw, limbPos, limbSpeed, armPitch);
            double[] dv = M.mul(b.dirToNm(velMc), 1 / size.body);
            double[][] before = McRig.bipedPose(M.sub(hips, M.mul(dv, DT)), mcYaw, limbPos - limbSpeed, limbSpeed, armPitch);
            b.createAgent(now, before);
            return b;
        } catch (RuntimeException | Error failure) {
            b.destroy();
            throw failure;
        }
    }

    /** A fresh agent + rig in this world, taken over from bone frames `now` (moving from `before`). */
    private void createAgent(double[][] now, double[][] before) {
        waterLevel = Double.NaN; // a replacement agent has no buoyancy state yet
        buoyancyMessage = null;
        waterTaskRunning = false;
        agent = L.nm_agent_create(fitted.build(), new float[]{0, 0, 0}, 0, (float) Math.random());
        if (agent == null) throw new IllegalStateException("nm_agent_create: " + nm.lastError());
        limbInjury.newAgent();
        // parts exactly on the fitted build's pose (= our bind pose) before making the rig
        float[] pos = new float[3], rot = new float[4], zero = new float[3];
        for (int i = 0; i < partBuffer.count; i++) {
            if (L.nm_build_part_frame(fitted.build(), i, pos, rot) >= 0) {
                // the build's frames are in NM's own (person-sized) metres; the agent takes host units
                for (int k = 0; k < 3; k++) pos[k] *= fitted.scale();
                L.nm_agent_set_part_state(agent, i, pos, rot, zero, zero);
            }
        }
        // The fitted Minecraft bind pose can sit past the GTA shoulder's twist limit.
        // Turn the arms onto a twist inside it (and centre the range there) before the rig takes this pose as its bind.
        fitShoulderTwist(McRig.L_ARM, zero);
        fitShoulderTwist(McRig.R_ARM, zero);
        idleArmTicks = 0;
        aimHeld = false;
        partial = requestUpper = false;
        upperPose = null;
        rig = L.nm_rig_create(agent, McRig.BONES, nm.parents, nativeRigFrames(McRig.bindFrames()), nm.map);
        if (rig == null) throw new IllegalStateException("nm_rig_create: " + nm.lastError());
        // the hips bone as an offset from the pelvis part (nm_rig_pose's hips place comes back unscaled)
        float[] t = new float[7];
        L.nm_agent_get_part_transforms(agent, t, 1);
        double[] pq = {t[3], t[4], t[5], t[6]};
        hipsOffset = M.rot(M.qConj(pq), M.sub(M.mul(McRig.BIND[McRig.HIPS], size.body), new double[]{t[0], t[1], t[2]}));
        L.nm_rig_take(rig, agent, nativeRigFrames(now), before != null ? nativeRigFrames(before) : null, before != null ? DT : 0);
        bones = now;
    }

    private void fitShoulderTwist(int bone, float[] zero) {
        int part = nm.map[bone], forearm = nm.map[bone + 1], hand = nm.map[bone + 2];
        float[] angles = new float[3], limits = new float[3], shoulder = new float[3], elbow = new float[3];
        L.nm_agent_get_joint_angle(agent, part, angles);
        if (L.nm_agent_get_joint(agent, part, null, shoulder, null, limits, null) != 1) return;
        if (L.nm_agent_get_joint(agent, forearm, null, elbow, null, null, null) < 0) return;
        double twist = angles[2];
        if (Math.abs(twist) <= limits[2]) return;
        // Recentring the range on the bind pose itself (the whole twist) turns the elbow's hinge with it:
        // every behaviour's arm then bends the forearm in across the hips (hands on hips while walking).
        // Near GTA's own zero the elbow bends forward; the Minecraft bind is turned onto that twist instead.
        double target = twist * SHOULDER_TWIST_KEPT;
        double[] pivot = {shoulder[0], shoulder[1], shoulder[2]};
        double[] axis = M.norm(M.sub(new double[]{elbow[0], elbow[1], elbow[2]}, pivot));
        // Turn the whole arm about its own length (the elbow and wrist angles stay) until the shoulder
        // reads the target twist. Secant steps: the twist is close to linear in this turn.
        double a0 = 0, t0 = twist, a1 = 0.2;
        double t1 = turnArm(part, forearm, hand, pivot, axis, a1, zero);
        for (int i = 0; i < 4 && Math.abs(t1 - target) > 0.01 && Math.abs(t1 - t0) > 1e-4; i++) {
            double a2 = a1 + (target - t1) * (a1 - a0) / (t1 - t0);
            a0 = a1; t0 = t1; a1 = a2;
            t1 = turnArm(part, forearm, hand, pivot, axis, a1, zero);
        }
        // The twist range's middle and the behaviours' neutral twist go where the arm now is.
        // The rig is made from this pose, so this is also the untwisted Minecraft arm.
        nm.check(L.nm_agent_recentre_joint(agent, part), "fit the shoulder's twist range");
    }

    /** Puts an arm's parts on the build's pose turned by `angle` about `axis` through `pivot`; returns the shoulder twist. */
    private double turnArm(int shoulder, int forearm, int hand, double[] pivot, double[] axis, double angle, float[] zero) {
        double[] turn = M.qAxisAngle(axis, angle);
        float[] position = new float[3], rotation = new float[4];
        for (int part : new int[]{shoulder, forearm, hand}) {
            nm.check(L.nm_build_part_frame(fitted.build(), part, position, rotation), "read the arm bind frame");
            float scale = fitted.scale();
            double[] partPosition = {position[0] * scale, position[1] * scale, position[2] * scale};
            double[] p = M.add(pivot, M.rot(turn, M.sub(partPosition, pivot)));
            double[] q = M.qMul(turn, new double[]{rotation[0], rotation[1], rotation[2], rotation[3]});
            nm.check(L.nm_agent_set_part_state(agent, part, f(p), new float[]{(float) q[0], (float) q[1], (float) q[2], (float) q[3]}, zero, zero),
                    "turn the arm about its length");
        }
        float[] angles = new float[3];
        L.nm_agent_get_joint_angle(agent, shoulder, angles);
        return angles[2];
    }

    // ------------------------------------------------------------------ coordinates

    /**
     * Impulses here are given on the game's person scale (60 N s a solid shove, 200 knocks most
     * people down). A body run at scale s takes host impulses divided by s^3.5 (nm_size_scale), so
     * multiply by s^3.5 to keep that scale for the Minecraft-sized body.
     */
    private double imp(double ns) { return ns * Math.pow(fitted.scale(), 3.5); }
    private double[] imp(double[] v) { return M.mul(v, Math.pow(fitted.scale(), 3.5)); }

    public double[] toNm(double[] mc) { return new double[]{mc[0] - origin[0], -(mc[2] - origin[2]), mc[1] - origin[1]}; }
    public double[] toMc(double[] nmv) { return new double[]{nmv[0] + origin[0], nmv[2] + origin[1], -nmv[1] + origin[2]}; }

    // Motion clips and FK use the shared adult bone lengths. The SDK always receives world distances.
    double[] toRig(double[] mc) { return M.mul(toNm(mc), 1 / size.body); }
    double[] rigToMc(double[] v) { return toMc(M.mul(v, size.body)); }

    private float[] nativeRigFrames(double[][] frames) { return nativeRigFrames(McRig.flatten(frames)); }

    private float[] nativeRigFrames(float[] frames) {
        for (int i = 0; i < frames.length; i += 7) {
            for (int axis = 0; axis < 3; axis++) frames[i + axis] *= (float) size.body;
        }
        return frames;
    }
    public double[] dirToNm(double[] d) { return new double[]{d[0], -d[2], d[1]}; }
    public double[] dirToMc(double[] d) { return new double[]{d[0], d[2], -d[1]}; }
    private static float[] f(double[] v) { float[] out=new float[v.length]; for(int i=0;i<v.length;i++)out[i]=(float)v[i]; return out; }

    /** Test hook: a flat NM floor at a Minecraft height. */
    public void addFloor(double yMc) {
        if (corpseSleeping) wakeCorpse();
        L.nm_world_add_floor(world, 0, 0, (float) (yMc - origin[1]), 50);
    }

    private long lastTerrainHash;
    private StairGait stairGait;
    // The fitted Minecraft biped clears a thin rise and can lower its feet much farther than it can lift them.
    public static final double BALANCE_STEP_UP = 1.0 / 16, BALANCE_STEP_DOWN = 0.5;
    private static final float[] DOWN = {0, 0, -1};

    public static boolean canBalanceStep(double rise, double size) {
        return rise >= -BALANCE_STEP_DOWN * size - 1e-5 && rise <= BALANCE_STEP_UP * size + 1e-5;
    }

    /** Walkable surface in the same collision mesh the balancer probes for both feet, in Minecraft coordinates. */
    public double groundHeight(double x, double z, double bottom, double top) {
        float[] distance = new float[1], normal = new float[3];
        int hit = nm.check(L.nm_world_raycast(world, f(toNm(new double[]{x, top, z})),
                DOWN, (float) (top - bottom), distance, normal), "probe walking surface");
        return hit == 1 && normal[2] > 0.5f ? top - distance[0] : Double.NEGATIVE_INFINITY;
    }


    private NmBody steppedBody;

    public boolean usingStepSupport() { return stairGait != null; }

    boolean steppingOver(NmBody other) {
        return steppedBody == other && phase == Phase.ACTIVE && other.phase == Phase.DEAD;
    }

    public void stepSupport(V3 feet, V3 direction, double speed, float yaw, DoubleBinaryOperator tread) {
        stepSupport(feet, direction, speed, yaw, tread, null, null);
    }

    public void stepSupport(V3 feet, V3 direction, double speed, float yaw, DoubleBinaryOperator tread,
                            DoubleBinaryOperator obstacle, NmBody steppedBody) {
        this.steppedBody = steppedBody;
        if (stairGait == null) {
            releaseIdleArms();
            stairGait = new StairGait(this, bones, direction);
            stopWalking();
            L.nm_agent_task_stop(agent);
            L.nm_msg_send_text(agent, world, "stopAllBehaviours");
            nm.check(L.nm_agent_keyframe(agent, "lb", 1), "guide stair walking legs");
            nm.check(L.nm_agent_keyframe(agent, "uk", 1), "guide the spine and neck on stairs");
            nm.check(L.nm_agent_hold(agent, "ua", 7, 1, 0.9f), "support physical arms on stairs");
            nm.check(L.nm_agent_follow(agent, "ua", 1), "guide the arm swing on stairs");
        }
        double[][] pose = stairGait.advance(this, feet, direction, speed, yaw, tread, obstacle);
        nm.check(L.nm_rig_incoming(rig, agent, nativeRigFrames(yieldingTargets(pose))), "guide stair foot placement");
    }

    boolean footPlanted(int leg, V3 landing) {
        int bone = leg == 0 ? McRig.L_FOOT : McRig.R_FOOT;
        int part = nm.map[bone];
        if (part < 0 || (nm.check(L.nm_agent_get_part_contact(agent, part), "foot contact") & 0x40) == 0) return false;
        double[] foot = boneMc(bone);
        return Math.hypot(foot[0] - landing.x, foot[2] - landing.z) <= 0.12 * size.body
                && Math.abs(foot[1] - landing.y) <= 0.12 * size.body;
    }

    public boolean clearingStepObstacle() {
        return stairGait != null && stairGait.clearingObstacle();
    }

    public boolean stairFeetPlanted(V3 feet) {
        return stairGait != null && stairGait.onLevelTread(feet);
    }

    public void resumeFromStairs(V3 movement) {
        // Carry the last physical pose and a stable walking velocity into the dynamic balancer.
        double[][] previous = new double[bones.length][];
        double[] motion = M.mul(dirToNm(new double[]{movement.x, 0, movement.z}), 1 / size.body);
        for (int i = 0; i < bones.length; i++) {
            previous[i] = bones[i].clone();
            for (int axis = 0; axis < 3; axis++) previous[i][axis] -= motion[axis];
        }
        rebuildAndBalance(bones, previous);
    }

    public boolean finishStepSupport() {
        steppedBody = null;
        if (stairGait == null) return false;
        nm.check(L.nm_agent_keyframe(agent, "lb", 0), "release stair walking legs");
        nm.check(L.nm_agent_keyframe(agent, "uk", 0), "release the spine and neck");
        nm.check(L.nm_agent_hold(agent, "ua", 0, 0, 0), "release stair arm support");
        nm.check(L.nm_agent_follow(agent, "ua", 0), "clear stair arm targets");
        nm.check(L.nm_rig_incoming(rig, agent, null), "clear stair pose");
        stairGait = null;
        return true;
    }
    private int fallWallsUntil;
    private List<double[]> fallSurfaces = List.of();
    private boolean sweptSideWalls;

    /**
     * Solid block boxes in Minecraft coordinates, optionally tagged with a surface row, as an outward
     * wound triangle mesh (walls made of boxes don't let the balancer stand). Rebuilt only when the
     * blocks around changed, so a lying body's floor never jumps under it.
     */
    public void setTerrain(List<double[]> boxes) {
        if (boxes == null) return;
        long hash = 0xcbf29ce484222325L;
        for (double[] b : boxes) {
            hash = (hash ^ b.length) * 0x100000001b3L;
            for (double v : b) hash = (hash ^ Double.doubleToLongBits(v)) * 0x100000001b3L;
        }
        if (hash == lastTerrainHash) return;
        if (corpseSleeping) wakeCorpse();
        BlockMesh.Mesh mesh = BlockMesh.build(boxes);
        float[] pos = new float[mesh.verts.size() * 3];
        for (int i = 0; i < mesh.verts.size(); i++) {
            double[] p = toNm(mesh.verts.get(i));
            pos[i * 3] = (float) p[0]; pos[i * 3 + 1] = (float) p[1]; pos[i * 3 + 2] = (float) p[2];
        }
        int[] tri = new int[mesh.tris.size() * 3];
        for (int i = 0; i < mesh.tris.size(); i++) System.arraycopy(mesh.tris.get(i), 0, tri, i * 3, 3);
        nm.check(L.nm_world_set_mesh(world, 0, pos, mesh.verts.size(), tri, mesh.tris.size(), mesh.materialRows()), "terrain mesh");
        lastTerrainHash = hash;
    }

    public boolean needsFallTerrain(double verticalSpeed) {
        return verticalSpeed < -6 || !fallSurfaces.isEmpty();
    }

    public boolean needsSideWallTerrain(double[] motion) {
        return sweptSideWalls || fastHorizontal(motion);
    }

    private static boolean fastHorizontal(double[] motion) {
        return motion[0] * motion[0] + motion[2] * motion[2] > 12 * 12;
    }

    /** The mesh supplies ground queries. Solid boxes catch a fast body that can cross a triangle in one step. */
    public void setFallTerrain(List<double[]> terrain, double[] motion) {
        setFastTerrain(terrain, motion, false);
    }

    public void setFastTerrain(List<double[]> terrain, double[] motion, boolean includeSideWalls) {
        boolean fastFall = motion[1] < -6;
        boolean fastSide = includeSideWalls && fastHorizontal(motion);
        if (fastFall) fallWallsUntil = ticks + 8;
        if (!fastFall && !fastSide && fallSurfaces.isEmpty() && !sweptSideWalls) return;
        double[] hips = hipsMc();
        double x = hips[0], y = hips[1], z = hips[2];
        double dx = motion[0] * DT, dz = motion[2] * DT;
        double dy = motion[1] * DT;
        double minY = y - 1.5 + Math.min(0, dy);
        float[] boxes = new float[terrain.size() * 10];
        List<double[]> surfaces = new ArrayList<>();
        int count = 0;
        boolean sideWalls = false;
        for (double[] b : terrain) {
            if (b[3] <= x + Math.min(0, dx) - 1 || b[0] >= x + Math.max(0, dx) + 1
                    || b[5] <= z + Math.min(0, dz) - 1 || b[2] >= z + Math.max(0, dz) + 1) continue;
            boolean landing = ticks < fallWallsUntil && b[4] >= minY && b[4] <= y + 0.02;
            boolean side = fastSide && b[4] > y - 0.45 * size.body + Math.min(0, dy)
                    && b[1] < y + 1.25 * size.body + Math.max(0, dy);
            if (!landing && !side) continue;
            if (landing) surfaces.add(b);
            sideWalls |= side;
            int i = count++ * 10;
            double[] center = toNm(new double[]{(b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2});
            boxes[i] = (float) center[0];
            boxes[i + 1] = (float) center[1];
            boxes[i + 2] = (float) center[2];
            boxes[i + 6] = 1;
            boxes[i + 7] = (float) ((b[3] - b[0]) / 2);
            boxes[i + 8] = (float) ((b[5] - b[2]) / 2);
            boxes[i + 9] = (float) ((b[4] - b[1]) / 2);
        }
        if (count > 0 || !fallSurfaces.isEmpty() || sweptSideWalls) {
            nm.check(L.nm_world_set_walls(world, count == 0 ? null : boxes, count), "fast terrain collision boxes");
        }
        fallSurfaces = surfaces;
        sweptSideWalls = sideWalls;
    }

    private int lastMovers;

    /**
     * Things that walk into the body (players): boxes {cx, cy, cz, hx, hy, hz, vx, vy, vz} in MC
     * world (centre, half size, velocity in blocks/s). The parts can't go into them and meet them at
     * their velocity, so a player walking into a ragdoll pushes it. Set before each tick.
     */
    public void setMovers(List<double[]> boxes) {
        if (boxes.isEmpty() && lastMovers == 0) return;
        float[] f = new float[boxes.size() * 13];
        for (int i = 0; i < boxes.size(); i++) {
            double[] b = boxes.get(i);
            double[] c = toNm(new double[]{b[0], b[1], b[2]});
            double[] v = dirToNm(new double[]{b[6], b[7], b[8]});
            int o = i * 13;
            f[o] = (float) c[0]; f[o + 1] = (float) c[1]; f[o + 2] = (float) c[2];
            f[o + 6] = 1;
            f[o + 7] = (float) b[3]; f[o + 8] = (float) b[5]; f[o + 9] = (float) b[4];
            f[o + 10] = (float) v[0]; f[o + 11] = (float) v[1]; f[o + 12] = (float) v[2];
        }
        nm.check(L.nm_world_set_boxes(world, boxes.isEmpty() ? null : f, boxes.size()), "moving boxes");
        lastMovers = boxes.size();
    }

    /** Keep the vehicle at index zero while native contact impulses are accumulating. */
    public void setHostMovers(List<double[]> players, double[] vehicle, boolean playerDriver) {
        List<double[]> boxes = new ArrayList<>(players.size() + 1);
        // Keep player contacts from being reassigned to a vehicle that enters later.
        boxes.add(vehicle != null ? vehicle : new double[]{
                origin[0], origin[1] + 1024, origin[2], 0.05, 0.05, 0.05, 0, 0, 0});
        boxes.addAll(players);
        setMovers(boxes);
        int[] kinds = new int[boxes.size()];
        Arrays.fill(kinds, 1); // NM_HIT_OBJECT
        kinds[0] = playerDriver ? 16 : 0; // NM_HIT_CAR | NM_HIT_PLAYER
        nm.check(L.nm_world_set_box_kinds(world, kinds, kinds.length), "moving box kinds");
    }

    private double waterLevel = Double.NaN;
    private String buoyancyMessage;
    private boolean waterNeedsRefresh, waterTaskRunning;
    private boolean corpseSleeping;
    private int corpseAwakeUntil;
    private static final int CORPSE_SLEEP_TICKS = 24;
    private static final double CORPSE_DRIFT_SQ = 0.004 * 0.004;
    private static final double CORPSE_ROT_DOT = 0.9995;
    private static final double CORPSE_SLEEP_SPEED_SQ = 0.08 * 0.08;
    private double[][] sleepRefPose;
    private int corpseStillTicks;

    /** Water surface in Minecraft Y, or NaN when the current column is dry. */
    public void setWaterLevel(double level) {
        if (Double.compare(level, waterLevel) == 0) return;
        if (corpseSleeping) wakeCorpse();
        float surface = (float) (level - origin[1]);
        nm.check(L.nm_agent_set_water(agent, world, surface), "water level");
        waterLevel = level;
        buoyancyMessage = Double.isFinite(level)
                ? "buoyancy start=true surfacePoint=1,0," + surface / fitted.scale() + " righting=false"
                : null;
        waterNeedsRefresh = true;
        if (buoyancyMessage == null) waterTaskRunning = false;
    }

    public boolean floating() {
        return Double.isFinite(waterLevel) && L.nm_agent_in_water(agent) == 1;
    }

    public void refreshWaterAfterReaction() { waterNeedsRefresh = true; }

    private void maintainBuoyancy() {
        if (buoyancyMessage == null) return;
        boolean running = taskRunning();
        // The SDK's wet flag survives stopAllBehaviours even though its buoyancy force does not.
        // Reassert the force across a reaction and its final step without restarting face-up righting.
        if ((waterNeedsRefresh || running || waterTaskRunning) && floating()) {
            nm.check(L.nm_msg_send_text(agent, world, buoyancyMessage), "restore water buoyancy");
        }
        waterNeedsRefresh = false;
        waterTaskRunning = running;
    }

    public boolean corpseSleeping() { return corpseSleeping; }

    private void wakeCorpse() {
        if (phase != Phase.DEAD) return;
        if (corpseSleeping) {
            // Reset the SDK's resting clock before stepping on changed terrain.
            nm.check(L.nm_agent_add_velocity(agent, new float[3]), "wake sleeping corpse");
            corpseSleeping = false;
        }
        // Native resting flags can still describe the previous frame while an impulse is queued.
        corpseAwakeUntil = ticks + 10;
        corpseStillTicks = 0;
        sleepRefPose = null;
    }

    /** Corpses stay as collision bodies while asleep. The Forge host keeps checking their surroundings. */
    public boolean sleepCorpse(boolean moverNearby) {
        if (phase != Phase.DEAD || Double.isFinite(waterLevel) || gravityGrip != null || !tethers.isEmpty()) return false;
        if (moverNearby) {
            wakeCorpse();
            return false;
        }
        if (ticks < corpseAwakeUntil || !fallSurfaces.isEmpty()) return false;
        if (!corpseSleeping) {
            corpseSleeping = (severedMask == 0 && L.nm_agent_is_resting(agent, world) == 1)
                    || corpseStillTicks >= CORPSE_SLEEP_TICKS;
        }
        return corpseSleeping;
    }

    private void updateCorpseStillness() {
        if (phase != Phase.DEAD) return;
        if (gravityGrip != null || !tethers.isEmpty() || Double.isFinite(waterLevel)
                || !fallSurfaces.isEmpty() || ticks < corpseAwakeUntil || bones == null) {
            corpseStillTicks = 0;
            sleepRefPose = null;
            return;
        }
        if (sleepRefPose == null || sleepRefPose.length != bones.length) {
            sleepRefPose = new double[bones.length][];
            for (int i = 0; i < bones.length; i++) sleepRefPose[i] = bones[i].clone();
            corpseStillTicks = 0;
            return;
        }
        double maxD2 = 0;
        double minDot = 1.0;
        for (int i = 0; i < bones.length; i++) {
            double[] cur = bones[i];
            double[] ref = sleepRefPose[i];
            double dx = cur[0] - ref[0], dy = cur[1] - ref[1], dz = cur[2] - ref[2];
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > maxD2) maxD2 = d2;
            double dot = Math.abs(cur[3] * ref[3] + cur[4] * ref[4] + cur[5] * ref[5] + cur[6] * ref[6]);
            if (dot < minDot) minDot = dot;
        }
        nm.check(L.nm_agent_get_part_velocity(agent, 0, velocity, null), "pelvis velocity");
        double speedSq = velocity[0] * velocity[0] + velocity[1] * velocity[1] + velocity[2] * velocity[2];
        if (maxD2 <= CORPSE_DRIFT_SQ && minDot >= CORPSE_ROT_DOT && speedSq <= CORPSE_SLEEP_SPEED_SQ) {
            corpseStillTicks++;
        } else {
            corpseStillTicks = 0;
            for (int i = 0; i < bones.length; i++) {
                System.arraycopy(bones[i], 0, sleepRefPose[i], 0, bones[i].length);
            }
        }
    }

    // ------------------------------------------------------------------ stepping

    public void tick() {
        tick(true);
    }

    public void tick(boolean allowIdleArms) {
        tick(allowIdleArms, false);
    }

    public void tick(boolean allowIdleArms, boolean allowRunning) {
        ticks++;
        if (ticks<yieldingUntil) {
            for (int i=0;i<compliance.length;i++) compliance[i]*=ticks+5<yieldingUntil?.91:.60;
        }
        if (retractTicks > 0) {
            retractTicks--;
            readGripParts();
            retractWrist(McRig.R_HAND);
            retractWrist(McRig.L_HAND);
        }
        boolean upper = requestUpper && ticks >= partialRetryAt && phase == Phase.ACTIVE && !bodyImpact
                && stairGait == null && landingFrom == null && leftGrip == null && gravityGrip == null
                && severedMask == 0 && balancing();
        requestUpper = false;
        if (!upper) stopPartial();
        if (aimingNow() || upper) {
            if (idleArmTicks > 0) releaseArmTargets();
            double[][] pose = upperPose;
            int stiffness = 6;
            if (aimMc != null) {
                stiffness = reaching ? (ticks < reachStrikeUntil ? 11 : 7) : 14;
                double[] aim = dirToNm(M.sub(aimMc, chestMc()));
                pose = reaching ? McRig.reachingArms(bones, aim)
                        : humanoidGun ? McRig.humanoidGunPose(bones, aim, gunLeftMain, pistolGrip, gunElevation)
                        : gunPose ? McRig.raisedGunArms(bones, aim, gunLeftMain) : McRig.aimingArms(bones, aim);
            } else if (pose == null) {
                pose = McRig.locomotionArms(bones, M.smoothstep(1.5, 2.4, walkingPace));
            }
            if (upper && !partial) {
                // UPPER never pins the pelvis. A hard impulse or loss of balance can break the hold.
                nm.check(L.nm_agent_partial(agent, NmLib.NM_PARTIAL_UPPER), "start upper-body physics");
                partial = true;
                // Let the balancer move the spine. Arm targets retain their own strength below.
                nm.check(L.nm_agent_hold(agent, "ub", 6, 1, .8f), "support upper body");
                nm.check(L.nm_agent_follow(agent, "ub", .42f), "blend upper-body targets");
            }
            nm.check(L.nm_agent_hold(agent, "ua", stiffness, 1, 1), "support the arms");
            nm.check(L.nm_agent_follow(agent, "ua", 1), "guide the arms");
            // The wounded joints yield to these targets physically. Apply the visual
            // droop once to the final skin, never to the target and the skin together.
            nm.check(L.nm_rig_incoming(rig, agent, nativeRigFrames(yieldingTargets(pose))), "set upper-body targets");
            aimHeld = true;
        } else if (allowRunning && walkStick && !bodyContact && !fallen() && walkingPace > 1.5) {
            nm.check(L.nm_agent_hold(agent, "ua", 6, 1, 0.9f), "support running arms");
            nm.check(L.nm_agent_follow(agent, "ua", 1), "guide running arms");
            double blend = M.smoothstep(1.5, 2.4, walkingPace);
            nm.check(L.nm_rig_incoming(rig, agent, nativeRigFrames(yieldingTargets(McRig.locomotionArms(bones, blend)))), "follow running stride");
            aimHeld = true;
        } else if (allowIdleArms && phase == Phase.ACTIVE && !bodyContact && stairGait == null
                && landingFrom == null && leftGrip == null && settledStanding() && !taskRunning() && movingSlowly(0.30)) {
            if (aimHeld) releaseIdleArms();
            if (++idleArmTicks == 1) {
                nm.check(L.nm_agent_hold(agent, "ua", 6, 1, 0.9f), "support resting arms");
                nm.check(L.nm_agent_follow(agent, "ua", 1), "guide resting arms");
            }
            nm.check(L.nm_rig_incoming(rig, agent, nativeRigFrames(yieldingTargets(McRig.restingArms(bones)))), "set the resting arm pose");
        } else {
            releaseIdleArms();
        }
        upperPose = null;
        bodyContact = false;
        bodyImpact = false;
        bodyClosingSpeed = 0;
        if (phase == Phase.GETUP) {
            nm.check(L.nm_rig_incoming(rig, agent, nativeRigFrames(getUp.advance(ticks, size))), "play get-up frame");
        }
        steerFacing();
        double[] before = phase != Phase.GETUP && !fallSurfaces.isEmpty() ? hipsMc() : null;
        maintainBuoyancy();
        tethers.keySet().retainAll(tetherRequested);
        // Later actions can clear the SDK's pending messages. Submit after all of them.
        if (limbInjury.pending()) limbInjury.flush(taskRunning(),
                message -> nm.check(L.nm_msg_send_text(agent, world, message), "limb injury"));
        if (gravityGrip != null) {
            // Follow the aim through physics substeps, with no pose rewrites or collision bypass.
            for (int step = 0; step < 3; step++) {
                driveGravityGrip(DT / 3);
                nm.check(L.nm_agent_step(agent, world, DT / 3), "gravity grip physics step");
            }
        } else if (!tethers.isEmpty() && phase == Phase.DEAD) {
            // Solve against native poses between small steps; one force per game
            // tick cannot hold the weight of a whole articulated hanging body.
            for (int step = 0; step < 3; step++) {
                for (var rope : tethers.values()) solveTether(rope, DT / 3);
                nm.check(L.nm_agent_step(agent, world, DT / 3), "tethered physics step");
                for (var rope : tethers.values()) projectTether(rope);
            }
        } else nm.check(L.nm_agent_step(agent, world, DT), "physics step");
        if (partial && L.nm_agent_partial_state(agent) != 1) {
            // The SDK broke the animation. Give recovery exclusive control for the next steps.
            partialRetryAt = ticks + 8;
            releaseIdleArms();
        }
        tetherRequested.clear();
        readPose();
        if (before != null) preventFloorCrossing(before, hipsMc());
        updateCorpseStillness();
        if (landingFrom != null && landingTick == NAVIGATION_LANDING_TICKS) {
            landingFrom = null;
            rebuildAndBalance(bones, null);
        }
    }

    public boolean idleArmsReady() { return idleArmTicks >= 16; }

    /**
     * Raise both arms toward `targetMc` (MC world), hands together in front (a drawn bow), from the next tick on;
     * null lowers them. Only while standing or walking on its own: falls, stairs, landings and grabs come first.
     */
    public void aimGunAt(double[] targetMc, boolean leftMain) {
        aimAt(targetMc);
        gunPose = true;
        gunLeftMain = leftMain;
    }

    public void aimHumanoidGunAt(double[] targetMc, boolean leftMain, boolean pistol, double elevation) {
        aimGunAt(targetMc, leftMain);
        humanoidGun = true;
        pistolGrip = pistol;
        gunElevation = elevation;
    }

    public void aimAt(double[] targetMc) {
        gunPose = humanoidGun = false;
        reaching = false;
        aimMc = targetMc == null ? null : targetMc.clone();
    }

    public void reachAt(double[] targetMc) {
        aimAt(targetMc);
        reaching = targetMc != null;
    }

    public void strikeReach(double[] targetMc) {
        reachAt(targetMc);
        reachStrikeUntil = ticks + 6;
    }

    public boolean aiming() { return aimHeld; }

    /** The host supplies at most one upper-body target per step, in this rig's current chest frame. */
    public void requestPartial(double[][] pose) {
        requestUpper = true;
        upperPose = pose;
    }

    public double[][] poseForAnimation() {
        double[][] pose = new double[bones.length][];
        for (int i = 0; i < bones.length; i++) pose[i] = bones[i].clone();
        return pose;
    }

    public boolean partialActive() { return partial && L.nm_agent_partial_state(agent) == 1; }

    public void stopPartial() {
        requestUpper = false;
        upperPose = null;
        if (!partial) return;
        nm.check(L.nm_agent_partial(agent, NmLib.NM_PARTIAL_OFF), "release upper-body physics");
        partial = false;
        releaseArmTargets();
    }

    public boolean startGroundInjury(int renderPart, double[] woundMc) {
        releaseIdleArms();
        return GroundInjury.start(nm, agent, world, fitted.scale(), renderPart, woundMc == null ? null : toNm(woundMc));
    }

    public void stopGroundInjury() { GroundInjury.stop(nm, agent, world); }

    void impactMessage(String message) { nm.check(L.nm_msg_send_text(agent, world, message), "impact reaction"); }
    void impactReactions(int bits) { nm.check(L.nm_agent_set_reactions(agent, bits), "impact reactions"); }
    double impactScale() { return fitted.scale(); }

    /**
     * Turn the body to face `targetMc` (MC world; the head looks at it too), from the next tick on; null lets it be.
     * The turning is Delirium's own: bodyBalance's body turn swings the pelvis toward its headLookPos as the feet step.
     * While walking under the stick, the stick's heading takes the turn's place.
     */
    public void faceToward(double[] targetMc) {
        faceMc = targetMc == null ? null : targetMc.clone();
    }

    /**
     * bodyBalance picks its body turn by chance every second or two (GTA's defaults: mostly none, else left, right,
     * away...). Always to the target: headLookPos, which the stick sets while walking and faceToward otherwise.
     */
    private static final String TURN_TO_TARGET = "bodyBalance useBodyTurn=true turnOffProb=0 turn2TargetProb=1"
            + " turn2VelProb=0 turnAwayProb=0 turnLeftProb=0 turnRightProb=0";

    private boolean facingNow() {
        return faceMc != null && phase == Phase.ACTIVE && stairGait == null && landingFrom == null
                && leftGrip == null && !fallen();
    }

    /** Standing turn: shuffle round once this far off (deg), stop within the second. */
    static final double TURN_START = 35, TURN_DONE = 12, TURN_STICK = 0.25;
    private boolean walkStick, turnStick, navigationTurning;
    private boolean coordinatedTurnActive;
    private double walkingPace;
    private final LimbInjuryState limbInjury = new LimbInjuryState();

    // For an incoming pose the servo error is (target - measured). Move only
    // the struck chain's targets toward their measured frames to unload it.
    private final double[] compliance = new double[McRig.BONES];
    private int yieldingUntil;
    private int lastStrike=-1000;
    private double imbalance;

    private double[][] yieldingTargets(double[][] targets) {
        if (ticks>=yieldingUntil || phase!=Phase.ACTIVE || bones==null) return targets;
        double[][] result=targets.clone();
        for (int i=0;i<McRig.BONES;i++) {
            double give=compliance[i];
            if (give<.001) continue;
            double[] t=targets[i], actual=bones[i];
            double[] rot=M.slerp(Arrays.copyOfRange(t,3,7),Arrays.copyOfRange(actual,3,7),give);
            result[i]=new double[]{M.lerp(t[0],actual[0],give),M.lerp(t[1],actual[1],give),
                    M.lerp(t[2],actual[2],give),rot[0],rot[1],rot[2],rot[3]};
        }
        return result;
    }

    public double jointGive(int renderPart) {
        return ticks<yieldingUntil ? compliance[McRig.PART_BONE[renderPart]] : 0;
    }

    /** Point impulse in world coordinates. Preserve the running balance task during a bind. */
    public void weaponImpulse(int renderPart,double[] point,double[] impulse,double give) {
        int bone=McRig.PART_BONE[renderPart], part=nm.map[bone];
        if (part<0 || phase==Phase.DEAD || (severedMask() & (1<<renderPart))!=0) return;
        // The drawn arm can be extended much further than its physical counterpart.
        // Bound the moment arm around the actual rigid body to avoid a spurious spin.
        readGripParts();
        double[] center=gripHand(bone);
        double[] at=M.add(center,M.limit(M.sub(point,center),.24*size.body));
        nm.check(L.nm_agent_apply_impulse(agent,part,f(toNm(at)),f(dirToNm(imp(impulse)))), "weapon contact");
        if (give<=0 || phase!=Phase.ACTIVE) return;
        if (ticks>=yieldingUntil) Arrays.fill(compliance,0);
        yieldingUntil=ticks+10;
        double weight=Math.min(.94,give);
        compliance[bone]=Math.max(compliance[bone],weight);
        int parent=McRig.PARENT[bone];
        if (parent>McRig.HIPS) compliance[parent]=Math.max(compliance[parent],weight*.45);
        for (int i=bone+1;i<McRig.BONES && McRig.PARENT[i]==i-1 && bone>=McRig.L_ARM;i++)
            compliance[i]=Math.max(compliance[i],weight*.75);
    }

    public boolean recoveringBalance() {
        return ticks<yieldingUntil || ticks-lastStrike<32;
    }

    /** Project the centre of mass 90 ms ahead and measure its distance from the support segment. */
    public double recordStrike(double load) {
        float[] c=new float[3], v=new float[3];
        nm.check(L.nm_agent_get_com(agent,c,v),"combat balance");
        double[] a=boneMc(McRig.L_FOOT), b=boneMc(McRig.R_FOOT);
        double[] predicted=toMc(new double[]{c[0]+.09*v[0],c[1]+.09*v[1],c[2]});
        double dx=b[0]-a[0], dz=b[2]-a[2];
        double t=M.clamp(((predicted[0]-a[0])*dx+(predicted[2]-a[2])*dz)/Math.max(.0001,dx*dx+dz*dz),0,1);
        if (Math.abs(a[1]-b[1])>.14*size.body) t=a[1]<b[1]?0:1;
        double offset=Math.hypot(predicted[0]-a[0]-t*dx,predicted[2]-a[2]-t*dz)/size.body;
        double carry=imbalance*Math.exp(-Math.max(0,ticks-lastStrike)/23.);
        lastStrike=ticks;
        imbalance=Math.min(1.65,carry+load+M.clamp((offset-.09)*1.4,0,.32));
        return imbalance;
    }

    public void setLimbInjury(int limb, double severity) {
        boolean attached = (severedMask & (3 << (2 + limb * 2))) == 0;
        limbInjury.set(limb, attached && phase != Phase.DEAD ? severity : 0);
    }

    private double[][] injuredPose(double[][] pose) {
        if (!limbInjury.active() || phase != Phase.ACTIVE || bodyContact || severedMask != 0 || fallen()) return pose;
        return limbInjury.pose(pose, walkStick);
    }
    private double turnExitSpeed = Double.POSITIVE_INFINITY;
    private double turnDirection;
    private double closestTurnAngle;
    private int turnStallTicks;
    private int navigationTurnStarted;
    private int guidedTick = Integer.MIN_VALUE / 2;

    private void steerFacing() {
        if (navigationTurning || !facingNow()) {
            if (turnStick) endTurnStick();
            return;
        }
        double[] at = M.mul(toNm(faceMc), 1.0 / fitted.scale());
        nm.check(L.nm_msg_send_text(agent, world, TURN_TO_TARGET + " useHeadLook=true headLookPos="
                + at[0] + "," + at[1] + "," + at[2]), "turn to face");
        if (walkStick) return;
        if (ticks - guidedTick <= 2) {
            // The host is moving the body (followNavigation: strafing, short moves): a stick and nudge of our own
            // fight its pull and tip the body over its pelvis. The body turn alone swings it as it steps.
            if (turnStick) endTurnStick();
            return;
        }
        // Both feet planted, the body turn only twists the hips (a third of a right angle at most): the balancer
        // steps only to keep its balance. A gentle stick toward the target (Delirium's own walk) makes it step
        // round there, the body turn swinging the pelvis with each step.
        double[] hips = hipsMc();
        double dx = faceMc[0] - hips[0], dz = faceMc[2] - hips[2];
        double len = Math.hypot(dx, dz);
        if (len < 0.3) {
            if (turnStick) endTurnStick();
            return;
        }
        double[] f = facingMc();
        double off = Math.toDegrees(Math.acos(M.clamp((f[0] * dx + f[1] * dz) / len, -1, 1)));
        if (!turnStick && off < TURN_START || turnStick && off < TURN_DONE) {
            if (turnStick) endTurnStick();
            return;
        }
        turnStick = true;
        double ux = dx / len, uz = dz / len;
        if (off > 100) {
            // Far behind, the balancer walks backwards to it instead of turning (its yaw keeps the pelvis on the
            // reverse of a heading that far round): turn through a quarter toward the nearer side first.
            double side = f[0] * uz - f[1] * ux >= 0 ? 1 : -1;
            ux = -f[1] * side;
            uz = f[0] * side;
            double[] m = M.mul(toNm(new double[]{hips[0] + ux * 3, faceMc[1], hips[2] + uz * 3}), 1.0 / fitted.scale());
            nm.check(L.nm_msg_send_text(agent, world, TURN_TO_TARGET + " headLookPos=" + m[0] + "," + m[1] + "," + m[2]),
                    "turn through a quarter");
        }
        nm.check(L.nm_agent_set_stick(agent, 1, 0, (float) TURN_STICK, (float) Math.atan2(-ux, -uz)), "turn on the spot");
        // The stick's own push barely moves a body at rest: lean it slowly that way so it steps.
        nudge(ux, uz, TURN_SPEED);
    }

    static final double TURN_SPEED = 0.4;

    /** Accelerate the centre of mass a little toward `speed` (blocks/s) along unit MC (x, z). */
    private void nudge(double x, double z, double speed) {
        nm.check(L.nm_agent_get_com(agent, null, velocity), "walking velocity");
        double ax = (speed * x - velocity[0]) * 0.18, ay = (-speed * z - velocity[1]) * 0.18;
        double scale = 0.22 / Math.max(0.22, Math.hypot(ax, ay));
        nm.check(addAttachedVelocity( new float[]{(float) (ax * scale), (float) (ay * scale), 0}), "walking acceleration");
    }

    private void endTurnStick() {
        turnStick = false;
        if (!walkStick) nm.check(L.nm_agent_set_stick(agent, 0, 0, 0, 0), "stop turning");
    }

    /** Shuffling round to face its target (faceToward) while standing. */
    public boolean turningOnTheSpot() { return turnStick; }

    /** Where the body faces, flat (MC world, unit x z). */
    public double[] facingMc() {
        double[] hip = bones[McRig.HIPS];
        double[] f = M.rot(new double[]{hip[3], hip[4], hip[5], hip[6]}, new double[]{0, -1, 0});
        double len = Math.hypot(f[0], f[1]);
        return len < 1e-6 ? new double[]{0, 1} : new double[]{f[0] / len, -f[1] / len};
    }

    private boolean aimingNow() {
        return aimMc != null && phase == Phase.ACTIVE && stairGait == null && landingFrom == null
                && leftGrip == null && !fallen();
    }

    private void releaseIdleArms() {
        stopPartial();
        releaseArmTargets();
    }

    private void releaseArmTargets() {
        if (idleArmTicks == 0 && !aimHeld) return;
        idleArmTicks = 0;
        aimHeld = false;
        nm.check(L.nm_agent_hold(agent, "ua", 0, 0, 0), "release resting arm support");
        nm.check(L.nm_agent_follow(agent, "ua", 0), "release resting arm targets");
        nm.check(L.nm_rig_incoming(rig, agent, null), "clear the resting arm pose");
    }

    public boolean navigationLanding() { return landingFrom != null; }

    public void startNavigationLanding() {
        releaseIdleArms();
        landingFrom = bones;
        landingTick = 0;
        nm.check(L.nm_agent_keyframe(agent, "fb", 1), "hold the physical landing pose");
    }

    /** Blend the airborne rig into a planted stance at the position resolved by navigation. */
    public void guideNavigationLanding(double[] feet, float yaw) {
        guideNavigationLanding(feet, yaw, false);
    }

    public void guideNavigationLanding(double[] feet, float yaw, boolean ascendingBlock) {
        double[] root = toRig(new double[]{feet[0], feet[1] + standingHipHeight(), feet[2]});
        double[][] target = McRig.bipedPose(root, yaw, 0, 0, 0);
        // Hold the rig over the vanilla jump arc until its feet actually reach the upper tread.
        if (!ascendingBlock) landingTick++;
        double progress = ascendingBlock ? .5 : M.smoothstep(0, 1, landingTick / (double) NAVIGATION_LANDING_TICKS);
        double[][] frame = McRig.blend(landingFrom, target, progress);
        double[] shift = M.sub(root, frame[McRig.HIPS]);
        for (double[] bone : frame) {
            for (int axis = 0; axis < 3; axis++) bone[axis] += shift[axis];
        }
        nm.check(L.nm_rig_incoming(rig, agent, nativeRigFrames(frame)), "guide the physical landing pose");
    }

    public void cancelNavigationLanding() {
        if (landingFrom == null) return;
        landingFrom = null;
        L.nm_agent_keyframe(agent, "fb", 0);
        L.nm_rig_incoming(rig, agent, null);
    }

    /** Recover the body as a unit if its pelvis still crosses a landing surface in one tick. */
    private void preventFloorCrossing(double[] before, double[] after) {
        double descent = before[1] - after[1];
        if (!(descent > 0)) return;
        double floor = Double.NEGATIVE_INFINITY;
        for (double[] box : fallSurfaces) {
            double top = box[4];
            if (before[1] < top - 0.02 || after[1] >= top) continue;
            double t = Math.max(0, (before[1] - top) / descent);
            double x = before[0] + (after[0] - before[0]) * t;
            double z = before[2] + (after[2] - before[2]) * t;
            if (x >= box[0] && x <= box[3] && z >= box[2] && z <= box[5]) floor = Math.max(floor, top);
        }
        if (!Double.isFinite(floor)) return;
        shiftBody(new double[]{0, 0, floor + 0.14 - after[1]}, new double[3], true);
        fallWallsUntil = ticks + 8;
    }

    /** Keep the impulse's local limb motion when giving the body the host's outgoing velocity. */
    public void launch(double[] motion) {
        loosenForFreeMotion();
        nm.check(addAttachedVelocity(f(dirToNm(M.sub(motion, motionMc())))), "transfer the launch velocity");
    }

    private void loosenForFreeMotion() {
        stopPartial();
        wakeCorpse();
        refreshWaterAfterReaction();
        if (phase != Phase.DEAD) {
            L.nm_agent_task_stop(agent);
            L.nm_msg_send_text(agent, world, "stopAllBehaviours");
            nm.check(L.nm_agent_task_relax(agent, 2, 0.75f), "loosen the launched body");
        }
    }

    private static final class GravityGrip {
        final int part;
        double[] anchor;
        double[] wanted;
        final float[] pos = new float[3], rot = new float[4];
        final float[] linear = new float[3], angular = new float[3];
        boolean tethered;
        double[] local;
        double[] position() { return new double[]{pos[0], pos[1], pos[2]}; }
        double[] rotation() { return new double[]{rot[0], rot[1], rot[2], rot[3]}; }

        GravityGrip(int part, double[] anchor) {
            this.part = part;
            this.anchor = this.wanted = anchor;
        }
    }

    private GravityGrip gravityGrip;
    private static final float GRIP_SLACK = .025f;

    /** Store the precise grab point in its native part's local space. */
    public boolean startGravityGrip(int renderPart, double[] point) {
        int part = nm.map[McRig.PART_BONE[renderPart]];
        if (gravityGrip != null || part < 0 || detachedNative(part)) return false;
        cancelGetUp();
        aimAt(null);
        faceToward(null);
        lookAlong(null);
        loosenForFreeMotion();
        GravityGrip grip = new GravityGrip(part, toNm(point));
        nm.check(L.nm_agent_get_part_transform(agent, part, grip.pos, grip.rot), "gravity grip attachment");
        grip.local = M.rot(M.qConj(grip.rotation()), M.sub(grip.anchor, grip.position()));
        try {
            nm.check(L.nm_agent_leash(agent, part, f(grip.anchor), f(grip.anchor), GRIP_SLACK), "attach gravity grip");
            grip.tethered = true;
        } catch (UnsatisfiedLinkError olderSdk) {
            // Older external profiles can still grip with the point impulse alone.
        }
        gravityGrip = grip;
        return true;
    }

    public boolean moveGravityGrip(double[] anchor) {
        if (gravityGrip == null || detachedNative(gravityGrip.part)) return false;
        wakeCorpse();
        gravityGrip.wanted = toNm(anchor);
        return true;
    }

    public void stopGravityGrip() {
        if (gravityGrip != null && gravityGrip.tethered && agent != null)
            nm.check(L.nm_agent_unleash(agent, gravityGrip.part), "release gravity grip");
        gravityGrip = null;
    }

    private void driveGravityGrip(float dt) {
        GravityGrip grip = gravityGrip;
        int part = grip.part;
        if (grip.tethered) {
            // A short, freely rotating native leash supports the weight at the original contact.
            double[] error = M.sub(grip.wanted, grip.anchor);
            grip.anchor = M.add(grip.anchor, M.limit(M.mul(error, 1 - Math.exp(-12 * dt)), 26 * dt));
            nm.check(L.nm_agent_leash(agent, part, null, f(grip.anchor), GRIP_SLACK), "move gravity grip");
        }
        nm.check(L.nm_agent_get_part_transform(agent, part, grip.pos, grip.rot), "gravity grip pose");
        nm.check(L.nm_agent_get_part_velocity(agent, part, grip.linear, grip.angular), "gravity grip point velocity");
        double[] arm = M.rot(grip.rotation(), grip.local);
        double[] point = M.add(grip.position(), arm);
        double[] linear = vector(grip.linear);
        double[] velocity = M.add(linear, M.cross(vector(grip.angular), arm));
        double[] offset = M.sub(grip.wanted, point);
        double distance = M.len(offset);
        // A long pickup needs a faster reel than the leash alone. Slow down before the anchor.
        double[] wanted = M.limit(M.mul(offset, 13), Math.min(29, Math.sqrt(48 * distance)));
        if (distance < 2) {
            // Passive drag bleeds off excess pendulum speed after a fast swing.
            nm.check(L.nm_agent_get_part_velocity(agent, 0, grip.linear, null), "gravity grip swing");
            double[] swing = vector(grip.linear);
            if (M.len(swing) > 1.5) {
                double drag = (2 - distance) * .95 * dt;
                nm.check(L.nm_agent_get_part_transform(agent, 0, grip.pos, grip.rot), "gravity grip pivot");
                nm.check(L.nm_agent_apply_impulse(agent, 0, grip.pos, f(M.mul(swing, -drag / fitted.inverseBodyMass()))),
                        "damp gravity grip swing");
            }
        }
        double[] localDelta = M.sub(wanted, velocity);
        double speed = M.len(localDelta);
        if (speed < .001) return;
        double[] axis = M.mul(localDelta, 1 / speed);
        double[] lever = M.cross(arm, axis);
        var shape = fitted.contactShapes()[part];
        double inverseMass = shape.inverseMass() + shape.inverseInertia() * M.dot(lever, lever);
        double mass = Math.max(1 / inverseMass, Math.min(.095, .024 * distance) / fitted.inverseBodyMass());
        double impulse = Math.min(speed * 1.5 * mass, 100 * dt / fitted.inverseBodyMass());
        nm.check(L.nm_agent_apply_impulse(agent, part, f(point), f(M.mul(axis, impulse))), "pull gravity grip");
    }

    private static double[] vector(float[] values) {
        return new double[]{values[0], values[1], values[2]};
    }

    /** Follow the height resolved by vanilla while the limbs keep their physical motion. */
    public void followLaunchHeight(double hipsY, double speed) {
        double rise = hipsY - hipsMc()[1];
        double[] motion = motionMc();
        // Match the host's vertical collision and give horizontal knockback vanilla-like air drag.
        double[] change = {-motion[0] * 0.09, speed - motion[1], -motion[2] * 0.09};
        if (Math.abs(rise) > 1e-4 || M.dot(change, change) > 1e-4) {
            shiftBody(new double[]{0, 0, rise}, dirToNm(change), false);
        }
    }

    /** Follow a collision-resolved navigation position with the current physical pose and limb motion. */
    public void followNavigation(double[] targetHips, double[] targetMotion) {
        if (targetMotion[0] * targetMotion[0] + targetMotion[2] * targetMotion[2] > 0.25 * 0.25) guidedTick = ticks;
        double[] offset = M.sub(targetHips, hipsMc());
        double[] change = M.sub(targetMotion, motionMc());
        shiftBody(dirToNm(offset), dirToNm(change), false);
    }

    /** Apply the block solver's correction, preserving motion along the surface. */
    public void correctTerrainOverlap(double[] offset) {
        double[] motion = motionMc();
        double[] change = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            if (offset[axis] * motion[axis] < 0) change[axis] = -motion[axis];
        }
        shiftBody(dirToNm(offset), dirToNm(change), false);
    }

    private void shiftBody(double[] offset, double[] motionChange, boolean stopDescent) {
        int parts = partBuffer.count;
        partBuffer.read(agent, "body transforms");
        float[] states = partBuffer.withVelocities(agent);
        for (int i = 0; i < parts; i++) {
            if (detachedNative(i)) continue;
            int at = i * PartStateBuffer.STATE;
            for (int axis = 0; axis < 3; axis++) {
                states[at + axis] += (float) offset[axis];
                states[at + 7 + axis] += (float) motionChange[axis];
            }
            if (stopDescent) states[at + 9] = Math.max(0, states[at + 9]);
        }
        nm.check(L.nm_agent_set_part_states(agent, states, parts), "move physical body");
        readPose();
    }

    private void readPose() {
        L.nm_rig_pose(rig, agent, poseBuf);
        L.nm_agent_get_part_transforms(agent, pelvisBuf, 1);
        double[] pq = {pelvisBuf[3], pelvisBuf[4], pelvisBuf[5], pelvisBuf[6]};
        double[] hips = M.add(new double[]{pelvisBuf[0], pelvisBuf[1], pelvisBuf[2]}, M.rot(pq, hipsOffset));
        int hb = McRig.BONES * 4;
        for (int i = 0; i < 3; i++) poseBuf[hb + i] = (float) (hips[i] / size.body);
        bones = McRig.fromRigPose(poseBuf);
        if (ledgeCaught) readGripParts();
    }

    private final float[] pelvisBuf = new float[7];
    private double[] hipsOffset = {0, 0, 0};

    /** Advance once per host tick. Only the shared visible / hit pose changes, never the balance rig. */
    public void lookAlong(double[] directionMc) {
        if (directionMc == null || phase != Phase.ACTIVE || leftGrip != null || fallen()) {
            gazeRotation = null;
            return;
        }
        double[] front = facingMc();
        double forward = Math.atan2(front[0], front[1]);
        double horizontal = Math.hypot(directionMc[0], directionMc[2]);
        double yaw = horizontal < 1e-4 ? forward : Math.atan2(directionMc[0], directionMc[2]);
        double pitch = -Math.atan2(directionMc[1], Math.max(.35 * size.body, horizontal));
        double limit = Math.toRadians(60);
        double target = forward + M.clamp(Math.IEEEremainder(yaw - forward, 2 * Math.PI), -limit, limit);
        if (gazeRotation == null) {
            gazeYaw = forward;
            gazePitch = 0;
        }
        gazeYaw += M.clamp(.4 * Math.IEEEremainder(target - gazeYaw, 2 * Math.PI), -.26, .26);
        gazeYaw = forward + M.clamp(Math.IEEEremainder(gazeYaw - forward, 2 * Math.PI), -limit, limit);
        gazePitch += .35 * (M.clamp(pitch, Math.toRadians(-22), Math.toRadians(27)) - gazePitch);
        gazeRotation = headRotation(gazeYaw, gazePitch);
    }

    private static double[] headRotation(double yaw, double pitch) {
        return M.qMul(McRig.qz(yaw), M.qAxisAngle(new double[]{1,0,0}, pitch));
    }

    /** Mirrors the physical render branch, including brief steps without vanilla ground contact. */
    public boolean showingHumanoidGun() {
        return humanoidGun && !ledgeCaught && aimingNow() && !bodyContact && (severedMask() & 0x3c) == 0;
    }

    public double[] renderState() {
        if (!ledgeCaught) {
            double[][] visible = bones;
            if (showingHumanoidGun()) {
                double[] direction = dirToNm(M.sub(aimMc, headMc()));
                visible = McRig.humanoidGunPose(bones, direction, gunLeftMain, pistolGrip, gunElevation);
            } else if (aimingNow() && !reaching && !bodyContact) {
                double[] direction = dirToNm(M.sub(aimMc, headMc()));
                visible = gunPose && (severedMask() & 0x3c) == 0
                        ? McRig.raisedGunArms(bones, direction, gunLeftMain) : bones.clone();
                // The balance controller can look along a backwards step. Use the shot target
                // for the head in the shared render and projectile-hit pose.
                double[] head = bones[McRig.HEAD_B].clone();
                double horizontal = Math.hypot(direction[0], direction[1]);
                if (horizontal > 1e-5) {
                    double yaw = Math.atan2(direction[0], -direction[1]);
                    double pitch = -Math.atan2(direction[2], horizontal);
                    System.arraycopy(headRotation(yaw, pitch), 0, head, 3, 4);
                    visible[McRig.HEAD_B] = head;
                }
            } else if (gazeRotation != null && phase == Phase.ACTIVE) {
                visible = bones.clone();
                visible[McRig.HEAD_B] = bones[McRig.HEAD_B].clone();
                System.arraycopy(gazeRotation, 0, visible[McRig.HEAD_B], 3, 4);
            }
            return detachedState(McRig.renderState(injuredPose(visible), origin, size));
        }
        double[][] visible = bones.clone();
        // Rig FK keeps limb lengths fixed. The physical wrist can lie past it while a hand bears weight.
        // Keep shoulders attached to the torso and let the mesh bridge the elbow to the actual wrist.
        alignGrippingArm(visible, McRig.L_FORE, McRig.L_HAND, leftGrip);
        alignGrippingArm(visible, McRig.R_FORE, McRig.R_HAND, rightGrip);
        return detachedState(McRig.renderState(visible, origin, size));
    }

    private void alignGrippingArm(double[][] visible, int forearm, int hand, double[] grip) {
        double[] physical = gripHand(hand);
        if (M.len(M.sub(physical, grip)) > 0.17) return;
        double[] offset = M.limit(M.sub(physical, boneMc(hand)), 0.44);
        visible[forearm] = bones[forearm].clone();
        double[] translation = M.mul(dirToNm(offset), 1 / size.body);
        for (int axis = 0; axis < 3; axis++) visible[forearm][axis] += translation[axis];
    }

    /** Pelvis (hips bone) in MC world. */
    public double[] hipsMc() {
        return boneMc(McRig.HIPS);
    }

    public double[] headMc() {
        return boneMc(McRig.HEAD_B);
    }

    public double[] headCenterMc() {
        return toMc(McRig.headCenter(bones[McRig.HEAD_B], size));
    }

    public boolean finite() {
        for (double[] b : bones) for (double v : b) if (!Double.isFinite(v)) return false;
        return true;
    }

    public boolean acceptsBodyContacts() {
        return agent != null && phase != Phase.GETUP && !navigationLanding();
    }

    public boolean hasPendingBodyContact() { return bodyContact; }

    public boolean hasPendingBodyImpact() { return bodyImpact; }

    public double pendingBodyClosingSpeed() { return bodyClosingSpeed; }

    BodyContacts.Part[] contactParts() {
        NmSystem.PartShape[] shapes = fitted.contactShapes();
        float[] transforms = partBuffer.read(agent, "contact transforms");
        float[] linear = partBuffer.linear, angular = partBuffer.angular;
        BodyContacts.Part[] parts = new BodyContacts.Part[shapes.length];
        for (int i = 0; i < shapes.length; i++) {
            int offset = i * 7;
            NmSystem.PartShape shape = shapes[i];
            double[] center = toMc(new double[]{transforms[offset], transforms[offset + 1], transforms[offset + 2]});
            double[] rotation = {transforms[offset + 3], transforms[offset + 4], transforms[offset + 5], transforms[offset + 6]};
            double[] axis = dirToMc(M.rot(rotation, new double[]{0, shape.halfLength(), 0}));
            partBuffer.readVelocity(agent, i);
            parts[i] = new BodyContacts.Part(i, vec(center), vec(axis),
                    new V3(linear[0], linear[2], -linear[1]), new V3(angular[0], angular[2], -angular[1]), shape);
        }
        return parts;
    }

    double inverseContactMass() { return fitted.inverseBodyMass(); }

    void applyBodyContact(int part, V3 point, V3 impulse, boolean impact, double closingSpeed) {
        boolean gentleCorpseContact = phase == Phase.DEAD && !impact
                && closingSpeed <= 0.15 && impulse.lengthSquared() <= 0.25 * 0.25;
        if (gentleCorpseContact && corpseSleeping) return;
        if (!gentleCorpseContact) wakeCorpse();
        if (detachedNative(part)) {
            nm.check(L.nm_agent_apply_impulse(agent,part,f(toNm(new double[]{point.x,point.y,point.z})),
                new float[]{(float)impulse.x,(float)-impulse.z,(float)impulse.y}),"detached contact impulse");
            return;
        }
        // A jointed part transmits some momentum through the body, even when the contact is on a hand or foot.
        double local = BodyContacts.LOCAL_IMPULSE_SHARE;
        double bulk = (1 - local) * fitted.inverseBodyMass();
        nm.check(L.nm_agent_apply_impulse(agent, part, f(toNm(new double[]{point.x, point.y, point.z})),
                new float[]{(float) (impulse.x * local), (float) (-impulse.z * local), (float) (impulse.y * local)}),
                "body contact impulse");
        nm.check(addAttachedVelocity(
                new float[]{(float) (impulse.x * bulk), (float) (-impulse.z * bulk), (float) (impulse.y * bulk)}),
                "body contact momentum");
        bodyContact = true;
        bodyImpact |= impact;
        bodyClosingSpeed = Math.max(bodyClosingSpeed, closingSpeed);
    }

    private static V3 vec(double[] v) { return new V3(v[0], v[1], v[2]); }

    // ------------------------------------------------------------------ state

    public boolean settledStanding() { return L.nm_agent_is_settled(agent) == 1; }
    public boolean balancing() { return L.nm_agent_is_balancing(agent) == 1 && L.nm_agent_has_fallen(agent) == 0; }
    public boolean fallen() { return L.nm_agent_has_fallen(agent) == 1; }
    public boolean taskRunning() { return L.nm_agent_task_running(agent) == 1; }
    public boolean shouldGetUp(float after) {
        if (phase != Phase.ACTIVE || after <= 0) return false;
        double[] hips = hipsMc();
        double floor = groundHeight(hips[0], hips[2], hips[1] - 0.62 * size.body, hips[1] + 0.05);
        if (!Double.isFinite(floor)) {
            resetGetUpWait();
            return false;
        }
        return readyToGetUp(floor, Math.round(after / DT)) || L.nm_agent_should_get_up(agent, after) == 1;
    }

    /**
     * Wait for the pelvis to stay over the same patch of ground. Give a twitching body a little longer to settle.
     * Travelling away from that patch, or leaving the ground, resets the wait.
     */
    public boolean readyToGetUp(double floorY, int waitTicks) {
        return readyToGetUp(floorY, waitTicks, false);
    }

    /** A shallow current can carry a grounded pelvis throughout the recovery delay. */
    public boolean readyToGetUp(double floorY, int waitTicks, boolean carriedByCurrent) {
        double[] hips = hipsMc();
        double height = hips[1] - floorY;
        if (phase != Phase.ACTIVE || !Double.isFinite(height) || height < -0.05 || height > 0.62 * size.body || uprightAt(floorY)) {
            resetGetUpWait();
            return false;
        }
        if (downSince < 0 || !carriedByCurrent && Math.hypot(hips[0] - downX, hips[2] - downZ) > GETUP_DRIFT) {
            downSince = ticks;
            downX = hips[0];
            downZ = hips[2];
        }
        int downFor = ticks - downSince;
        return downFor >= waitTicks && (movingSlowly(0.75) || downFor >= waitTicks + TWITCH_GETUP_GRACE);
    }

    public void resetGetUpWait() { downSince = -1; }

    public boolean uprightAt(double floorY) {
        double hips = hipsMc()[1];
        double aboveFloor = (hips - floorY) / size.body;
        return aboveFloor >= 0.52 && aboveFloor <= 0.95 && headMc()[1] - hips >= 0.58 * size.body;
    }

    public boolean movingSlowly(double speed) {
        nm.check(L.nm_agent_get_com(agent, null, velocity), "body speed");
        return velocity[0] * velocity[0] + velocity[1] * velocity[1] + velocity[2] * velocity[2] <= speed * speed;
    }

    public double healthRatio() { return M.clamp(health / 200, 0, 1); }

    public void updateLivingHealth(double health) {
        this.health = health;
        if (phase != Phase.DEAD && L.nm_agent_is_dead(agent) == 1) {
            nm.check(L.nm_agent_set_dead(agent, 0), "keep the living host awake");
        }
    }
    public boolean getUpDone() {
        if (phase != Phase.GETUP) return false;
        if (getUp.ended()) return true;
        if (!getUp.canHandOff(ticks) || !uprightAt(getUp.groundZ * size.body + origin[1])) return false;
        if (getUp.bracing()) return true;
        double[] hips = hipsMc();
        return supportsRise(McRig.L_FOOT, hips) || supportsRise(McRig.R_FOOT, hips);
    }

    public String getUpName() { return getUp == null ? "none" : getUp.name(); }
    public float getUpMcYaw() { return getUp == null ? 0 : getUp.facing; }

    public String check() {
        byte[] buf = new byte[2048];
        L.nm_agent_check(agent, buf, buf.length);
        return NmSystem.cstr(buf);
    }

    public String feedback() {
        StringBuilder sb = new StringBuilder();
        byte[] buf = new byte[128];
        int[] slot = new int[1];
        float[] v = new float[1];
        int n = L.nm_agent_feedback_count(agent);
        for (int i = 0; i < n; i++) {
            L.nm_agent_feedback_get(agent, i, buf, buf.length, slot, v);
            sb.append(NmSystem.cstr(buf)).append(' ');
        }
        return sb.toString().trim();
    }

    public void setStrength(double strength) {
        this.strength = (float) strength;
        nm.check(L.nm_agent_set_strength(agent, this.strength), "body strength");
    }

    public void setBurning(boolean burning) {
        if (L.nm_agent_is_burning(agent) == 1) {
            nm.check(L.nm_agent_set_on_fire(agent, burning ? 1 : 0, (float) health), "update fire");
        } else if (burning) {
            nm.check(L.nm_agent_task_on_fire(agent, world, (float) health), "start fire");
        }
    }

    public void startHighFall() {
        L.nm_msg_send_text(agent, world, "bodyBalance start=false");
        nm.check(L.nm_agent_task_high_fall(agent, world, "*", 0), "high fall");
    }

    public void catchFall() {
        L.nm_msg_send_text(agent, world, "highFall start=false");
        nm.check(L.nm_agent_task_catch_fall(agent, "*"), "catch fall");
    }

    public double[] shoulderMc(boolean left) { return boneMc(left ? McRig.L_ARM : McRig.R_ARM); }

    public boolean holdingLedge() {
        return ledgeCaught && (M.len(M.sub(gripHand(McRig.L_HAND), leftGrip)) <= 0.17
                || M.len(M.sub(gripHand(McRig.R_HAND), rightGrip)) <= 0.17);
    }

    private void readGripParts() {
        nm.check(L.nm_agent_get_part_transforms(agent, partTransforms, partTransforms.length / 7), "read ledge contact");
    }

    private double[] gripHand(int hand) {
        int at = nm.map[hand] * 7;
        return toMc(new double[]{partTransforms[at], partTransforms[at + 1], partTransforms[at + 2]});
    }

    /** Bone world frames in NM space (tests). */
    double[][] bonePose() { return bones; }

    private double[] boneMc(int bone) {
        double[] b = bones[bone];
        return rigToMc(new double[]{b[0], b[1], b[2]});
    }

    public void braceHand(double[] point, double[] normal, boolean left) {
        String slot = left ? "pos2" : "pos1";
        String side = left ? "normalL" : "normalR";
        double[] palm = M.add(point, M.mul(normal, 0.04));
        double[] p = M.mul(toNm(palm), 1.0 / fitted.scale());
        double[] n = dirToNm(normal);
        String message = "grab start=true justbrace=true useLeft=" + left + " useRight=" + !left
                + " grabDist=1.18 reachAngle=2.12 oneSideReachAngle=0.02 armStiffness=14"
                + " " + slot + "=" + p[0] + "," + p[1] + "," + p[2]
                + " " + side + "=" + n[0] + "," + n[1] + "," + n[2];
        nm.check(L.nm_msg_send_text(agent, world, message), "brace hand on block");
    }

    /** Turn the existing loose pose towards the lip, retaining its world-space linear momentum. */
    public void turnForLedge(double[] outward) {
        double[] goal = dirToNm(M.mul(outward, -1));
        double[] root = bones[McRig.HIPS];
        double[] forward = M.rot(new double[]{root[3], root[4], root[5], root[6]}, new double[]{0, -1, 0});
        double angle = Math.atan2(M.cross(forward, goal)[2], M.dot(forward, goal));
        if (Math.abs(angle) < 0.22) return;
        rotatePoseAboutHips(M.clamp(angle, -0.76, 0.76), null);
    }

    /** Let a supported shooter turn independently of vanilla's movement heading. */
    public void alignStandingAim(double[] targetMc) {
        if (!aimingNow() || navigationTurning) return;
        double[] hips = hipsMc();
        double dx = targetMc[0] - hips[0], dz = targetMc[2] - hips[2];
        if (Math.hypot(dx, dz) < .3) return;
        double[] forward = facingMc();
        double angle = Math.atan2(forward[1] * dx - forward[0] * dz,
                forward[0] * dx + forward[1] * dz);
        if (Math.abs(angle) > .025) rotatePoseAboutHips(M.clamp(angle, -.24, .24), null);
    }

    /** Rotate the joint frames together. A supplied COM velocity keeps the net momentum in world space. */
    private void rotatePoseAboutHips(double angle, double[] comVelocity) {
        double[] rotation = McRig.qz(angle);
        double[] root = bones[McRig.HIPS];
        double[] centre = M.mul(new double[]{root[0], root[1], root[2]}, size.body);
        int parts = fitted.contactShapes().length;
        float[] transforms = partBuffer.read(agent, "turning pose");
        float[] states = partBuffer.withVelocities(agent);
        for (int i = 0; i < parts; i++) {
            if (detachedNative(i)) continue;
            int from = i * PartStateBuffer.TRANSFORM, to = i * PartStateBuffer.STATE;
            double[] position = {transforms[from], transforms[from + 1], transforms[from + 2]};
            double[] pose = {transforms[from + 3], transforms[from + 4], transforms[from + 5], transforms[from + 6]};
            double[] moved = M.add(centre, M.rot(rotation, M.sub(position, centre)));
            double[] turned = M.qMul(rotation, pose);
            if (comVelocity != null) {
                double[] linear = {states[to + 7], states[to + 8], states[to + 9]};
                double[] spin = {states[to + 10], states[to + 11], states[to + 12]};
                linear = M.add(comVelocity, M.rot(rotation, M.sub(linear, comVelocity)));
                spin = M.rot(rotation, spin);
                for (int axis = 0; axis < 3; axis++) {
                    states[to + 7 + axis] = (float) linear[axis];
                    states[to + 10 + axis] = (float) spin[axis];
                }
            }
            for (int axis = 0; axis < 3; axis++) states[to + axis] = (float) moved[axis];
            for (int axis = 0; axis < 4; axis++) states[to + 3 + axis] = (float) turned[axis];
        }
        nm.check(L.nm_agent_set_part_states(agent, states, parts), "turn the physical pose");
        readPose();
    }

    /** Limit separation only while the hands are closing on a nearby ledge. */
    public void approachLedge(double[] edge, double[] outward) {
        double[] motion = motionMc();
        double separation = M.dot(M.sub(hipsMc(), edge), outward);
        double normalSpeed = M.dot(motion, outward);
        double targetSpeed = M.clamp((0.43 - separation) * 5, -1.5, 0.15);
        double adjustment = M.clamp(targetSpeed - normalSpeed, -2.1, 0);
        double braking = M.clamp(-2.7 - motion[1], 0, 0.85);
        if (adjustment < 0 || braking > 0) {
            double[] correction = M.add(M.mul(outward, adjustment), new double[]{0, braking, 0});
            nm.check(addAttachedVelocity( f(dirToNm(correction))), "reach towards a ledge");
        }
    }

    public void grab(double[] left, double[] right, double[] normal, float seconds) {
        L.nm_msg_send_text(agent, world, "highFall start=false");
        // Give short fitted arms time to close on a reachable edge during the Minecraft fall.
        double braking = Math.max(0, -1.8 - verticalSpeed());
        if (braking > 0) addAttachedVelocity( new float[]{0, 0, (float) braking});
        leftGrip = left.clone();
        rightGrip = right.clone();
        gripOutward = M.norm(new double[]{normal[0], 0, normal[2]});
        retractTicks = 0;
        ledgeCaught = false;
        nm.check(L.nm_agent_task_grab(agent, world, holdPoint(left, normal), holdPoint(right, normal), seconds), "grab");
        nm.check(L.nm_msg_send_text(agent, world, "grab justbrace=false pullUpStrengthLeft=0.55 pullUpStrengthRight=0.55 pullUpTime=0.22"),
                "tune ledge hold");
    }

    private float[] holdPoint(double[] point, double[] normal) {
        double[] p = toNm(point), n = dirToNm(normal);
        return new float[]{(float) p[0], (float) p[1], (float) p[2], (float) n[0], (float) n[1], (float) n[2]};
    }

    public void supportHangingWeight(double edgeY) {
        // Give the fitted arms time to take the hanging load without stretching out of the rendered rig.
        double below = edgeY - hipsMc()[1];
        double desired = M.clamp((below - 1.04) * 7, -2.0, 1.4);
        double assist = M.clamp(desired - verticalSpeed(), 0, 1.0);
        if (assist > 0) nm.check(addAttachedVelocity( new float[]{0, 0, (float) assist}), "take the ledge load");
    }

    public void releaseGrab() {
        nm.check(L.nm_msg_send_text(agent, world, "grab start=false"), "release ledge");
        // The SDK re-enables wrist contacts as soon as the grip opens. Clear the lip
        // before a loaded forearm can catch on it again. A missed reach gets no push.
        if (ledgeCaught && gripOutward != null && phase == Phase.ACTIVE) {
            releasedNormal = gripOutward;
            releasedEdge = leftGrip;
            retractTicks = 10;
            nm.check(addAttachedVelocity(f(dirToNm(M.mul(gripOutward, .5)))), "clear ledge");
        }
        ledgeCaught = false;
        leftGrip = rightGrip = gripOutward = null;
    }

    private void retractWrist(int bone) {
        int part = nm.map[bone];
        if (part < 0 || detachedNative(part)) return;
        double[] hand = gripHand(bone);
        if (M.dot(M.sub(hand, releasedEdge), releasedNormal) > .28 || hand[1] < releasedEdge[1] - .35) return;
        nm.check(L.nm_agent_get_part_velocity(agent, part, velocity, null), "released wrist velocity");
        double[] normal = dirToNm(releasedNormal);
        double outward = velocity[0] * normal[0] + velocity[1] * normal[1];
        double delta = M.clamp(2 - outward, 0, 2.5);
        nm.check(L.nm_agent_apply_impulse(agent, part, f(toNm(hand)),
                f(M.mul(normal, delta / fitted.contactShapes()[part].inverseMass()))), "retract released wrist");
    }

    public boolean grabbed() {
        byte[] name = new byte[64];
        int[] slot = new int[1];
        int count = L.nm_agent_feedback_count(agent);
        for (int i = 0; i < count; i++) {
            L.nm_agent_feedback_get(agent, i, name, name.length, slot, null);
            if (slot[0] == 12 && NmSystem.cstr(name).contains("ArmGrab") && leftGrip != null) {
                ledgeCaught = true;
                readGripParts();
                return true;
            }
        }
        return false;
    }

    public double[] motionMc() {
        nm.check(L.nm_agent_get_part_velocity(agent, 0, velocity, null), "pelvis velocity");
        return new double[]{velocity[0], velocity[2], -velocity[1]};
    }

    public double verticalSpeed() {
        nm.check(L.nm_agent_get_part_velocity(agent, 0, velocity, null), "pelvis velocity");
        return velocity[2];
    }

    public void startBrace() {
        stopPartial();
        // The SDK reads this bit once, while creating the task. Do not leave automatic
        // wall grabs or predictive dodges running alongside the host's own controls.
        impactReactions(NmLib.NM_XR_ARMS_OUT);
        try {
            nm.check(L.nm_agent_task_brace(agent, world, "*"), "brace");
        } finally {
            impactReactions(0);
        }
    }

    public void controlBrace(double[] center, double[] heading, double[] hit) {
        double[] p = toNm(center), forward = dirToNm(heading);
        float x = (float) forward[0], y = (float) forward[1];
        float[] matrix = {y, -x, 0, x, y, 0, 0, 0, 1, (float) p[0], (float) p[1], (float) p[2]};
        nm.check(L.nm_agent_task_brace_control(agent, world, matrix, f(toNm(hit)), null), "brace control");
    }

    public void stopBrace() {
        L.nm_msg_send_text(agent, world, "braceForImpact start=false");
    }

    public double vehicleImpact(int agility) {
        float[] damage = new float[1];
        int[] box = new int[1];
        int hit = nm.check(L.nm_agent_car_hit(agent, world, (float) health, agility, 0, damage, box), "vehicle contact");
        return hit == 1 && box[0] == 0 ? damage[0] : 0;
    }

    /** Strongest new static contact in the last native step, in world coordinates. */
    public record StaticImpact(int nativePart, float damage, float normalImpulse, float approachSpeed,
                               double[] point, double[] normal) {}

    private final int[] staticImpactPart = new int[1];
    private final float[] staticImpactData = new float[9];

    public StaticImpact takeStaticImpact() {
        if (!nm.staticImpactsSupported) return null;
        int hit = nm.check(L.nm_agent_take_static_impact(agent, (float) health, staticImpactPart, staticImpactData),
                "static terrain impact");
        if (hit == 0) return null;
        for (float value : staticImpactData) if (!Float.isFinite(value)) return null;
        var point = toMc(new double[]{staticImpactData[3], staticImpactData[4], staticImpactData[5]});
        var normal = dirToMc(new double[]{staticImpactData[6], staticImpactData[7], staticImpactData[8]});
        return new StaticImpact(staticImpactPart[0], staticImpactData[0], staticImpactData[1], staticImpactData[2], point, normal);
    }

    public int impactRenderPart(int nativePart) {
        int count = fitted.contactShapes().length;
        int[] parent = new int[1];
        for (int depth = 0; depth < count && nativePart >= 0 && nativePart < count; depth++) {
            for (int part = 0; part < McRig.PART_BONE.length; part++) {
                if (nm.map[McRig.PART_BONE[part]] == nativePart) return part;
            }
            nm.check(L.nm_build_part_info(fitted.build(), nativePart, null, null, null, parent), "impact limb hierarchy");
            nativePart = parent[0];
        }
        return dev.ragdoll.physics.Skeleton.BODY;
    }

    public void startWalking() {
        L.nm_agent_task_balance(agent, world, "*", null);
    }

    /** Turn the body before giving the balancer forward input on a sharply changed route. */
    public void walkForward(double dx, double dz, double speed) {
        walkForward(dx, dz, speed, false);
    }

    public void walkForward(double dx, double dz, double speed, boolean physicalTurn) {
        double length = Math.hypot(dx, dz);
        if (length < 1e-6) {
            stopWalking();
            return;
        }
        double ux = dx / length, uz = dz / length;
        // Stepping depends on the pelvis facing. The torso can twist well ahead of planted feet.
        double[] turnBone = bones[McRig.HIPS];
        double[] forward = M.rot(new double[]{turnBone[3], turnBone[4], turnBone[5], turnBone[6]}, new double[]{0, -1, 0});
        double forwardX = forward[0], forwardZ = -forward[1];
        double angle = Math.atan2(forwardZ * ux - forwardX * uz, forwardX * ux + forwardZ * uz);
        // Finish a started turn at a tighter angle so the gait does not oscillate at the threshold.
        boolean shouldTurn = Math.abs(angle) > Math.toRadians(navigationTurning ? 24 : 45);
        if (!shouldTurn || phase != Phase.ACTIVE || leftGrip != null || stairGait != null || landingFrom != null) {
            navigationTurning = false;
            // Track small path bends while striding. Otherwise the native stick and
            // navigation can alternate between full stops and freshly restarted pivots.
            if (!physicalTurn && phase == Phase.ACTIVE && leftGrip == null && stairGait == null
                    && landingFrom == null && Math.abs(angle) > .05) {
                rotatePoseAboutHips(M.clamp(angle, -.12, .12), null);
            }
            // Rebuild forward speed after the pivot before returning to the regular gait.
            double pace = Math.min(speed, turnExitSpeed);
            turnExitSpeed = pace < speed ? turnExitSpeed + 0.10 : Double.POSITIVE_INFINITY;
            walk(dx, dz, pace);
            return;
        }

        if (!navigationTurning) {
            walkingPace = 0;
            turnExitSpeed = 0;
            turnDirection = Math.copySign(1, angle);
            closestTurnAngle = Math.abs(angle);
            turnStallTicks = 0;
            navigationTurnStarted = ticks;
            coordinatedTurnActive = false;
            nm.check(L.nm_agent_set_stick(agent, 0, 0, 0, 0), "pause walking to turn");
            navigationTurning = true;
        }
        walkStick = false;
        turnStick = false;
        if (physicalTurn) {
            coordinatedTurnActive = false;
            if (Math.abs(angle) > Math.toRadians(150)) angle = Math.copySign(angle, turnDirection);
            stepAroundTurn(forward, angle);
            return;
        }
        if (!coordinatedTurnActive) {
            nm.check(L.nm_msg_send_text(agent, world, "bodyBalance useBodyTurn=false"), "coordinate a navigation turn");
            coordinatedTurnActive = true;
        }
        nm.check(L.nm_agent_get_com(agent, null, velocity), "turning centre of mass velocity");
        double[] drift = {velocity[0], velocity[1], velocity[2]};
        rotatePoseAboutHips(M.clamp(angle, -0.16, 0.16), drift);
        nudge(ux, uz, 0);
    }

    /** Turn via the balance task and a yaw impulse, leaving the feet and the rest of the rig dynamic. */
    private void stepAroundTurn(double[] forward, double angle) {
        double remaining = Math.abs(angle);
        if (remaining < closestTurnAngle - .08) {
            closestTurnAngle = remaining;
            turnStallTicks = 0;
        } else {
            turnStallTicks++;
        }
        boolean stalled = turnStallTicks >= 12;
        if (stalled && turnStallTicks % 12 == 0) startWalking();
        double limit = Math.toRadians(72);
        double[] heading = M.rot(McRig.qz(M.clamp(angle, -limit, limit)), forward);
        double length = Math.hypot(heading[0], heading[1]);
        if (length < 1e-6) return;
        double x = heading[0] / length, z = -heading[1] / length;
        double[] hips = hipsMc();
        double[] look = M.mul(toNm(new double[]{hips[0] + x * 3, hips[1] + .6 * size.body, hips[2] + z * 3}),
                1.0 / fitted.scale());
        nm.check(L.nm_agent_set_stick(agent, 1, 0, .28f, (float) Math.atan2(-x, -z)), "stepping turn input");
        nm.check(L.nm_msg_send_text(agent, world, TURN_TO_TARGET + " useHeadLook=true headLookPos="
                + look[0] + "," + look[1] + "," + look[2]), "step around the turn");
        nudge(x, z, .15);

        int pelvis = nm.map[McRig.HIPS];
        if (pelvis < 0) return;
        float[] angular = new float[3];
        nm.check(L.nm_agent_get_part_velocity(agent, pelvis, velocity, angular), "turn angular velocity");
        double maximumRate = stalled ? 3.4 : 2.8;
        double rate = M.clamp(angle * 3, -maximumRate, maximumRate);
        // A couple on the pelvis alone twists the trunk against planted feet. Distribute
        // m * (deltaOmega x radius) about the centre of mass so the feet can step around
        // without driving the body down the new path before it faces that way.
        double deltaOmega = M.clamp((rate - angular[2]) * .6, -1.2, 1.2);
        float[] centre = new float[3], point = new float[3], impulse = new float[3];
        var shapes = fitted.contactShapes();
        nm.check(L.nm_agent_get_com(agent, centre, null), "turn centre");
        nm.check(L.nm_agent_get_part_transforms(agent, partTransforms, shapes.length), "turn contacts");
        for (int part = 0; part < shapes.length; part++) {
            if (detachedNative(part)) continue;
            System.arraycopy(partTransforms, part * 7, point, 0, 3);
            double weight = deltaOmega / shapes[part].inverseMass();
            impulse[0] = (float) (-weight * (point[1] - centre[1]));
            impulse[1] = (float) (weight * (point[0] - centre[0]));
            nm.check(L.nm_agent_apply_impulse(agent, part, point, impulse), "step around turn");
        }
    }

    public double runningPace() {
        return walkStick && !navigationTurning ? walkingPace * M.smoothstep(1.5, 2.4, walkingPace) : 0;
    }

    public boolean navigationTurning() { return navigationTurning; }

    public boolean steppingThroughNavigationTurn() {
        return navigationTurning && ticks - navigationTurnStarted < 120 && turnStallTicks < 36;
    }

    public void walk(double dx, double dz, double speed) {
        // Camera angle zero faces +Y in NM, which is -Z in Minecraft.
        double length = Math.hypot(dx, dz);
        if (length < 1e-6) {
            stopWalking();
            return;
        }
        float heading = (float) Math.atan2(-dx, -dz);
        double[] hip = bones[McRig.HIPS];
        double[] forward = M.rot(new double[]{hip[3], hip[4], hip[5], hip[6]}, new double[]{0, -1, 0});
        double alignment = (forward[0] * dx - forward[1] * dz) / length;
        double effort = 0.42 + 0.58 * M.clamp((alignment + 0.15) / 1.10, 0, 1);
        // Allow the support foot to load before asking the pelvis to accelerate.
        walkingPace += M.clamp(speed * effort - walkingPace, -.28, .12);
        speed = walkingPace * limbInjury.walkingScale();
        walkStick = true;
        turnStick = false;
        nm.check(L.nm_agent_set_stick(agent, 1, 0, (float) effort, heading), "walking input");
        // The stick puts headLookPos ahead along `heading`; turn to it every time, not by chance.
        nm.check(L.nm_msg_send_text(agent, world, TURN_TO_TARGET), "turn toward the walk");

        // A small horizontal acceleration keeps the fitted biped at the mob's navigation speed.
        // Delirium's balancer still chooses the stance and foot placement.
        nm.check(L.nm_agent_get_com(agent, null, velocity), "walking velocity");
        double x = (speed * dx / length - velocity[0]) * 0.18;
        double y = (-speed * dz / length - velocity[1]) * 0.18;
        double scale = 0.22 / Math.max(0.22, Math.hypot(x, y));
        nm.check(addAttachedVelocity( new float[]{(float) (x * scale), (float) (y * scale), 0}), "walking acceleration");
    }

    /**
     * Move along MC (dx, dz) at `speed` blocks/s without turning to it (a skeleton strafing while it aims): no stick,
     * whose heading would also become the body turn's target; the centre of mass is led there and the balancer
     * steps after it, while faceToward keeps the body on its target. Call every tick; stopWalking ends it.
     */
    public void strafe(double dx, double dz, double speed) {
        navigationTurning = false;
        turnExitSpeed = Double.POSITIVE_INFINITY;
        double length = Math.hypot(dx, dz);
        if (walkStick || turnStick) {
            walkStick = false;
            turnStick = false;
            nm.check(L.nm_agent_set_stick(agent, 0, 0, 0, 0), "stop the stick for a strafe");
        }
        guidedTick = ticks;
        if (length < 1e-6) return;
        nudge(dx / length, dz / length, speed);
    }

    public void stopWalking() {
        walkingPace = 0;
        if (navigationTurning) nm.check(L.nm_msg_send_text(agent, world, TURN_TO_TARGET), "restore reactive balance turning");
        navigationTurning = false;
        turnExitSpeed = Double.POSITIVE_INFINITY;
        walkStick = false;
        turnStick = false;
        nm.check(L.nm_agent_set_stick(agent, 0, 0, 0, 0), "stop walking input");
    }

    // ------------------------------------------------------------------ hits (all in MC world units)

    /** The NM part a ray hits (or passes closest to) and where; part in [0], point in the array. */
    /** Where the last melee / shot struck the body (MC world). */
    public double[] lastHit;

    public int aim(double[] fromMc, double[] dirMc, double[] pointMcOut) {
        float[] p = new float[3];
        int part = L.nm_agent_aim_hit(agent, f(toNm(fromMc)), f(dirToNm(M.norm(dirMc))), p);
        double[] mc = toMc(new double[]{p[0], p[1], p[2]});
        System.arraycopy(mc, 0, pointMcOut, 0, 3);
        lastHit = mc.clone();
        return part;
    }

    /** Drive the attacking arm while the live balancer takes the weight of the strike. */
    public void attackSwing(double[] target, double[] direction, boolean lunge, boolean left) {
        attackSwing(target, direction, lunge ? 58 : 0, left);
    }

    public void attackSwing(double[] target, double[] direction, double impulseNs, boolean left) {
        releaseIdleArms();
        double[] aim = M.mul(toNm(target), 1.0 / fitted.scale());
        nm.check(L.nm_msg_send_text(agent, world, "pointArm start=true useLeftArm=" + left + " armStiffness=16 armDamping=0.80"
                + " armStraightness=1.05 pointSwingLimit=2.4 target=" + aim[0] + "," + aim[1] + "," + aim[2]), "swing the attacking arm");
        if (impulseNs > 0) {
            double[] right = {-direction[2], 0, direction[0]};
            double[] point = M.add(chestMc(), M.mul(right, left ? -0.14 : 0.14));
            double[] impulse = M.mul(direction, imp(impulseNs));
            nm.check(L.nm_agent_apply_push(agent, f(toNm(point)), f(dirToNm(impulse))), "shift weight into the strike");
        }
    }

    public void stopAttackSwing() {
        nm.check(L.nm_msg_send_text(agent, world, "pointArm start=false"), "release the attacking arm");
    }

    /** A punch / kick / melee weapon blow on the part the attacker's look ray hits (GTA IV's melee reaction). */
    public int melee(double[] eyeMc, double[] lookMc, double impulseNs) {
        wakeCorpse();
        refreshWaterAfterReaction();
        double[] at = new double[3];
        int part = aim(eyeMc, lookMc, at);
        double[] imp = M.mul(M.norm(lookMc), imp(impulseNs));
        if (phase == Phase.DEAD) L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(imp)));
        else L.nm_agent_task_melee_hit(agent, world, f(toNm(at)), f(dirToNm(imp)), f(toNm(eyeMc)), 0);
        return part;
    }

    /** A unilateral, compliant rope constraint at an exact rendered surface point.
     * Impulses and bounded point stabilization work with the native anatomical joints.
     */
    private record Tether(int part, double[] local, double[] target, double[] velocity, double length, boolean hanging) {}
    private final java.util.Map<Integer,Tether> tethers = new java.util.TreeMap<>();
    private final java.util.Set<Integer> tetherRequested = new java.util.HashSet<>();

    public void clearTether() { tethers.clear(); tetherRequested.clear(); }
    public void clearTether(int renderPart) { tethers.remove(renderPart); tetherRequested.remove(renderPart); }

    public void tetherRenderPart(int renderPart, double[] point, double[] target, double[] targetVelocity, double length) {
        tetherRenderPart(renderPart, point, target, targetVelocity, length, M.len(targetVelocity) < .1);
    }

    public void tetherRenderPart(int renderPart, double[] point, double[] target, double[] targetVelocity, double length, boolean hanging) {
        if (phase != Phase.DEAD || renderPart < 0 || renderPart >= dev.ragdoll.physics.Skeleton.PARTS) return;
        int part = nm.map[McRig.PART_BONE[renderPart]];
        if (part < 0) return;
        for (double[] values : new double[][]{point, target, targetVelocity})
            for (double value : values) if (!Double.isFinite(value)) throw new IllegalArgumentException("Invalid rope point");
        if (!Double.isFinite(length) || length <= 0) throw new IllegalArgumentException("Invalid rope length");
        var previous = tethers.get(renderPart);
        double[] local;
        if (previous != null && previous.part() == part) {
            local = previous.local();
        } else {
            float[] transforms = partBuffer.read(agent, "rope part pose");
            int offset = part * 7;
            double[] center = {transforms[offset], transforms[offset + 1], transforms[offset + 2]};
            double[] rotation = {transforms[offset + 3], transforms[offset + 4], transforms[offset + 5], transforms[offset + 6]};
            local = M.rot(M.qConj(rotation), M.sub(toNm(point), center));
        }
        tethers.put(renderPart, new Tether(part, local,
                toNm(target), dirToNm(targetVelocity), length, hanging));
        tetherRequested.add(renderPart);
        wakeCorpse();
    }

    private void solveTether(Tether tether, float dt) {
        int part = tether.part();
        float[] transforms = partBuffer.read(agent, "rope substep pose");
        double[] center = {transforms[part*7], transforms[part*7+1], transforms[part*7+2]};
        double[] rotation = {transforms[part*7+3], transforms[part*7+4], transforms[part*7+5], transforms[part*7+6]};
        double[] arm = M.rot(rotation, tether.local()), at = M.add(center, arm);
        double[] delta = M.sub(tether.target(), at);
        double distance = M.len(delta);
        if (distance <= tether.length() || distance < 1e-6) return;
        double[] normal = M.mul(delta, 1 / distance);
        float[] linear = new float[3], angular = new float[3];
        nm.check(L.nm_agent_get_part_velocity(agent, part, linear, angular), "rope point velocity");
        boolean hanging = tether.hanging();
        if (hanging) {
            // Passive torsional damping at the rope contact dissipates spinning
            // without prescribing a head/limb orientation or holding a pose.
            float damping = (float)Math.exp(-6 * dt);
            for (int axis=0; axis<3; axis++) angular[axis] *= damping;
            nm.check(L.nm_agent_set_part_state(agent, part, f(center), f(rotation), linear, angular), "damp suspension spin");
        }
        double[] velocity = M.add(new double[]{linear[0], linear[1], linear[2]},
                M.cross(new double[]{angular[0], angular[1], angular[2]}, arm));
        var shape = fitted.contactShapes()[part];
        double[] lever = M.cross(arm, normal);
        // Moving holders need help overcoming floor friction. A stationary
        // suspension instead uses the actual point mass/inertia: the old large
        // head impulse plus whole-body velocity assistance overdrove the neck.
        boolean detached = detachedNative(part);
        double localShare = detached || hanging ? 1 : .25;
        double inverseMass = detached || hanging
                ? shape.inverseMass() + shape.inverseInertia() * M.dot(lever, lever)
                : fitted.inverseBodyMass() + .04 * localShare * shape.inverseInertia() * M.dot(lever, lever);
        double relative = M.dot(M.sub(velocity, tether.velocity()), normal);
        double correction = Math.min(hanging ? 2 : 6, (distance - tether.length()) * .25 / dt);
        double impulse = M.clamp((correction - relative) / Math.max(.001, inverseMass), 0, imp(180) * dt / DT / tethers.size());
        nm.check(L.nm_agent_apply_impulse(agent, part, f(at), f(M.mul(normal, impulse * localShare))), "corpse rope tension");
        if (!detached && localShare < 1) nm.check(addAttachedVelocity(f(M.mul(normal,
                impulse * (1 - localShare) * fitted.inverseBodyMass()))), "transfer rope tension through joints");
    }

    /** Translate the connected pose together to remove residual rope stretch.
     * Moving just the head/hand stretched anatomical joints and introduced kicks.
     * Local point impulses above still provide the rotation and articulation.
     */
    private void projectTether(Tether tether) {
        int part = tether.part();
        float[] transforms = partBuffer.read(agent, "rope stabilization pose");
        double[] center = {transforms[part*7], transforms[part*7+1], transforms[part*7+2]};
        float[] rotation = {transforms[part*7+3], transforms[part*7+4], transforms[part*7+5], transforms[part*7+6]};
        double[] at = M.add(center, M.rot(new double[]{rotation[0],rotation[1],rotation[2],rotation[3]}, tether.local()));
        double[] delta = M.sub(tether.target(), at);
        double distance = M.len(delta);
        if (distance <= tether.length() + .015) return;
        double[] normal = M.mul(delta, 1 / distance);
        double[] correction = M.mul(normal, Math.min(.035 * size.body / tethers.size(), (distance - tether.length() - .015) * .4));
        if (!detachedNative(part)) {
            int count = fitted.contactShapes().length;
            float[] states = partBuffer.withVelocities(agent);
            float[] comVelocity = new float[3];
            nm.check(L.nm_agent_get_com(agent, null, comVelocity), "rope body velocity");
            double outward = Math.min(0, M.dot(M.sub(new double[]{comVelocity[0],comVelocity[1],comVelocity[2]}, tether.velocity()), normal));
            for (int i = 0; i < count; i++) {
                if (detachedNative(i)) continue;
                int offset = i * PartStateBuffer.STATE;
                for (int axis = 0; axis < 3; axis++) {
                    states[offset + axis] += (float) correction[axis];
                    states[offset + 7 + axis] -= (float) (normal[axis] * outward);
                }
            }
            nm.check(L.nm_agent_set_part_states(agent, states, count), "stabilize connected rope pose");
            return;
        }
        float[] linear = new float[3], angular = new float[3];
        nm.check(L.nm_agent_get_part_velocity(agent, part, linear, angular), "rope stabilization velocity");
        double outward = M.dot(M.sub(new double[]{linear[0],linear[1],linear[2]}, tether.velocity()), normal);
        if (outward < 0) for (int axis=0;axis<3;axis++) linear[axis] -= (float)(normal[axis] * outward);
        nm.check(L.nm_agent_set_part_state(agent, part, f(M.add(center,correction)), rotation, linear, angular),
                "stabilize corpse rope");
    }

    /** Keep the melee impact and balance task, with no hand cover in the upper-body flinch. */
    public void meleeWithoutGuard(double[] eyeMc, double[] lookMc, double impulseNs) {
        melee(eyeMc, lookMc, impulseNs);
        disableMeleeGuard();
    }

    /** React at the already validated contact. On a corpse, apply the impulse directly to the struck part. */
    public void meleeAtRenderPart(int renderPart, double[] at, double[] from, double[] direction, double impulseNs) {
        wakeCorpse();
        refreshWaterAfterReaction();
        lastHit = at.clone();
        float[] point = f(toNm(at));
        float[] impulse = f(dirToNm(M.mul(M.norm(direction), imp(impulseNs))));
        int part = nm.map[McRig.PART_BONE[renderPart]];
        if (phase == Phase.DEAD && part >= 0) {
            nm.check(L.nm_agent_apply_impulse(agent, part, point, impulse), "melee impact on body part");
        } else if (phase == Phase.DEAD) {
            L.nm_agent_apply_push(agent, point, impulse);
        } else {
            L.nm_agent_task_melee_hit(agent, world, point, impulse, f(toNm(from)), 0);
            disableMeleeGuard();
        }
    }

    private void disableMeleeGuard() {
        if (phase != Phase.DEAD) {
            nm.check(L.nm_msg_send_text(agent, world, "upperBodyFlinch useLeftArm=false useRightArm=false"),
                    "disable melee hand cover");
        }
    }

    /** GTA IV's melee flinch (TaskNMFlinch, MELEE set) from a threat at `fromMc`: the arms come up to cover. */
    public void flinch(double[] fromMc) {
        releaseIdleArms();
        nm.check(L.nm_agent_task_flinch(agent, world, "MELEE", f(toNm(fromMc))), "flinch");
    }

    /** A projectile hit: the shot reaction on the struck part plus its push. */
    public int shot(double[] fromMc, double[] velMc, double health, double pushNs) {
        return shot(fromMc, velMc, health, pushNs, false);
    }

    public int shot(double[] fromMc, double[] velMc, double health, double pushNs, boolean livingHost) {
        double[] at = new double[3];
        int part = aim(fromMc, velMc, at);
        double[] direction = M.norm(velMc);
        shotReaction(part, at, direction, health, livingHost);
        L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(M.mul(direction, imp(pushNs)))));
        return part;
    }

    /** Apply an arrow's impulse to the exact body part selected by the projectile sweep. */
    public void shotAtRenderPart(int renderPart, double[] at, double[] velMc, double health, double pushNs, boolean livingHost) {
        int part = nm.map[McRig.PART_BONE[renderPart]];
        double[] direction = M.norm(velMc);
        if (part < 0) {
            shot(M.sub(at, M.mul(direction, 0.25)), velMc, health, pushNs, livingHost);
            return;
        }
        lastHit = at.clone();
        shotReaction(part, at, direction, health, livingHost);
        nm.check(L.nm_agent_apply_impulse(agent, part, f(toNm(at)), f(dirToNm(M.mul(direction, imp(pushNs))))),
                "arrow impact on body part");
    }

    /** Layer the native wound reach over a grounded push, without a second hit task or lift. */
    public void reachForArrowWound(int renderPart, double[] local, double[] localDir) {
        int part = nm.map[McRig.PART_BONE[renderPart]];
        if (phase != Phase.ACTIVE || part < 0 || part == HEAD_PART || severedMask() != 0) return;
        releaseIdleArms();
        // The first balance step can replant the rig. Resolve the entry on the moving part,
        // in the same local space as the stuck arrow. Text messages use unscaled SDK units.
        double[] state = renderState();
        int o = renderPart * 7;
        double[] q = Arrays.copyOfRange(state, o + 3, o + 7);
        double[] at = M.add(Arrays.copyOfRange(state, o, o + 3), M.rot(q, M.mul(local, size.part(renderPart))));
        double[] p = M.mul(toNm(at), 1.0 / fitted.scale());
        double[] v = dirToNm(M.rot(q, localDir));
        nm.check(L.nm_msg_send_text(agent, world, "shot start=true bodyPart=" + part
                + " hitPoint=" + p[0] + "," + p[1] + "," + p[2] + " bulletVel=" + v[0] + "," + v[1] + "," + v[2]
                + " normal=" + -v[0] + "," + -v[1] + "," + -v[2]
                + " reachForWound=true timeBeforeReachForWound=0.06 grabHoldTime=1.0"
                + " addShockSpin=false spinePainTime=0 fling=false chickenArms=false"), "reach for arrow wound");
    }

    public void restoreBalanceAfterArrow() {
        nm.check(L.nm_agent_task_balance(agent, world, health < 140 ? "WEAK" : "*", null), "resume balance after arrow");
    }

    private void shotReaction(int part, double[] at, double[] direction, double health, boolean livingHost) {
        wakeCorpse();
        this.health = health;
        if (phase == Phase.DEAD) return;
        // Delirium's shot task uses 50 as the dying threshold. A standing living host should attempt to balance.
        boolean standing = livingHost && !fallen() && headMc()[1] - hipsMc()[1] > 0.55 * size.body;
        double minimumHealth = standing ? 150 : 50;
        float reactionHealth = (float) (health > 0 ? Math.max(minimumHealth, health) : health);
        L.nm_agent_task_shot(agent, world, "*", part, f(toNm(at)), f(dirToNm(direction)), reactionHealth);
        // On a light, non-lethal head hit the low end of the SDK's random torso response
        // can leave both feet planted while the hips slide back. Keep the middle response.
        if (standing && part == HEAD_PART && health > 0) {
            L.nm_msg_send_text(agent, world, "shot reachForWound=false spinePainMultiplier=1.5");
        } else {
            keepHandsOffHeadWound(part);
        }
    }

    /**
     * A living host shot in the head keeps the rest of GTA IV's shot reaction but not its reach for the wound: GTA's
     * head hit kills (nm_set_headshot_kills), so the game never shows it, and on Minecraft's big head the hand reaching
     * the head joint (at the jaw) reads as clutching the neck.
     */
    private void keepHandsOffHeadWound(int part) {
        if (part == HEAD_PART && health > 0) L.nm_msg_send_text(agent, world, "shot reachForWound=false");
    }

    // ------------------------------------------------------------------ guns (GTA IV's weapon reactions)

    /** Delirium's head part (a hit there is a headshot). */
    public static final int HEAD_PART = 12;

    private static boolean shotForceMissing, shotgunMissing;

    /** The reaction health for a hit: a living host on its feet never reacts as if dying. */
    private float reactionHealth(double health, boolean livingHost, double minimumStanding) {
        if (phase == Phase.DEAD || health <= 0) return (float) Math.max(0, health);
        boolean standing = !fallen() && headMc()[1] - hipsMc()[1] > 0.55 * size.body;
        return (float) Math.max(livingHost && standing ? minimumStanding : 50, health);
    }

    /**
     * One bullet: GTA IV's shot reaction with the weapon's taskparams set (PISTOL_WEAPON, SMG_WEAPON,
     * POWERFUL_WEAPON, "*") and bullet force (weaponinfo's, GTA's default 400), plus the bullet's push
     * `pushNs` on the struck part. A dead body only takes the push.
     */
    public int gunShot(double[] fromMc, double[] dirMc, double health, double pushNs, String set, double force,
                       boolean livingHost) {
        wakeCorpse();
        double[] at = new double[3];
        int part = aim(fromMc, dirMc, at);
        double[] dir = M.norm(dirMc);
        this.health = health;
        if (phase != Phase.DEAD) {
            float h = reactionHealth(health, livingHost, 120);
            float[] nAt = f(toNm(at)), nDir = f(dirToNm(dir));
            if (!shotForceMissing) {
                try {
                    L.nm_agent_task_shot_force(agent, world, set, part, nAt, nDir, h, (float) Math.max(1, force));
                } catch (UnsatisfiedLinkError e) {
                    shotForceMissing = true;
                }
            }
            if (shotForceMissing) L.nm_agent_task_shot(agent, world, set, part, nAt, nDir, h);
            keepHandsOffHeadWound(part);
        }
        L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(M.mul(dir, imp(pushNs)))));
        return part;
    }

    /**
     * A shotgun blast (or any pellets arriving in one tick): each pellet {fromX, fromY, fromZ, dirX, dirY, dirZ}
     * (MC world) on the part it strikes, as one reaction (GTA IV's TaskNMShotgun), each pellet pushing
     * `pushNsPerPellet`. Returns how many pellets struck a part.
     */
    public int gunShotgun(List<double[]> pellets, double health, double pushNsPerPellet, String set, double force,
                          boolean livingHost) {
        if (pellets.isEmpty()) return 0;
        if (pellets.size() == 1 || shotgunMissing || phase == Phase.DEAD) {
            for (double[] p : pellets) {
                double[] from = {p[0], p[1], p[2]}, dir = {p[3], p[4], p[5]};
                if (phase == Phase.DEAD || pellets.size() == 1) gunShot(from, dir, health, pushNsPerPellet, set, force, livingHost);
                else {
                    double[] at = new double[3];
                    aim(from, dir, at);
                    L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(M.mul(M.norm(dir), imp(pushNsPerPellet)))));
                }
            }
            if (phase != Phase.DEAD && pellets.size() > 1) {
                double[] p = pellets.get(pellets.size() - 1);
                gunShot(new double[]{p[0], p[1], p[2]}, new double[]{p[3], p[4], p[5]}, health, 0, set, force, livingHost);
            }
            return pellets.size();
        }
        this.health = health;
        float[] hits = new float[pellets.size() * 7];
        double[] at = new double[3];
        for (int i = 0; i < pellets.size(); i++) {
            double[] p = pellets.get(i);
            double[] from = {p[0], p[1], p[2]}, dir = M.norm(new double[]{p[3], p[4], p[5]});
            int part = aim(from, dir, at);
            double[] nAt = toNm(at), nDir = dirToNm(dir);
            int o = i * 7;
            hits[o] = part;
            for (int k = 0; k < 3; k++) {
                hits[o + 1 + k] = (float) nAt[k];
                hits[o + 4 + k] = (float) nDir[k];
            }
        }
        float h = reactionHealth(health, livingHost, 120);
        try {
            nm.check(L.nm_agent_task_shotgun(agent, world, set, hits, pellets.size(), h, (float) Math.max(1, force)), "shotgun blast");
            for (int i = 0; i < pellets.size(); i++) {
                if ((int) hits[i * 7] == HEAD_PART) {
                    keepHandsOffHeadWound(HEAD_PART);
                    break;
                }
            }
        } catch (UnsatisfiedLinkError e) {
            shotgunMissing = true;
            return gunShotgun(pellets, health, pushNsPerPellet, set, force, livingHost);
        }
        for (int i = 0; i < pellets.size(); i++) {
            int o = i * 7;
            float[] nAt = {hits[o + 1], hits[o + 2], hits[o + 3]};
            double[] dir = dirToMc(new double[]{hits[o + 4], hits[o + 5], hits[o + 6]});
            L.nm_agent_apply_push(agent, nAt, f(dirToNm(M.mul(dir, imp(pushNsPerPellet)))));
        }
        return pellets.size();
    }

    /** A shove (or a body bump) at a point, then the game's balance task so it staggers on its own. */
    public void shove(double[] atMc, double[] impulseMc, double[] lookAtMc) {
        wakeCorpse();
        double[] at = atMc != null ? atMc : chestMc();
        L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(imp(impulseMc))));
        if (phase != Phase.DEAD && !bracingRise()) {
            L.nm_agent_task_balance(agent, world, health < 140 ? "WEAK" : "*", lookAtMc != null ? f(toNm(lookAtMc)) : null);
        }
    }

    /**
     * The whole body moved on by `velocityMc` (MC world, blocks/s), every part alike: a killing blow's carry. A push
     * at a point only flings the limb it strikes off a limp body; the rest stays where it falls.
     */
    public void kick(double[] velocityMc) {
        wakeCorpse();
        nm.check(addAttachedVelocity( f(dirToNm(velocityMc))), "kick the body");
    }

    /** Give a fresh corpse a small share of the arrow's incoming velocity. */
    public void carryArrowImpact(double[] velocityMc) {
        double speed = M.len(velocityMc);
        if (speed > 1e-3) kick(M.mul(velocityMc, Math.min(0.016, 1.5 / speed)));
    }

    public void explosion(double[] atMc, double radius, double speed) {
        wakeCorpse();
        refreshWaterAfterReaction();
        L.nm_agent_task_explosion(agent, world, f(toNm(atMc)), (float) radius, (float) speed);
        // The SDK has already queued the blast impulses. The remaining task animates a living victim's reaction.
        if (phase == Phase.DEAD) L.nm_agent_task_stop(agent);
    }

    public double[] chestMc() {
        return boneMc(McRig.SPINE2);
    }

    /** Killed: limp, never gets up (the guide's kill recipe). */
    public void die() {
        refreshWaterAfterReaction();
        stopCrawling();
        releaseIdleArms();
        finishStepSupport();
        stopWalking();
        if (leftGrip != null) releaseGrab();
        cancelNavigationLanding();
        cancelGetUp();
        health = 0;
        L.nm_agent_task_stop(agent);
        L.nm_msg_send_text(agent, world, "stopAllBehaviours");
        L.nm_agent_set_dead(agent, 1);
        L.nm_agent_task_relax(agent, -1, -1);
        // The stock relax call still holds the captured joint angles with some muscle strength.
        nm.check(L.nm_msg_send_text(agent, world, "setStiffness mask=fb bodyStiffness=0 damping=0"),
                "release corpse muscles");
        phase = Phase.DEAD;
        limbInjury.clear();
    }

    // ------------------------------------------------------------------ get-up (our clip, the body keyframed on it)

    public void startGetUp() { startGetUp(null, Float.NaN); }

    public void startGetUp(double[] feetMc) { startGetUp(feetMc, Float.NaN); }

    /** Play the clip on the collision surface and plant its final stance at the approved feet. */
    public void startGetUp(double[] feetMc, float facing) {
        if (severedMask != 0 || phase == Phase.GETUP) return;
        releaseIdleArms();
        resetGetUpWait();
        float[] head = new float[3];
        int[] faceUp = new int[1];
        L.nm_agent_get_lying(agent, head, faceUp);
        getUp = new GetUpMotion(nm.clips, bones, faceUp[0] == 0, head,
                feetMc == null ? null : toRig(feetMc), facing, healthRatio());
        phase = Phase.GETUP;
        L.nm_agent_task_stop(agent);
        L.nm_msg_send_text(agent, world, "stopAllBehaviours");
        L.nm_agent_keyframe(agent, "fb", 1);
    }

    /** Release the current frame to the solver without rewinding the rise or changing its pose. */
    public void cancelGetUp() {
        if (phase != Phase.GETUP) return;
        if (getUp.bracing()) {
            nm.check(L.nm_agent_hold(agent, "ub", 0, 0, 0), "release recovery muscles");
            nm.check(L.nm_agent_follow(agent, "ub", 0), "release recovery targets");
        }
        nm.check(L.nm_agent_keyframe(agent, "fb", 0), "release the get-up pose");
        nm.check(L.nm_rig_incoming(rig, agent, null), "clear the get-up target");
        clearGetUp();
    }

    public boolean bracingRise() { return getUp != null && getUp.bracing(); }

    /** Only assist a weight-bearing crouch. The chest and arms are free to react from
     * the first frame of contact. A second blow can break the remaining leg support. */
    public boolean braceGetUpHit(double[] velocityMc) {
        if (phase != Phase.GETUP || severedMask != 0 || !getUp.canBrace()) return false;
        double[] hips = hipsMc();
        if (hips[1] - origin[1] < (getUp.groundZ + .24) * size.body || headMc()[1] - hips[1] < .30 * size.body
                || !(supportsRise(McRig.L_FOOT, hips) || supportsRise(McRig.R_FOOT, hips))) return false;
        double[] kick = M.limit(M.flat(velocityMc), 1.65 * size.body);
        if (M.len(kick) < .05) return false;
        nm.check(L.nm_agent_keyframe(agent, "fb", 0), "release the rising upper body");
        nm.check(L.nm_agent_keyframe(agent, "lb", 1), "keep the rising legs planted");
        nm.check(L.nm_agent_hold(agent, "ub", 11, 1, .9f), "brace the rising torso");
        nm.check(L.nm_agent_follow(agent, "ub", .82f), "reach for balance");
        getUp.brace(ticks, kick, dirToNm(kick));
        return true;
    }

    private boolean supportsRise(int foot, double[] hips) {
        double[] ankle = boneMc(foot);
        double s = size.body;
        if (Math.hypot(ankle[0] - hips[0], ankle[2] - hips[2]) > .40 * s) return false;
        // A deeply bent shin raises the ankle even with a corner of the foot planted.
        return Double.isFinite(groundHeight(ankle[0], ankle[2], ankle[1] - .245 * s, ankle[1] + .015 * s));
    }

    /** A rising body with its weight back over a foot can balance from the current frame before taking a hit. */
    public boolean interruptGetUpForHit() {
        if (phase != Phase.GETUP) return false;
        if (!uprightAt(getUp.groundZ * size.body + origin[1])
                || !(footHasSupport(McRig.L_FOOT) || footHasSupport(McRig.R_FOOT))) {
            boolean animated = !getUp.bracing();
            cancelGetUp();
            // Keyframe velocities include root alignment and the compressed capture's
            // hand swing. Releasing those velocities can launch a seated body against
            // the incoming blow. Keep every transform and let the hit supply momentum.
            if (animated) {
                int count = fitted.contactShapes().length;
                partBuffer.read(agent, "interrupted rise pose");
                float[] states = partBuffer.stationary();
                nm.check(L.nm_agent_set_part_states(agent, states, count), "release animated velocity");
            }
            return false;
        }
        // The keyframed agent remembers that it fell. Rebuild from the current frame and establish foot contacts
        // before the hit starts its own task. Keep the host's tick and recovery clocks where they were.
        rebuildAndBalance(bones, null);
        clearGetUp();
        nm.check(L.nm_agent_step(agent, world, DT * 0.5f), "establish foot contacts after getting up");
        readPose();
        return true;
    }

    private boolean footHasSupport(int foot) {
        double[] ankle = boneMc(foot);
        double sole = ankle[1] - StairGait.ANKLE_HEIGHT * size.body;
        return Double.isFinite(groundHeight(ankle[0], ankle[2], sole - 0.15, sole + 0.08));
    }

    /** The old agent still counts as fallen. Rebuild from the live pose, never the standing end frame. */
    public void finishGetUpAndBalance() {
        if (phase != Phase.GETUP) return;
        double[] carry = getUp.carry();
        rebuildAndBalance(bones, null);
        clearGetUp();
        if (carry != null) kick(carry);
    }

    private void clearGetUp() {
        phase = Phase.ACTIVE;
        getUp = null;
    }

    public void resumeWalking() {
        if (fallen()) {
            double[][] previous = new double[bones.length][];
            double[] movement = dirToNm(M.mul(motionMc(), DT / size.body));
            for (int i = 0; i < bones.length; i++) {
                previous[i] = bones[i].clone();
                for (int axis = 0; axis < 3; axis++) previous[i][axis] -= movement[axis];
            }
            rebuildAndBalance(bones, previous);
        } else if (!balancing()) {
            startWalking();
        }
    }

    private void rebuildAndBalance(double[][] pose, double[][] previous) {
        L.nm_rig_destroy(rig);
        rig = null;
        L.nm_agent_destroy(agent);
        agent = null;
        createAgent(pose, previous);
        setStrength(strength);
        L.nm_agent_task_balance(agent, world, health < 140 ? "WEAK" : "*", null);
    }

    public void destroy() {
        if (rig != null) { L.nm_rig_destroy(rig); rig = null; }
        if (agent != null) { L.nm_agent_destroy(agent); agent = null; }
        if (world != null) { L.nm_world_destroy(world); world = null; }
    }
    /** Keep the incoming pose and root motion while damping implausible limb velocities at a clip change. */
    public boolean takeLocomotionPose(double[][] current, double[][] previous, float frameSeconds, double[] motion) {
        if (phase == Phase.DEAD || severedMask != 0) return false;
        validateAnimationFrame(current);
        validateAnimationFrame(previous);
        validateAnimationInterval(frameSeconds);
        if (motion == null || motion.length != 3) throw new IllegalArgumentException("Invalid locomotion velocity");
        for (double value : motion) {
            if (!Float.isFinite((float) value)) throw new IllegalArgumentException("Locomotion velocity exceeds native range");
        }

        // Bound the previous sample before the SDK derives velocities. The visible current frame is unchanged.
        double[] root = current[McRig.HIPS], previousRoot = previous[McRig.HIPS];
        double[] travel = {root[0] - previousRoot[0], root[1] - previousRoot[1], root[2] - previousRoot[2]};
        double[] incoming = dirToNm(M.mul(motion, frameSeconds / size.body));
        double maxStep = 3 * frameSeconds, maxAngle = 8 * frameSeconds;
        double[][] limited = new double[McRig.BONES][];
        for (int i = 0; i < limited.length; i++) {
            double[] now = current[i], before = previous[i], frame = before.clone();
            double[] relative = new double[3];
            for (int axis = 0; axis < 3; axis++) relative[axis] = now[axis] - before[axis] - travel[axis];
            double length = M.len(relative);
            if (!Double.isFinite(length)) throw new IllegalArgumentException("Invalid locomotion displacement");
            double factor = Math.min(1, maxStep / Math.max(length, 1e-9));
            for (int axis = 0; axis < 3; axis++) frame[axis] = now[axis] - incoming[axis] - relative[axis] * factor;

            double[] rotation = M.qNorm(Arrays.copyOfRange(now, 3, 7));
            double[] oldRotation = M.qNorm(Arrays.copyOfRange(before, 3, 7));
            double angle = M.len(M.toAxisAngle(M.qMul(M.qConj(rotation), oldRotation)));
            if (angle > maxAngle) {
                double[] clamped = M.slerp(rotation, oldRotation, maxAngle / angle);
                System.arraycopy(clamped, 0, frame, 3, 4);
            }
            limited[i] = frame;
        }
        if (!takeAnimationPose(current, limited, frameSeconds)) return false;
        // Per-limb movement can shift the mass-weighted velocity away from the entity's incoming velocity.
        double[] correction = M.sub(motion, motionMc());
        if (M.dot(correction, correction) > 1e-8) kick(correction);
        return true;
    }

   public boolean takeAnimationPose(double[][] current, double[][] previous, float frameSeconds) {
      if (phase == Phase.DEAD || severedMask != 0) return false;
      validateAnimationFrame(current);
      if (previous != null) validateAnimationFrame(previous);
      validateAnimationInterval(frameSeconds);
      float[] nativeCurrent = nativeRigFrames(current);
      float[] nativePrevious = previous == null ? null : nativeRigFrames(previous);
      for(float value:nativeCurrent) if(!Float.isFinite(value)) throw new IllegalArgumentException("Animation frame exceeds native range");
      if (nativePrevious != null) {
         for (int i = 0; i < nativePrevious.length; i++) {
            if (!Float.isFinite(nativePrevious[i])) throw new IllegalArgumentException("Previous animation frame exceeds native range");
            if (i % 7 < 3 && !Float.isFinite((nativeCurrent[i] - nativePrevious[i]) / frameSeconds)) {
               throw new IllegalArgumentException("Animation velocity exceeds native range");
            }
         }
      }
      finishStepSupport();cancelNavigationLanding();cancelGetUp();
      if (leftGrip != null) releaseGrab();
      stopWalking();releaseIdleArms();
      nm.check(L.nm_agent_task_stop(agent),"stop animation predecessor");
      nm.check(L.nm_msg_send_text(agent,world,"stopAllBehaviours"),"release animated behaviours");
      nm.check(L.nm_agent_keyframe(agent,"fb",0),"release animation keyframes");
      nm.check(L.nm_agent_follow(agent,"fb",0),"release animation follow");
      nm.check(L.nm_rig_incoming(rig,agent,null),"clear animation target");
      nm.check(L.nm_rig_take(rig,agent,nativeCurrent,nativePrevious,
         previous==null?0:frameSeconds),"take animation pose and momentum");
      readPose();
      nm.check(L.nm_agent_task_balance(agent,world,health<140?"WEAK":"*",null),"balance after animation");
      resetGetUpWait();
      return true;
   }
    private static void validateAnimationInterval(float frameSeconds) {
        if (!Float.isFinite(frameSeconds) || frameSeconds <= 0 || frameSeconds > 0.25f) {
            throw new IllegalArgumentException("Animation interval must be within (0, 0.25]");
        }
    }

   private static void validateAnimationFrame(double[][] frame) {
      if(frame==null || frame.length!=McRig.BONES) throw new IllegalArgumentException("Invalid animation bone count");
      for(double[] bone:frame) {
         if(bone==null || bone.length!=7) throw new IllegalArgumentException("Invalid animation bone frame");
         for(double v:bone) if(!Double.isFinite(v)) throw new IllegalArgumentException("Nonfinite animation frame");
         double norm=0;for(int i=3;i<7;i++)norm+=bone[i]*bone[i];
         if(norm<0.99 || norm>1.01) throw new IllegalArgumentException("Animation rotation is not normalized");
      }
   }
    private int severedMask;
    private final double[][] detachedOffsets=new double[10][],detachedRotations=new double[10][];
    private boolean crawling;
   public int severedMask() {return severedMask;}
   public boolean legsSevered() {return (severedMask&0x3c0)!=0;}
   public double[] saveDetachedState() {
      return snapshot(false);
   }
   public double[] saveBodyState() { return snapshot(true); }
   private double[] snapshot(boolean allParts) {
      int count = partBuffer.count;
      double[] out = new double[bodyStateLength()];
      float[] transforms = partBuffer.read(agent, "save detached poses");
      for (int i = 0; i < count; i++) {
         if (!allParts && !detachedNative(i)) continue;
         int src = i * PartStateBuffer.TRANSFORM, dst = i * PartStateBuffer.STATE;
         out[dst] = transforms[src] + origin[0];
         out[dst + 1] = transforms[src + 2] + origin[1];
         out[dst + 2] = -transforms[src + 1] + origin[2];
         for (int j = 3; j < 7; j++) out[dst + j] = transforms[src + j];
         partBuffer.readVelocity(agent, i);
         for (int j = 0; j < 3; j++) {
            out[dst + 7 + j] = partBuffer.linear[j];
            out[dst + 10 + j] = partBuffer.angular[j];
         }
      }
      // Mesh-to-native offsets depend on the pose at the original cut. Recomputing
      // them from the reloaded host can shift or twist an otherwise restored piece.
      for (int part=0;part<10;part++) if ((severedMask & (1<<part)) != 0) {
         System.arraycopy(detachedOffsets[part],0,out,count*13+part*7,3);
         System.arraycopy(detachedRotations[part],0,out,count*13+part*7+3,4);
      }
      return out;
   }
   public int bodyStateLength() {
      return fitted.contactShapes().length * 13 + 70;
   }

   public void resumeLivingPose(int mask, double[] saved, double[] displacement) {
      if (!tryResumeLivingPose(mask, saved, displacement)) throw new IllegalArgumentException("Invalid suspended body snapshot");
   }

   /** A bad snapshot returns false before changing the agent. Native errors still propagate. */
   public boolean tryResumeLivingPose(int mask, double[] saved, double[] displacement) {
      int count = fitted.contactShapes().length;
      if (saved == null || saved.length != bodyStateLength()) return false;
      for (int part = 0; part < count; part++) {
         for (int axis = 0; axis < 3; axis++) saved[part * 13 + axis] += displacement[axis];
      }
      if (!validBodyState(saved)) return false;
      applyBodyState(mask, saved);
      loosenForFreeMotion();
      return true;
   }

   public void restoreBodyState(int mask, double[] saved) {
      if (!validBodyState(saved)) throw new IllegalArgumentException("Invalid full body snapshot");
      applyBodyState(mask, saved);
   }

   private boolean validBodyState(double[] saved) {
      if (severedMask != 0 || saved == null || saved.length != bodyStateLength()) return false;
      for (double value : saved) if (!Float.isFinite((float) value)) return false;
      for (int part = 0; part < fitted.contactShapes().length; part++) {
         double norm = 0;
         for (int j = 3; j < 7; j++) norm += saved[part * 13 + j] * saved[part * 13 + j];
         if (norm < .9 || norm > 1.1) return false;
      }
      return true;
   }

   private void applyBodyState(int mask, double[] saved) {
      int count = fitted.contactShapes().length;
      for (int part=0; part<count; part++) {
         int o=part*13;
         nm.check(L.nm_agent_set_part_state(agent,part,f(toNm(Arrays.copyOfRange(saved,o,o+3))),
            f(Arrays.copyOfRange(saved,o+3,o+7)), f(Arrays.copyOfRange(saved,o+7,o+10)),
            f(Arrays.copyOfRange(saved,o+10,o+13))), "restore full body part");
      }
      readPose();
      restoreDetachedState(mask,saved);
      readPose();
   }
   public void restoreDetachedState(int mask, double[] saved) {
      if (severedMask != 0) throw new IllegalStateException("Detached state must be restored before cutting");
      int nativeLength = fitted.contactShapes().length * 13;
      // Legacy snapshots contained native state only.
      boolean valid = saved != null && (saved.length == nativeLength || saved.length == nativeLength + 70);
      if (valid) for (double value : saved) if (!Double.isFinite(value)) { valid = false; break; }
      int[] parents = new int[fitted.contactShapes().length];
      int[] parent = new int[1];
      for (int i = 0; i < parents.length; i++) {
         nm.check(L.nm_build_part_info(fitted.build(), i, null, null, null, parent), "restore limb hierarchy");
         parents[i] = parent[0];
      }
      for (int upper : new int[]{2, 4, 6, 8, 0}) {
         if ((mask & (upper==0 ? 1 : 3 << upper)) == 0) continue;
         int root = nm.map[McRig.PART_BONE[upper]];
         List<Integer> parts = new ArrayList<>();
         boolean validLimb = valid;
         for (int i = 0; i < parents.length; i++) {
            int ancestor = i;
            for (int depth = 0; ancestor >= 0 && depth < parents.length; depth++) {
               if (ancestor == root) { parts.add(i); break; }
               ancestor = parents[ancestor];
            }
         }
         if (validLimb) for (int part : parts) {
            double norm = 0;
            for (int j = 3; j < 7; j++) norm += saved[part * 13 + j] * saved[part * 13 + j];
            if (norm < .9 || norm > 1.1) { validLimb = false; break; }
         }
         // An old/malformed pose must still preserve the missing-limb mask. Never
         // restore only some joints of a limb, which would stretch its constraints.
         severLimb(upper, validLimb ? () -> {
            for (int part : parts) {
               int o = part * 13;
               nm.check(L.nm_agent_set_part_state(agent, part, f(toNm(Arrays.copyOfRange(saved, o, o + 3))),
                  f(Arrays.copyOfRange(saved, o + 3, o + 7)), f(Arrays.copyOfRange(saved, o + 7, o + 10)),
                  f(Arrays.copyOfRange(saved, o + 10, o + 13))), "restore limb before severing");
            }
         } : null);
         if (validLimb && saved.length == nativeLength + 70) {
            boolean validMesh = true;
            for (int part=upper;part<=upper+(upper==0?0:1);part++) {
               double norm=0;
               for(int j=3;j<7;j++) norm+=saved[nativeLength+part*7+j]*saved[nativeLength+part*7+j];
               if(norm<.9 || norm>1.1) validMesh=false;
            }
            if(validMesh) for (int part=upper;part<=upper+(upper==0?0:1);part++) {
               int o=nativeLength+part*7;
               detachedOffsets[part]=Arrays.copyOfRange(saved,o,o+3);
               detachedRotations[part]=Arrays.copyOfRange(saved,o+3,o+7);
            }
         }
      }
   }
   private boolean detachedNative(int part) {return severedMask!=0 && L.nm_agent_is_severed(agent,part)==1;}
   private int addAttachedVelocity(float[] delta) {
      if(severedMask==0) return L.nm_agent_add_velocity(agent,delta);
      int count=fitted.contactShapes().length;
      float[] transforms=new float[count*7],linear=new float[3],angular=new float[3];
      nm.check(L.nm_agent_get_part_transforms(agent,transforms,count),"attached velocity poses");
      for(int i=0;i<count;i++) if(!detachedNative(i)) {
         nm.check(L.nm_agent_get_part_velocity(agent,i,linear,angular),"attached velocity");
         for(int axis=0;axis<3;axis++)linear[axis]+=delta[axis];
         nm.check(L.nm_agent_set_part_state(agent,i,Arrays.copyOfRange(transforms,i*7,i*7+3),Arrays.copyOfRange(transforms,i*7+3,i*7+7),linear,angular),"accelerate attached part");
      }
      return 0;
   }
   public void stopCrawling() {
      if(crawling) {L.nm_msg_send_text(agent,world,"pointArm start=false");crawling=false;}
   }
   public void crawl(double dx,double dz) {
      double length=Math.hypot(dx,dz);
      if(!legsSevered() || (severedMask&0x3c)==0x3c || phase!=Phase.ACTIVE || length<1e-5) {stopCrawling();return;}
      double[] hips=hipsMc(),chest=chestMc();
      dx/=length;dz/=length;
      int cycle=ticks%24;
      boolean left=(severedMask&(1<<2))!=0 || (severedMask&(1<<4))==0 && cycle>=12;
      if(!crawling || cycle==0 || cycle==12) {
         double[] target=M.mul(toNm(new double[]{chest[0]+dx*.45,chest[1]-.12,chest[2]+dz*.45}),1/fitted.scale());
         nm.check(L.nm_msg_send_text(agent,world,"pointArm start=true useLeftArm="+left+" armStiffness=8 armDamping=0.9 armStraightness=0.8 target="+target[0]+","+target[1]+","+target[2]),"crawl reach");
      }
      crawling=true;
      if(cycle%12>=4 && cycle%12<=8) {
         nm.check(L.nm_agent_get_part_velocity(agent,0,velocity,null),"crawl pelvis speed");
         double speed=velocity[0]*dx-velocity[1]*dz;
         if(speed<.45) {
            double force=imp(20)*Math.min(1,(.45-speed)/.2);
            nm.check(L.nm_agent_apply_impulse(agent,nm.map[McRig.SPINE2],f(toNm(chest)),f(dirToNm(new double[]{dx*force,0,dz*force}))),"crawl pull");
         }
      }
   }
   public boolean severHead() { return severLimb(0, null); }
   private double[] detachedState(double[] state) {
      if(severedMask==0) return state;
      float[] transforms=new float[fitted.contactShapes().length*7];
      nm.check(L.nm_agent_get_part_transforms(agent,transforms,fitted.contactShapes().length),"detached limb pose");
      for(int part=0;part<10;part++) if((severedMask&(1<<part))!=0) {
         int offset=nm.map[McRig.PART_BONE[part]]*7,o=part*7;
         double[] q=McRig.nmToMcRot(new double[]{transforms[offset+3],transforms[offset+4],transforms[offset+5],transforms[offset+6]});
         double[] position=M.add(toMc(new double[]{transforms[offset],transforms[offset+1],transforms[offset+2]}),M.rot(q,detachedOffsets[part]));
         double[] rotation=M.qMul(q,detachedRotations[part]);
         System.arraycopy(position,0,state,o,3);System.arraycopy(rotation,0,state,o+3,4);
      }
      return state;
   }
   public boolean severLimb(int upper) {
      return upper!=0 && severLimb(upper, null);
   }
   private boolean severLimb(int upper, Runnable beforeSever) {
      if(upper!=0 && upper!=2 && upper!=4 && upper!=6 && upper!=8) return false;
      if((severedMask&(1<<upper))!=0) return false;
      wakeCorpse();
      finishStepSupport();cancelNavigationLanding();stopWalking();
      double[] state=renderState();
      float[] nativePose=new float[fitted.contactShapes().length*7];
      nm.check(L.nm_agent_get_part_transforms(agent,nativePose,fitted.contactShapes().length),"capture sever pose");
      for(int part=upper;part<=upper+(upper==0?0:1);part++) {
         int offset=nm.map[McRig.PART_BONE[part]]*7;
         double[] nativeQ={nativePose[offset+3],nativePose[offset+4],nativePose[offset+5],nativePose[offset+6]};
         double[] mcQ=McRig.nmToMcRot(nativeQ),centre=toMc(new double[]{nativePose[offset],nativePose[offset+1],nativePose[offset+2]});
         int o=part*7;double[] renderQ={state[o+3],state[o+4],state[o+5],state[o+6]};
         detachedOffsets[part]=M.rot(M.qConj(mcQ),M.sub(new double[]{state[o],state[o+1],state[o+2]},centre));
         detachedRotations[part]=M.qMul(M.qConj(mcQ),renderQ);
      }
      // Capture mesh offsets at the host pose, then restore native parts without
      // stepping the still-connected joints before the SDK separates the limb.
      if (beforeSever != null) beforeSever.run();
      nm.check(L.nm_agent_sever(agent,world,nm.map[McRig.PART_BONE[upper]],null,null),"sever limb");
      severedMask|=upper==0?1:(3<<upper);
       if (upper != 0) limbInjury.set((upper - 2) / 2, 0);
      readPose();return true;
   }
}
