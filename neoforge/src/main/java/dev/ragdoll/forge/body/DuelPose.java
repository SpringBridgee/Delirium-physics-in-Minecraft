package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static dev.ragdoll.forge.body.BladeMotion.*;
import static dev.ragdoll.physics.Skeleton.*;

/** One kinematic rig for the drawn hands, collision segments and the opponent's exposed boxes.
 * The root follows actual travel. Local +X points right and -Z points forward. */
public final class DuelPose implements PoseSource {
    public record Blade(Vec3 hand, Vec3 tip) {
        public Vec3 at(double t) { return hand.lerp(tip,t); }
    }
    public record Path(BladeMotion move, float yaw, float slope, float length, boolean left, boolean support, float loadRatio) {
        public Path(BladeMotion move,float yaw,float slope,float length,boolean left,boolean support) {
            this(move,yaw,slope,length,left,support,1);
        }
        public Path(BladeMotion move,float yaw,float slope,float length,boolean left) {
            this(move,yaw,slope,length,left,move==SPEAR);
        }

        // Solve both grips as one rigid shaft. The rear grip must be inside the main
        // shoulder sphere and the support shoulder sphere translated along the shaft.
        private Blade weapon(Vec3 neck, Quaternionf chest, double scale, Vec3 wrist, Vec3 direction) {
            if (support) {
                int hand=left ? -1 : 1;
                Vec3 main=neck.add(rotate(chest,new Vec3(hand*.3125,-.125,0).scale(scale)));
                Vec3 other=neck.add(rotate(chest,new Vec3(-hand*.3125,-.125,0).scale(scale)))
                        .subtract(direction.scale(length*.17));
                double arm=.65*scale;
                Vec3 candidate=limit(other,wrist,arm);
                if (candidate.distanceToSqr(main)>arm*arm) {
                    Vec3 center=main.lerp(other,.5), axis=other.subtract(main).normalize();
                    Vec3 radial=wrist.subtract(center);
                    radial=radial.subtract(axis.scale(axis.dot(radial)));
                    double radius=Math.sqrt(Math.max(0,arm*arm-center.distanceToSqr(main)));
                    candidate=center.add(radial.normalize().scale(radius));
                }
                wrist=candidate;
            }
            return new Blade(wrist,wrist.add(direction.scale(length)));
        }

        public Vec3 forward() { return new Vec3(-Math.sin(yaw),0,-Math.cos(yaw)); }

        /** Keep a fixed-length edge at the moving wound, then let the arm finish its stroke.
         * The same reach limit as the ordinary swing prevents stretching a disconnected hand. */
        public Frame embedded(Vec3 feet, BipedSize size, double age, BladeHit hit, Vec3 anchor) {
            double elapsed=age-hit.phase(), release=hit.release(move);
            if (elapsed<0 || elapsed>=release || release<=0) return sample(feet,size,age);
            double enter=ease(elapsed/(.48+.37*hit.resistance()));
            double exit=hit.withdrawal(move,elapsed);
            // The hand checks at contact while the hips carry on. The arm
            // catches up progressively and retracts along the embedded shaft.
            Frame held=sample(feet,size,hit.phase()+elapsed*exit);
            Frame drive=sample(feet,size,age);
            float carry=(float)(enter*(1-exit)*.32);
            Vec3 hip=held.hip.lerp(drive.hip,carry);
            var chest=new Quaternionf(held.chest).slerp(drive.chest,carry);
            Vec3 neck=hip.add(rotate(chest,new Vec3(0,.75*size.body,0)));
            Vec3 grip=held.blade.hand();
            Vec3 ray=held.blade.tip().subtract(grip).normalize();
            Vec3 error=anchor.subtract(held.blade.at(hit.fraction()));
            double mix=enter*(1-exit)*(1-ease((error.length()/size.body-.48)/.48));
            if (mix<=0) return held;
            Vec3 shoulder=neck.add(rotate(chest,new Vec3(held.hand*.3125,-.125,0).scale(size.body)));
            double retreat=(move==CHOP?.19:move.pierces()?.13:0)*hit.draw(move,elapsed)*size.body;
            Vec3 goal=limit(grip,grip.add(error).subtract(ray.scale(retreat)),.32*size.body);
            Vec3 hand=limit(shoulder,grip.lerp(goal,mix),.65*size.body);
            Vec3 direction=ray.lerp(anchor.subtract(hand).normalize(),mix).normalize();
            if (direction.lengthSqr()<.5) direction=ray;
            Blade blade=weapon(neck,chest,size.body,hand,direction);
            return new Frame(hip,neck,chest,held.facing,blade,held.step,held.weight,held.hand);
        }

