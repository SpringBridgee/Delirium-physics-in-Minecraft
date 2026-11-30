package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Speed/distance driven visual running gait; physics remains authoritative. */
public final class RunPose {
   private static final Map<LivingEntity,State> STATES=new WeakHashMap<>();
   private static final class State {
      double x,y,z;float speed,phase,previousPhase,weight,previousWeight;
      State(LivingEntity entity) {x=entity.getX();y=entity.getY();z=entity.getZ();}
   }
   private RunPose() {}
   public static void clear() {STATES.clear();}
   public static void remove(LivingEntity entity) {STATES.remove(entity);}
   public static void tick(LivingEntity entity,PoseSource physics) {
      State s=STATES.computeIfAbsent(entity,State::new);
      double dx=entity.getX()-s.x,dz=entity.getZ()-s.z,dy=entity.getY()-s.y;
      s.x=entity.getX();s.y=entity.getY();s.z=entity.getZ();s.previousPhase=s.phase;s.previousWeight=s.weight;
      double distance=Math.hypot(dx,dz);
      if(!entity.isAlive() || entity.hurtTime>0 || !entity.onGround() || entity.isInWater() || entity.onClimbable() || distance>1 || Math.abs(dy)>.02) {
         s.weight=s.previousWeight=0;s.speed=0;return;
      }
      double[] p=new double[3];Quaternionf q=new Quaternionf();physics.lerpPart(1,1,p,q);
      Vector3f up=new Vector3f(0,1,0).rotate(q),forward=new Vector3f(0,0,-1).rotate(q);
      double alignment=distance>1e-5?(dx*forward.x+dz*forward.z)/(distance*Math.max(1e-5,Math.hypot(forward.x,forward.z))):0;
      s.speed+=(float)Math.max(-.025,Math.min(.025,distance-s.speed));
      float target=up.y>.8 && alignment>.55?Math.max(0,Math.min(1,(s.speed-.12f)/.07f)):0;
      s.weight+=Math.max(-.2f,Math.min(.15f,target-s.weight));
      s.phase+=(float)(Math.min(distance,.35)*3.8);
   }
   public static PoseSource apply(PoseSource physics,LivingEntity entity,float delta) {
      State s=STATES.get(entity);
      if(s==null || !entity.isAlive() || entity.hurtTime>0 || !entity.onGround() || entity.isInWater() || entity.onClimbable()) return physics;
      return attach(physics,s.previousPhase+(s.phase-s.previousPhase)*delta,s.previousWeight+(s.weight-s.previousWeight)*delta);
   }
   static PoseSource attach(PoseSource physics,float phase,float weight) {
      if(weight<=0) return physics;
      float strength=Math.min(1,weight);
      // Running arms remain underneath the weapon layer: aiming and loading take priority.
      float swing=(float)Math.sin(phase);
      CombatMotion.Frame arms=new CombatMotion.Frame(new CombatMotion.Arm(-.3f-.55f*swing,-.08f,0,-.9f),
         new CombatMotion.Arm(-.3f+.55f*swing,-.08f,0,-.9f));
      PoseSource upper=CombatPose.attach(physics,arms,false,strength);
      return (part,delta,p,q)->{
         if(part<6 || part>9) {upper.lerpPart(part,delta,p,q);return;}
         boolean left=part>=8,lower=part==7||part==9;
         double[] originalPosition=new double[3];Quaternionf original=new Quaternionf();
         physics.lerpPart(left?8:6,delta,originalPosition,original);
         double[] ignored=new double[3];Quaternionf chest=new Quaternionf();physics.lerpPart(1,delta,ignored,chest);
         float cycle=phase+(left?(float)Math.PI:0),stride=(float)Math.sin(cycle);
         Quaternionf target=new Quaternionf(chest).rotateX(.85f*stride);
         Quaternionf thigh=new Quaternionf(original).slerp(target,strength);
         Vector3f socket=new Vector3f(left?-1.9f/16:1.9f/16,-12f/16,0);
         Vector3f anchorOffset=new Vector3f(socket).rotate(original);
         double ax=originalPosition[0]+anchorOffset.x,ay=originalPosition[1]+anchorOffset.y,az=originalPosition[2]+anchorOffset.z;
         Vector3f pivot=new Vector3f(socket);q.set(thigh);
         if(lower) {
            pivot.y=-18f/16;
            Vector3f knee=new Vector3f(pivot).rotate(thigh),hip=new Vector3f(socket).rotate(thigh);
            ax+=(double)knee.x-hip.x;ay+=(double)knee.y-hip.y;az+=(double)knee.z-hip.z;
            physics.lerpPart(part,delta,ignored,q);
            q.slerp(target.rotateX(-(.12f+1.0f*Math.max(0,-stride))),strength);
         }
         Vector3f rotated=new Vector3f(pivot).rotate(q);
         p[0]=ax-rotated.x;p[1]=ay-rotated.y;p[2]=az-rotated.z;
      };
   }
}
