package dev.ragdoll.nm;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;

/**
 * One get-up attempt, from the solver pose to the moment it can take the weight again.
 * Clip selection, grounding and playback live here. NmBody owns all native commands and
 * checks the actual torso and feet against its current terrain before handing off.
 */
final class GetUpMotion {
    private static final double HEALTHY_SECONDS = 1.8, WOUNDED_SECONDS = 2.1;
    private static final double HANDOFF = .82;
    private final GetUpClips clips;
    private final GetUpClips.Rise take;
    private final double[][] initial, stand;
    private final double[] hips;
    private final boolean prone;
    private final double yaw, clipDuration, duration;
    final double groundZ;
    final float facing;
    private double elapsed;
    private int hitTick;
    private double[] kick, rigKick;

    GetUpMotion(GetUpClips clips, double[][] bones, boolean prone, float[] head,
                double[] feet, float requestedFacing, double healthRatio) {
        this.clips = clips;
        this.initial = bones;
        this.prone = prone;
        hips = new double[]{bones[McRig.HIPS][0], bones[McRig.HIPS][1]};
        groundZ = feet == null ? lowestPoint(bones) : feet[2];
        take = clips == null ? null : clips.start(bones, groundZ);
        yaw = take == null ? lyingYaw(head, prone) : take.yaw();
        facing = feet != null && Float.isFinite(requestedFacing) ? requestedFacing : (float) -Math.toDegrees(yaw);
        stand = feet == null ? null : McRig.bipedPose(new double[]{feet[0], feet[1], groundZ + .75}, facing, 0, 0, 0);
        clipDuration = take == null ? NmBody.GETUP_TIME : clips.duration[take.clip()];
        // Healing mid-motion must not change the playback rate.
        duration = feet == null ? clipDuration : M.lerp(WOUNDED_SECONDS, HEALTHY_SECONDS, healthRatio);
    }

    private static double lowestPoint(double[][] bones) {
        double low = Double.POSITIVE_INFINITY;
        for (int j = 0; j < McRig.BONES; j++) low = Math.min(low, bones[j][2] - McRig.THICK[j]);
        return low;
    }

    private static double lyingYaw(float[] head, boolean prone) {
        if (Math.hypot(head[0], head[1]) < 1e-3) return 0;
        return prone ? Math.atan2(head[0], -head[1]) : Math.atan2(-head[0], head[1]);
    }

    String name() { return take != null ? clips.name(take.clip()) : prone ? "own prone" : "own supine"; }
    boolean ended() { return elapsed >= duration; }
    boolean bracing() { return kick != null; }
    double[] carry() { return kick; }

    boolean canBrace() {
        return stand != null && !bracing() && elapsed >= .39 * duration && elapsed <= .80 * duration;
    }

    void brace(int tick, double[] velocityMc, double[] velocityRig) {
        hitTick = tick;
        kick = velocityMc;
        rigKick = velocityRig;
    }

    boolean canHandOff(int tick) {
        if (bracing()) return elapsed >= .78 * duration && tick - hitTick >= 3;
        return stand != null && elapsed >= HANDOFF * duration;
    }

    double[][] advance(int tick, BipedSize size) {
        elapsed = Math.min(duration, elapsed + NmBody.DT);
        double t = clipDuration * (elapsed / duration);
        double[][] pose = frame(t);
        // Ground the capture before fading in. A resting wrist below the skin's
        // floor must not lift the entire body as the first frame blends in.
        if (take != null && clips.captured()) McRig.groundPose(pose, groundZ, size);
        if (t < NmBody.GETUP_BLEND) pose = McRig.blend(initial, pose, M.smoothstep(0, 1, t / NmBody.GETUP_BLEND));
        if (bracing()) {
            double weight = .12 * M.smoothstep(0, 6, tick - hitTick) / size.body;
            for (double[] bone : pose) {
                bone[0] += rigKick[0] * weight;
                bone[1] += rigKick[1] * weight;
            }
        }
        return pose;
    }

    private double[][] frame(double t) {
        if (take != null && clips.captured() && stand != null)
            return clips.anchored(take, t, stand[McRig.HIPS], McRig.nmYaw(facing));
        double[][] pose = take != null ? clips.at(take, t)
                : McRig.getUpPose(prone, Math.min(1, t / NmBody.GETUP_TIME), hips, groundZ, yaw);
        if (stand == null) return pose;
        double blend = M.smoothstep(clipDuration - .40, clipDuration, t);
        return blend > 0 ? McRig.blend(pose, stand, blend) : pose;
    }
}