        public Frame sample(Vec3 feet, BipedSize size, double age) {
            double scale = size.body;
            int hand = left ? -1 : 1;
            double weight = ease(age / Math.min(2, Math.max(1,move.windup))) * ease((move.total-age)/3);
            double load = ease(age / Math.max(1,move.windup));
            double across = ease((age-move.windup) / Math.max(1,move.end-move.windup));
            double recover = ease((age-move.end) / Math.max(1,move.total-move.end));
            double drive = ease((age-move.windup+1.5)/(move.end-move.windup+.5)) * (1-recover);
            double wind = load*(1-across);
            double follow = across*(1-recover);
            double side = move == SLASH ? -1 : 1;
            double coil = -.29*(wind-follow);
            double step = drive, lean = .06 + drive*.21 - wind*.1;
            double shift = drive*.105 - wind*.065;
            double lateral = 0;
            double crouch = .058*load*(1-recover)+.025*drive;
            // Weapon aim and wrist path are independent of the torso twist.
            double x = .23, y = 1.19, z = .37, dx = -.28, dy = .58, dz = .8;
            if (move.cuts()) {
                double span = move.end-move.windup;
                double heft=move==CHOP ? (support?1.28:1) : move==SLASH?.68:move==RIPOSTE?.12:.34;
                double turn = ease((age-move.windup+.74+.33*heft)/span);
                double fist = ease((age-move.windup+.24+.22*heft)/span);
                double power = load*(1-recover);
                step = ease((age-move.windup+2.5)/3.5)*(1-recover);
                lateral = hand*.042*(2*turn-1)*power;
                shift = (.13*turn-.015-.045*heft*(1-turn))*power;
                lean = .055+((move==CHOP?.32:.235)*turn-.055)*power;
                crouch = (.038+.04*turn+heft*(.018+.032*turn))*power;
                if (move==SWING || move==RIPOSTE) {
                    // Raise the grip above the brow, then bring the edge down in the
                    // opponent's sagittal plane. The wrist leads the tip into the cut.
                    boolean quick=move==RIPOSTE;
                    double high=quick ? 1.17 : 1.48;
                    double arc=high+.72;
                    double pitch=high-arc*across;
                    double elbow=high-arc*fist;
                    coil=(quick?.23:.32)*(2*turn-1)*power;
                    x=.055+.12*(1-turn);
                    y=1.21+.50*Math.sin(elbow);
                    z=.32+.40*Math.cos(elbow);
                    dx=-.08;
                    dy=Math.sin(pitch)+slope;
                    dz=Math.cos(pitch);
                } else {
                    boolean chop=move==CHOP;
                    double sweep=chop ? 0 : 1.38*side*(1-2*across);
                    double reach=chop ? 0 : 1.38*side*(1-2*fist);
                    double high=chop?1.32:.14, drop=chop?2.14:.18;
                    double pitch=high-drop*across;
                    double elbow=high-drop*fist;
                    coil=side*(chop?.36:.66)*(2*turn-1)*power;
                    // Draw the axe over the shoulder, then bring the haft inside
                    // before contact so opposing chops meet on the center line.
                    x=chop ? .045+.050*(1-turn) : .12+.45*Math.sin(reach);
                    y=1.18+.49*Math.sin(elbow);
                    z=chop ? .26+.40*Math.cos(elbow) : .46+.23*Math.cos(reach);
                    dx=Math.sin(sweep)-.10;
                    dy=Math.sin(pitch)+slope;
                    dz=Math.cos(sweep)*Math.cos(pitch);
                }
            } else if (move==SPEAR) {
                // The rear hand drives from the hip while the lead shoulder guides the point.
                coil=.18*wind-.38*drive;
                shift=.10*drive-.025*wind;
                x=.12+.09*wind-.08*drive;
                y=1.07+.12*drive;
                z=.24-.16*wind+.29*drive;
                dx=-.09-.12*wind;
                dy=slope+.12*wind;
                dz=1;
            } else if (move==THRUST) {
                // Bring both points onto the centre line before extending the elbow.
                x = .055+.075*wind;
                y = 1.17+.09*drive;
                z = .30-.18*wind+.51*drive;
                dx = -.13-.05*wind;
                dy = slope+.2*wind;
                dz = 1;
            } else if (move.guards()) {
                // Protect the brow against chops, stand the blade beside the
                // shoulder for a horizontal sweep, or cross low against a thrust.
                if (move==HIGH_GUARD) {
                    x=.34; y=1.54; z=.30; dx=-.76; dy=.64; dz=.30;
                } else if (move==SIDE_GUARD) {
                    x=.34; y=1; z=.30; dx=-.28; dy=.76; dz=.02;
                } else {
                    x=.34; y=.84; z=.51; dx=-.85; dy=.76; dz=.02;
                }
                coil=.15; lean=.08; shift=.02; step=0; crouch=.06*weight;
            } else if (move==PARRY) {
                // Absorb the bind through the elbow and knees, keeping the feet down.
                double kick = load*(1-ease((age-2)/4))*loadRatio;
                step=0; shift=.025-.062*kick; lean=.09-.105*kick;
                coil=.08-.34*kick; crouch=.035*weight+.067*kick;
                x=.24+.14*kick; y=1.13+.19*kick; z=.48-.16*kick;
                dx=-.38+.67*kick; dy=.52+.21*kick; dz=.74-.21*kick;
            }
            Quaternionf facing = new Quaternionf().rotationY(yaw);
            Quaternionf chest = new Quaternionf(facing).rotateY((float)(hand*coil)).rotateX((float)-lean);
            Vec3 hip = feet.add(rotate(facing, new Vec3(lateral,.70-crouch,-shift).scale(scale)));
            Vec3 neck = hip.add(rotate(chest,new Vec3(0,.75*scale,0)));
            Vec3 shoulder = neck.add(rotate(chest,new Vec3(hand*.3125,-.125,0).scale(scale)));
            Vec3 wrist = feet.add(rotate(facing,new Vec3(hand*x,y+Math.max(-.33,Math.min(.21,slope*.46)),-z).scale(scale)));
            wrist = limit(shoulder,wrist,.65*scale);
            Vec3 direction = rotate(facing,new Vec3(hand*dx,dy,-dz)).normalize();
            Vec3 ready = rotate(facing,new Vec3(-.24*hand,.65,-.72)).normalize();
            double extend = move.attacks() ? load*(1-recover) : weight;
            direction = ready.lerp(direction,extend).normalize();
            wrist = limit(shoulder,feet.add(rotate(facing,new Vec3(hand*.26,1.14,-.33).scale(scale))).lerp(wrist,extend),.65*scale);
            return new Frame(hip,neck,chest,facing,weapon(neck,chest,scale,wrist,direction),step,weight,hand);
        }
    }

