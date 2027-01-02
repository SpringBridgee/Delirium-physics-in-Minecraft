package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.ragdoll.physics.Skeleton.*;

/** Two-link support solve. Use the live ankles, including the height difference on steps. */
final class SupportPose implements PoseSource {
    private final PoseSource base;
    private final Vec3[] positions=new Vec3[4];
    private final Quaternionf[] rotations=new Quaternionf[4];

    SupportPose(PoseSource base,float delta,Vec3 hip,Quaternionf trunk,Vec3 forward,Vec3 travel,
                int side,double blend,boolean kneel,boolean step) {
        this.base=base;
        double s=size().body;
        for (int sign:new int[]{1,-1}) {
            int leg=sign==1?R_THIGH:L_THIGH;
            double[] t=new double[3];
            Quaternionf shin=new Quaternionf(),thigh=new Quaternionf();
            base.lerpPart(leg,delta,t,thigh);
            Vec3 pelvis=new Vec3(sign*1.9/16,-.75,0).scale(s);
            Vec3 knee=pelvis.add(0,-.375*s,0), foot=knee.add(0,-.375*s,0);
            Vec3 oldKnee=vec(t).add(rotate(thigh,knee));
            base.lerpPart(leg+1,delta,t,shin);
            Vec3 target=vec(t).add(rotate(shin,foot));
            Vec3 root=hip.add(rotate(trunk,new Vec3(pelvis.x,0,0)));
            if (kneel) {
                // Fold the struck leg underneath the hips. Lift the heel as the shin goes horizontal.
                double reach=sign==side?-.25:.34;
                Vec3 plant=root.add(forward.scale(reach*s));
                target=target.lerp(new Vec3(plant.x,target.y+(sign==side?.13*s:0),plant.z),blend);
            } else if (step && sign==side) {
                target=target.add(travel.scale(.22*blend*s)).add(0,.065*s*Math.sin(Math.PI*blend),0);
            }
            double length=.375*s;
            Vec3 axis=target.subtract(root).normalize();
            if (axis.lengthSqr()<.5) axis=new Vec3(0,-1,0);
            double distance=Math.min(2*length,root.distanceTo(target));
            Vec3 bend=oldKnee.subtract(root);
            bend=bend.subtract(axis.scale(bend.dot(axis)));
            Vec3 pole=forward.subtract(axis.scale(axis.dot(forward)));
            bend=bend.normalize().lerp(pole,blend).normalize();
            if (bend.lengthSqr()<.5) bend=pole.normalize();
            Vec3 middle=root.add(axis.scale(distance*.5)).add(bend.scale(Math.sqrt(Math.max(0,length*length-distance*distance*.25))));
            align(leg,thigh,pelvis,root,middle);
            align(leg+1,shin,knee,middle,root.add(axis.scale(distance)));
        }
    }

    static Vec3 ankle(PoseSource pose,float tick,int shin) {
        var q=new Quaternionf();
        var t=new double[3];
        pose.lerpPart(shin,tick,t,q);
        return vec(t).add(rotate(q,new Vec3(shin==R_SHIN?1.9/16:-1.9/16,-1.5,0).scale(pose.size().body)));
    }

    private void align(int part,Quaternionf old,Vec3 joint,Vec3 from,Vec3 to) {
        int i=part-R_THIGH;
        Vector3f axis=new Vector3f(0,-1,0).rotate(old);
        Quaternionf next=new Quaternionf().rotationTo(axis,to.subtract(from).toVector3f()).mul(old);
        rotations[i]=next;
        positions[i]=from.subtract(rotate(next,joint));
    }
    private static Vec3 vec(double[] t) { return new Vec3(t[0],t[1],t[2]); }
    private static Vec3 rotate(Quaternionf q,Vec3 v) { return new Vec3(v.toVector3f().rotate(q)); }
    @Override public BipedSize size() { return base.size(); }
    @Override public void lerpPart(int part,float tick,double[] t,Quaternionf q) {
        if (part<R_THIGH) { base.lerpPart(part,tick,t,q); return; }
        Vec3 p=positions[part-R_THIGH];
        t[0]=p.x; t[1]=p.y; t[2]=p.z;
        q.set(rotations[part-R_THIGH]);
    }
}
