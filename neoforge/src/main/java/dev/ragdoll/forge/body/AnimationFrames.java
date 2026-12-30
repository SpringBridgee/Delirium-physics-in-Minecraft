package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** Shared animation sample for rendering and the first physical frame. No native calls. */
public final class AnimationFrames {
    private AnimationFrames() {}

    public record Gait(float previousPhase, float phase, float amount, float previousYaw, float yaw, float previousAmount, boolean gunReady) {
        public Gait(float previousPhase, float phase, float amount, float previousYaw, float yaw) {
            this(previousPhase, phase, amount, previousYaw, yaw, amount, false);
        }
    }

    private record Stride(int tick, float start, float end) {}
    private static final java.util.Map<LivingEntity, Stride> STRIDES = new java.util.WeakHashMap<>();

    private static synchronized Stride stride(LivingEntity entity, float target, boolean reset) {
        Stride last = STRIDES.get(entity);
        int tick = entity.tickCount;
        float start = target;
        if (!reset && last != null) {
            if (last.tick == tick) start = last.start;
            else if (tick - last.tick == 1) start = last.end;
        }
        float end = start + Mth.clamp(target - start, -.25f, .34f);
        Stride next = new Stride(tick, start, end);
        STRIDES.put(entity, next);
        return next;
    }

    public static Gait gait(LivingEntity entity) {
        // Publish a pair of stroke samples through the same packet as walking. Wrapping the start
        // only keeps interpolation continuous across the end of a cycle and on long-running worlds.
        if (HostTypes.swimming(entity)) {
            float start = (float) ((entity.level().getGameTime() * .16 + entity.getId()) % (2 * Math.PI));
            return new Gait(start, start + .16f, 0, entity.yBodyRotO, entity.yBodyRot);
        }
        double scale = HostTypes.size(entity).body;
        double distance = Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo);
        float amount = distance > 1 || !entity.onGround() ? 0 : (float) Math.min(1, distance / (.22 * scale));
        Stride stride = stride(entity, amount, distance > 1 || !entity.onGround());
        // Vanilla only syncs aggression, not Mob.getTarget(). Include the decision
        // in gait equality so stationary aim changes also reach remote observers.
        boolean gunReady = entity instanceof net.minecraft.world.entity.Mob mob
                && HumanoidGun.holding(mob) && HumanoidGun.ready(mob);
        return new Gait(phase(entity.walkDistO, scale), phase(entity.walkDist, scale), stride.end,
                entity.yBodyRotO, entity.yBodyRot, stride.start, gunReady);
    }

    // Vanilla walkDist already includes a 0.6 distance factor. A cycle is TWO
    // steps: the old multiplier of 8 produced over eight steps/sec at 0.28 m/tick.
    // Smaller bodies use a modest cadence increase rather than doubling it.
    static float phase(float walkDistance, double scale) {
        return (float) (walkDistance * 3 / Math.sqrt(scale));
    }

    public static double[][] sample(LivingEntity entity, double[] origin, float delta) {
        return sample(entity, origin, delta, gait(entity));
    }

    public static double[][] sample(LivingEntity entity, double[] origin, float delta, Gait gait) {
        BipedSize size=HostTypes.size(entity);
        double x=entity.xo+(entity.getX()-entity.xo)*delta;
        double y=entity.yo+(entity.getY()-entity.yo)*delta;
        double z=entity.zo+(entity.getZ()-entity.zo)*delta;
        double yaw = Mth.rotLerp(delta, gait.previousYaw(), gait.yaw());
        double phase = Mth.lerp(delta, gait.previousPhase(), gait.phase());
        double[] hips={(x-origin[0])/size.body,-(z-origin[2])/size.body,(y-origin[1])/size.body+.75};
        double surface = HostTypes.swimSurface(entity);
        boolean swimming = Double.isFinite(surface);
        double[][] frame;
        if (swimming) {
            // At the surface keep the pelvis just submerged. Deeper swimmers follow their actual depth.
            hips[2] = Math.min(hips[2], (surface - origin[1]) / size.body - .06);
            frame = McRig.swimmingPose(hips, yaw, phase);
        } else {
            frame = McRig.walkingPose(hips, yaw, phase, Mth.lerp(delta, gait.previousAmount(), gait.amount()));
        }
        double headYaw=entity.yHeadRotO+net.minecraft.util.Mth.wrapDegrees(entity.yHeadRot-entity.yHeadRotO)*delta;
        double pitch=entity.xRotO+(entity.getXRot()-entity.xRotO)*delta;
        double[] turn=dev.ragdoll.pose.M.qAxisAngle(new double[]{0,0,1},Math.toRadians(-net.minecraft.util.Mth.wrapDegrees((float)(headYaw-yaw))));
        double[] nod=dev.ragdoll.pose.M.qAxisAngle(new double[]{1,0,0},Math.toRadians(pitch));
        int head=McRig.HEAD_B;
        double[] q=dev.ragdoll.pose.M.qMul(turn,dev.ragdoll.pose.M.qMul(java.util.Arrays.copyOfRange(frame[head],3,7),nod));
        System.arraycopy(q,0,frame[head],3,4);
        AnimationCombat.apply(frame, entity, delta, yaw, swimming, phase, gait.gunReady());
        return frame;
    }
}
