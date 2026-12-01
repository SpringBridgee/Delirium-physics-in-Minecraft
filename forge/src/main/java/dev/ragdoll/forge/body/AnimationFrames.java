package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** Shared animation sample for rendering and the first physical frame. No native calls. */
public final class AnimationFrames {
    private AnimationFrames() {}

    public record Gait(float previousPhase, float phase, float amount, float previousYaw, float yaw) {}

    public static Gait gait(LivingEntity entity) {
        double scale = HostTypes.size(entity).body;
        double distance = Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo);
        float amount = distance > 1 || !entity.onGround() ? 0 : (float) Math.min(1, distance / (.16 * scale));
        return new Gait((float) (entity.walkDistO * 8 / scale), (float) (entity.walkDist * 8 / scale), amount,
                entity.yBodyRotO, entity.yBodyRot);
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
        double[][] frame=McRig.walkingPose(hips,yaw,phase,gait.amount());
        double headYaw=entity.yHeadRotO+net.minecraft.util.Mth.wrapDegrees(entity.yHeadRot-entity.yHeadRotO)*delta;
        double pitch=entity.xRotO+(entity.getXRot()-entity.xRotO)*delta;
        double[] turn=dev.ragdoll.pose.M.qAxisAngle(new double[]{0,0,1},Math.toRadians(-net.minecraft.util.Mth.wrapDegrees((float)(headYaw-yaw))));
        double[] nod=dev.ragdoll.pose.M.qAxisAngle(new double[]{1,0,0},Math.toRadians(pitch));
        int head=McRig.HEAD_B;
        double[] q=dev.ragdoll.pose.M.qMul(turn,dev.ragdoll.pose.M.qMul(java.util.Arrays.copyOfRange(frame[head],3,7),nod));
        System.arraycopy(q,0,frame[head],3,4);
        AnimationCombat.apply(frame, entity, delta, yaw);
        return frame;
    }
}
