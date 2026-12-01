package dev.ragdoll.forge.body;

import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.entity.LivingEntity;

/** Shared animation sample for rendering and the first physical frame. No native calls. */
public final class AnimationFrames {
    private AnimationFrames() {}
    public static double[][] sample(LivingEntity entity, double[] origin, float delta) {
        BipedSize size=HostTypes.size(entity);
        double x=entity.xo+(entity.getX()-entity.xo)*delta;
        double y=entity.yo+(entity.getY()-entity.yo)*delta;
        double z=entity.zo+(entity.getZ()-entity.zo)*delta;
        double yaw=entity.yBodyRotO+net.minecraft.util.Mth.wrapDegrees(entity.yBodyRot-entity.yBodyRotO)*delta;
        // walkAnimation is updated on clients only. walkDist follows actual Entity.move on both sides.
        double distance=Math.hypot(entity.getX()-entity.xo,entity.getZ()-entity.zo);
        double speed=distance>1 ? 0 : Math.min(1,distance/(.16*size.body));
        double phase=(entity.walkDistO+(entity.walkDist-entity.walkDistO)*delta)*8/size.body;
        double[] hips={(x-origin[0])/size.body,-(z-origin[2])/size.body,(y-origin[1])/size.body+.75};
        double[][] frame=McRig.walkingPose(hips,yaw,phase,speed);
        double headYaw=entity.yHeadRotO+net.minecraft.util.Mth.wrapDegrees(entity.yHeadRot-entity.yHeadRotO)*delta;
        double pitch=entity.xRotO+(entity.getXRot()-entity.xRotO)*delta;
        double[] turn=dev.ragdoll.pose.M.qAxisAngle(new double[]{0,0,1},Math.toRadians(-net.minecraft.util.Mth.wrapDegrees((float)(headYaw-yaw))));
        double[] nod=dev.ragdoll.pose.M.qAxisAngle(new double[]{1,0,0},Math.toRadians(pitch));
        int head=McRig.HEAD_B;
        double[] q=dev.ragdoll.pose.M.qMul(turn,dev.ragdoll.pose.M.qMul(java.util.Arrays.copyOfRange(frame[head],3,7),nod));
        System.arraycopy(q,0,frame[head],3,4);
        AnimationCombat.apply(frame,entity,delta,yaw);
        return frame;
    }
}