    public record Frame(Vec3 hip, Vec3 neck, Quaternionf chest, Quaternionf facing, Blade blade,
                        double step, double weight, int hand) {}

    private final double[] state = new double[7*PARTS];
    private final BipedSize size;
    public final Frame frame;

    public DuelPose(Path path, Frame frame, BipedSize size, Vec3 feet) {
        this.frame=frame;
        this.size=size;
        double s=size.body;
        set(BODY,frame.neck,frame.chest);
        set(HEAD,frame.neck,new Quaternionf(frame.facing).rotateX((float)Math.atan(path.slope)));
        for(int sign : new int[]{1,-1}) {
            boolean main = sign==frame.hand;
            Vec3 shoulder=frame.neck.add(rotate(frame.chest,new Vec3(sign*.3125,-.125,0).scale(s)));
            Vec3 target=main ? frame.blade.hand : path.support ? frame.blade.at(.17)
                    : frame.hip.add(rotate(frame.facing,new Vec3(sign*.27,.43,-.34+.16*frame.step).scale(s)));
            int arm=sign==1 ? R_UARM : L_UARM;
            chain(arm,shoulder,target,rotate(frame.facing,new Vec3(sign*.54,-1,.42)),
                    new Vec3(sign*.375,-.75,-.125).scale(s));
            int leg=sign==1 ? R_THIGH : L_THIGH;
            Vec3 socket=frame.hip.add(rotate(frame.chest,new Vec3(sign*1.9/16,0,0).scale(s)));
            double lift=main ? .048*Math.sin(Math.PI*frame.step) : 0;
            double stance=main ? -.13-.16*frame.step : .14;
            Quaternionf pelvis=path.move.attacks() ? new Quaternionf(frame.facing).slerp(frame.chest,.35f) : frame.facing;
            Vec3 foot=feet.add(rotate(frame.facing,new Vec3(sign*.18,lift,stance).scale(s)));
            chain(leg,socket,foot,rotate(pelvis,new Vec3(sign*.13,0,-1)),
                    new Vec3(sign*1.9/16,-1.5,0).scale(s));
        }
    }

