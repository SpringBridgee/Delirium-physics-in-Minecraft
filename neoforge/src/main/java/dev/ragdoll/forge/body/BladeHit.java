package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.ragdoll.forge.body.BladeMotion.ease;
import static dev.ragdoll.physics.Skeleton.*;

/** Contact in scaled bone space, shared by the weapon and the struck character. */
public record BladeHit(int part, Vec3 local, Vec3 inset, Vec3 force, float phase, float fraction,
                       BladeMotion motion, float strain) {
    public BladeHit(int part,Vec3 local,Vec3 inset,Vec3 force,float phase,float fraction) {
        this(part,local,inset,force,phase,fraction,BladeMotion.SWING,0);
    }

    public static final int REACTION_TICKS=9;
    public boolean kneels() { return strain>=1.1f; }
    public boolean steps() { return strain>=.68f; }
    public int duration() { return kneels()?19:steps()?13:REACTION_TICKS; }
    int interruptTicks() { return kneels()?14:steps()?7:force.length()>.75?4:2; }

    double resistance() {
        double depth=Math.min(1,inset.length()/(motion==BladeMotion.CHOP?.11:.16));
        return Math.min(1,.20+.48*depth+.25*force.length());
    }

    // Release ramps up after the edge checks. A shallow graze never pins like a deep chop.
    double withdrawal(BladeMotion move,double elapsed) {
        double hold=(move==BladeMotion.CHOP?.63:move.pierces()?.5:.38)*resistance();
        double end=release(move);
        double start=Math.min(end*.75,Math.max(1.5,end*hold));
        return ease((elapsed-start)/Math.max(.01,end-start));
    }

    double draw(BladeMotion move,double elapsed) {
        double exit=withdrawal(move,elapsed);
        return 4*exit*(1-exit)*resistance();
    }

    // A sweep often first touches a corner. Limit the edge's travel to the interior of this box.
    static Vec3 cutInset(int part, Vec3 local, double scale, Vec3 edge, double depth) {
        double[] delta={edge.x,edge.y,edge.z};
        double[] origin={local.x,local.y,local.z};
        for (int i=0;i<3;i++) {
            double low=LMIN[part][i]*scale, high=LMAX[part][i]*scale;
            double margin=Math.min(depth*.45,(high-low)*.28);
            double p=origin[i]+delta[i]*depth;
            delta[i]=Math.max(low+margin,Math.min(high-margin,p))-origin[i];
        }
        Vec3 into=new Vec3(delta[0],delta[1],delta[2]);
        return into.length()>depth ? into.normalize().scale(depth) : into;
    }

    public Vec3 anchor(PoseSource pose,float delta) {
        double[] t=new double[3];
        Quaternionf q=new Quaternionf();
        pose.lerpPart(part,delta,t,q);
        return new Vec3(t[0],t[1],t[2]).add(rotate(q,local.add(inset)));
    }

    public double release(BladeMotion move) {
        double full=move==BladeMotion.CHOP ? 7.5 : move.pierces() ? 6 : 4.5;
        return Math.max(0,Math.min(move.total-phase-1,full*(.64+.36*resistance())));
    }

    public static PoseSource handoff(PoseSource held,PoseSource live,double age,double weight) {
        float mix=(float)(weight*(1-ease(age/3)));
        if (mix<=0) return live;
        if (mix>=1) return held;
        return new PoseSource() {
            @Override public BipedSize size() { return live.size(); }
            @Override public void lerpPart(int part,float delta,double[] t,Quaternionf q) {
                live.lerpPart(part,delta,t,q);
                double[] origin=new double[3];
                var old=new Quaternionf();
                held.lerpPart(part,delta,origin,old);
                q.slerp(old,mix);
                if (part==BODY) {
                    for (int i=0;i<3;i++) t[i]+=(origin[i]-t[i])*mix;
                    return;
                }
                // Interpolate orientations, then attach the child at its parent's
                // interpolated pivot. Linear blending alone shortens the limb.
                var parent=new Quaternionf();
                lerpPart(PARENT[part],delta,t,parent);
                double[] p=JOINT_CENTER[part];
                Vec3 pivot=new Vec3(-p[0],-p[1],p[2]).scale(size().body/16);
                Vec3 offset=rotate(parent,pivot).subtract(rotate(q,pivot));
                t[0]+=offset.x; t[1]+=offset.y; t[2]+=offset.z;
            }
        };
    }

    double[] applyTo(double[] state,BipedSize size,double age) {
        PoseSource raw=PoseSource.sized((bone,delta,t,q)->{
            int i=bone*7;
            System.arraycopy(state,i,t,0,3);
            q.set((float)state[i+3],(float)state[i+4],(float)state[i+5],(float)state[i+6]);
        },size);
        var posed=react(raw,0,age);
        if (posed==raw) return state;
        double[] result=new double[state.length], t=new double[3];
        var q=new Quaternionf();
        for (int i=0;i<PARTS;i++) {
            posed.lerpPart(i,0,t,q);
            int k=i*7;
            System.arraycopy(t,0,result,k,3);
            result[k+3]=q.x; result[k+4]=q.y; result[k+5]=q.z; result[k+6]=q.w;
        }
        return result;
    }

    /** Deflect about the struck joint first, then let the trunk and support leg take the load. */
    public PoseSource react(PoseSource base,float delta,double age) {
        if (age<0 || age>=duration()) return base;
        double[] t=new double[3];
        Quaternionf q=new Quaternionf();
        base.lerpPart(BODY,delta,t,q);
        double scale=base.size().body;
        Vec3 neck=new Vec3(t[0],t[1],t[2]);
        Vec3 hips=neck.add(rotate(q,new Vec3(0,-.75*scale,0)));
        if (neck.y-hips.y<.42*scale) return base;
        boolean arm=part>=R_UARM && part<=L_LARM;
        boolean leg=part>=R_THIGH;
        int upper=part & ~1;
        Vec3 right=rotate(q,new Vec3(1,0,0)).multiply(1,0,1).normalize();
        Vec3 forward=new Vec3(right.z,0,-right.x);
        Vec3 at=anchor(base,delta);
        Vec3 lever=at.subtract(hips);
        Vec3 torque=lever.cross(force);
        // A centred downward chop compresses the knees and flexes the spine,
        // including the degenerate case where the force passes through the hip.
        double down=Math.max(0,-force.y);
        Vec3 axis=torque.add(right.scale(-.22*down)).normalize();
        double decay=1-ease((age-2)/(duration()-2));
        double pulse=ease((age+.15)/1.65)*decay;
        double pull=motion==BladeMotion.CHOP || motion.pierces() ? draw(motion,age) : 0;
        double power=pulse*Math.min(1.35,force.length());
        double angle=leg?.13:arm?.16:part==HEAD?.21:.28;
        Quaternionf tilt=turn(axis,angle*(power-pull*.35));
        Vec3 pivot=arm ? neck.add(rotate(q,new Vec3(upper==R_UARM?.3125:-.3125,-.125,0).scale(scale))) : neck;
        Vec3 localAxis=at.subtract(pivot).cross(force).normalize();
        if (localAxis.lengthSqr()<.5) localAxis=axis;
        double snap=ease((age+.2)/1.05)*(1-ease((age-1)/6));
        Quaternionf flinch=turn(localAxis,(arm?.55:part==HEAD?.36:.08)*snap*force.length());
        double support=ease(age/(kneels()?5:3))*(1-ease((age-duration()*.48)/(duration()*.52)));
        int side=leg ? (upper==R_THIGH?1:-1) : (lever.dot(right)>=0?1:-1);
        Vec3 travel=force.multiply(1,0,1).normalize();
        double dip=(steps()?.105:leg?.085:0)*support+.045*down*pulse;
        if (steps()) {
            Vec3 r=SupportPose.ankle(base,delta,R_SHIN), l=SupportPose.ankle(base,delta,L_SHIN);
            if (!leg && travel.lengthSqr()>.5) side=r.subtract(l).dot(travel)>=0?1:-1;
            if (kneels()) {
                // Account for an already bent stance. Leave room for half a
                // shin's thickness between the knee centre and the floor.
                double height=(hips.y-Math.min(r.y,l.y))/scale;
                dip=Math.max(0,Math.min(.32,height-.49))*support;
            }
        }
        Vec3 displacement=travel.scale(steps()?.075*support:0).add(0,-dip,0).scale(scale);
        PoseSource lower=dip>1e-6 || steps() || strain>0 ? new SupportPose(base,delta,hips.add(displacement),new Quaternionf(tilt).mul(q),
                forward,travel,side,support,kneels(),steps()) : base;
        return new PoseSource() {
            @Override public BipedSize size() { return base.size(); }
            @Override public void lerpPart(int bone,float tick,double[] pos,Quaternionf rot) {
                if (bone>=R_THIGH) {
                    lower.lerpPart(bone,tick,pos,rot);
                    return;
                }
                base.lerpPart(bone,tick,pos,rot);
                Vec3 origin=new Vec3(pos[0],pos[1],pos[2]);
                if (arm ? (bone & ~1)==upper : bone==HEAD) {
                    origin=pivot.add(rotate(flinch,origin.subtract(pivot)));
                    rot.premul(flinch);
                }
                origin=hips.add(displacement).add(rotate(tilt,origin.subtract(hips)));
                rot.premul(tilt);
                pos[0]=origin.x; pos[1]=origin.y; pos[2]=origin.z;
            }
        };
    }

    private static Quaternionf turn(Vec3 axis,double angle) {
        if (axis.lengthSqr()<.5) return new Quaternionf();
        return new Quaternionf().rotationAxis((float)angle,(float)axis.x,(float)axis.y,(float)axis.z);
    }
    private static Vec3 rotate(Quaternionf q, Vec3 v) {
        var p=new Vector3f((float)v.x,(float)v.y,(float)v.z).rotate(q);
        return new Vec3(p.x,p.y,p.z);
    }
}
