package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.CombatMotion;

import dev.ragdoll.entity.PoseSource;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Original distance-driven walk/run/strafe poses; physics remains authoritative. */
public final class RunPose {
   private static final Map<LivingEntity,State> STATES=new WeakHashMap<>();
   private static final class State {
      double x,y,z;float speed,phase,previousPhase,weight,previousWeight;
      float run,previousRun,forward=1,previousForward=1,side,previousSide;
      State(LivingEntity entity) {x=entity.getX();y=entity.getY();z=entity.getZ();}
   }
   private RunPose() {}
   public static void clear() {STATES.clear();}
   public static void remove(LivingEntity entity) {STATES.remove(entity);}
   public static void tick(LivingEntity entity,PoseSource physics) {
      if(ClientBodies.severed(entity.getId())!=0){STATES.remove(entity);return;}

      State s=STATES.computeIfAbsent(entity,State::new);
      double dx=entity.getX()-s.x,dz=entity.getZ()-s.z,dy=entity.getY()-s.y;
      s.x=entity.getX();s.y=entity.getY();s.z=entity.getZ();s.previousPhase=s.phase;s.previousWeight=s.weight;
      s.previousRun=s.run;s.previousForward=s.forward;s.previousSide=s.side;
      double distance=Math.hypot(dx,dz);
      if(!entity.isAlive() || entity.hurtTime>0 || !entity.onGround() || entity.isInWater() || entity.onClimbable() || distance>1 || Math.abs(dy)>.02) {
         s.weight=s.previousWeight=0;s.speed=0;return;
      }
      double[] p=new double[3];Quaternionf q=new Quaternionf();physics.lerpPart(1,1,p,q);
      Vector3f up=new Vector3f(0,1,0).rotate(q),forward=new Vector3f(0,0,-1).rotate(q);
      double alignment=distance>1e-5?(dx*forward.x+dz*forward.z)/(distance*Math.max(1e-5,Math.hypot(forward.x,forward.z))):0;
      s.speed+=(float)Math.max(-.025,Math.min(.025,distance-s.speed));
      float scale=(float)dev.ragdoll.forge.body.HostTypes.size(entity).body;
      float target=up.y>.8?Math.max(0,Math.min(1,(s.speed/scale-.015f)/.045f)):0;
      s.run+=Math.max(-.12f,Math.min(.12f,Math.max(0,Math.min(1,(s.speed/scale-.12f)/.08f))-s.run));
      if(distance>1e-5) {
         float lateral=(float)((dx*(-forward.z)+dz*forward.x)/(distance*Math.max(1e-5,Math.hypot(forward.x,forward.z))));
         s.forward+=(float)(alignment-s.forward)*.3f;
         s.side+=(lateral-s.side)*.3f;
      }
      s.weight+=Math.max(-.2f,Math.min(.15f,target-s.weight));
      // One cycle is two steps. Shorter strides for walking and smaller bodies.
      s.phase+=(float)(Math.min(distance,.35)/scale*(6.5-2.7*s.run));
   }
   public static PoseSource apply(PoseSource physics,LivingEntity entity,float delta) {
      if(ClientBodies.severed(entity.getId())!=0 || ClientBodies.get(entity.getId())!=null)return physics;

      State s=STATES.get(entity);
      if(s==null || !entity.isAlive() || entity.hurtTime>0 || !entity.onGround() || entity.isInWater() || entity.onClimbable()) return physics;
      return attach(physics,s.previousPhase+(s.phase-s.previousPhase)*delta,s.previousWeight+(s.weight-s.previousWeight)*delta,
         s.previousRun+(s.run-s.previousRun)*delta,s.previousForward+(s.forward-s.previousForward)*delta,
         s.previousSide+(s.side-s.previousSide)*delta);
   }
   static PoseSource attach(PoseSource physics,float phase,float weight) {
      return attach(physics,phase,weight,1,1,0);
   }
   static PoseSource attach(PoseSource physics,float phase,float weight,float run,float forward,float side) {
      if(weight<=0) return physics;
      float strength=Math.min(1,weight);
      // Running arms remain underneath the weapon layer: aiming and loading take priority.
      float swing=(float)Math.sin(phase);
      float armSwing=(.22f+.33f*run)*forward,elbow=-.18f-.72f*run;
      CombatMotion.Frame arms=new CombatMotion.Frame(new CombatMotion.Arm(-.08f-.22f*run-armSwing*swing,-.04f,0,elbow),
         new CombatMotion.Arm(-.08f-.22f*run+armSwing*swing,-.04f,0,elbow));
      PoseSource upper=CombatPose.attach(physics,arms,false,strength);
      float scale=(float)physics.size().body;
      return PoseSource.sized((part,delta,p,q)->{
         if(part<6 || part>9) {upper.lerpPart(part,delta,p,q);return;}
         boolean left=part>=8,lower=part==7||part==9;
         double[] originalPosition=new double[3];Quaternionf original=new Quaternionf();
         physics.lerpPart(left?8:6,delta,originalPosition,original);
         double[] ignored=new double[3];Quaternionf chest=new Quaternionf();physics.lerpPart(1,delta,ignored,chest);
         float cycle=phase+(left?(float)Math.PI:0),stride=(float)Math.sin(cycle);
         Quaternionf target=new Quaternionf(chest).rotateX((.4f+.45f*run)*stride*forward)
            .rotateZ((.28f+.12f*run)*stride*side);
         Quaternionf thigh=new Quaternionf(original).slerp(target,strength);
         Vector3f socket=new Vector3f(left?-1.9f/16:1.9f/16,-12f/16,0).mul(scale);
         Vector3f anchorOffset=new Vector3f(socket).rotate(original);
         double ax=originalPosition[0]+anchorOffset.x,ay=originalPosition[1]+anchorOffset.y,az=originalPosition[2]+anchorOffset.z;
         Vector3f pivot=new Vector3f(socket);q.set(thigh);
         if(lower) {
            pivot.y=-18f/16*scale;
            Vector3f knee=new Vector3f(pivot).rotate(thigh),hip=new Vector3f(socket).rotate(thigh);
            ax+=(double)knee.x-hip.x;ay+=(double)knee.y-hip.y;az+=(double)knee.z-hip.z;
            physics.lerpPart(part,delta,ignored,q);
            q.slerp(target.rotateX(-(.06f+.06f*run+(.4f+.6f*run)*Math.max(0,-stride))),strength);
         }
         Vector3f rotated=new Vector3f(pivot).rotate(q);
         p[0]=ax-rotated.x;p[1]=ay-rotated.y;p[2]=az-rotated.z;
      }, physics.size());
   }
}