    private Vec3 joint(int part) {
        double[] p=Skeleton.JOINT_CENTER[part];
        return new Vec3(-p[0],-p[1],p[2]).scale(size.body/16);
    }

    // Solve a two-link chain using the cosine rule. Pole selects the elbow/knee side.
    private void chain(int part, Vec3 socket, Vec3 goal, Vec3 pole, Vec3 end) {
        Vec3 root=joint(part), hinge=joint(part+1);
        double a=root.distanceTo(hinge), b=hinge.distanceTo(end);
        Vec3 axis=goal.subtract(socket).normalize();
        double d=Math.max(Math.abs(a-b)+1e-5,Math.min(a+b-1e-5,goal.distanceTo(socket)));
        double along=(d*d+a*a-b*b)/(2*d);
        Vec3 bend=pole.subtract(axis.scale(axis.dot(pole))).normalize();
        Vec3 middle=socket.add(axis.scale(along)).add(bend.scale(Math.sqrt(Math.max(0,a*a-along*along))));
        Vec3 tip=socket.add(axis.scale(d));
        orient(part,socket,root,hinge.subtract(root),middle.subtract(socket));
        orient(part+1,middle,hinge,end.subtract(hinge),tip.subtract(middle));
    }

    private void orient(int part, Vec3 world, Vec3 local, Vec3 from, Vec3 to) {
        Vec3 start=rotate(frame.facing,from);
        Quaternionf q=new Quaternionf().rotationTo((float)start.x,(float)start.y,(float)start.z,
                (float)to.x,(float)to.y,(float)to.z).mul(frame.facing);
        set(part,world.subtract(rotate(q,local)),q);
    }
    private static Vec3 limit(Vec3 a, Vec3 b, double length) {
        Vec3 delta=b.subtract(a);
        return delta.lengthSqr()>length*length ? a.add(delta.normalize().scale(length)) : b;
    }
    private static Vec3 rotate(Quaternionf q, Vec3 v) {
        var p=new Vector3f((float)v.x,(float)v.y,(float)v.z).rotate(q);
        return new Vec3(p.x,p.y,p.z);
    }
    private void set(int part, Vec3 t, Quaternionf q) {
        int i=part*7;
        state[i]=t.x; state[i+1]=t.y; state[i+2]=t.z;
        state[i+3]=q.x; state[i+4]=q.y; state[i+5]=q.z; state[i+6]=q.w;
    }
    double[] state() { return state; }
    @Override public BipedSize size() { return size; }
    @Override public void lerpPart(int part,float delta,double[] t,Quaternionf q) {
        int i=part*7;
        System.arraycopy(state,i,t,0,3);
        q.set((float)state[i+3],(float)state[i+4],(float)state[i+5],(float)state[i+6]);
    }
}
