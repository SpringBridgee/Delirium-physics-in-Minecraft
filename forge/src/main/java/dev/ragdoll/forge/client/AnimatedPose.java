package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.nm.McRig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import java.util.Map;
import java.util.WeakHashMap;

/** Native-free base pose and a short visual transition between animation and physics. */
public final class AnimatedPose {
    private static final Map<LivingEntity, Transition> STATES = new WeakHashMap<>();
    private static final class Transition {
        boolean physical;
        float start;
        double[] from, last;
    }
    private AnimatedPose() {}
    public static void clear() { STATES.clear(); }
    public static void remove(LivingEntity entity) { STATES.remove(entity); }

    public static PoseSource base(LivingEntity entity, float delta) {
        double[] origin={Math.floor(entity.getX()),Math.floor(entity.getY()),Math.floor(entity.getZ())};
        var size=HostTypes.size(entity);
        double[] state=McRig.renderState(dev.ragdoll.forge.body.AnimationFrames.sample(entity,origin,delta),origin,size);
        return source(state,size);
    }

    static PoseSource source(double[] state,dev.ragdoll.physics.BipedSize size) {
        return PoseSource.sized((part,delta,p,q)->{
            int o=part*7;
            p[0]=state[o];p[1]=state[o+1];p[2]=state[o+2];
            q.set((float)state[o+3],(float)state[o+4],(float)state[o+5],(float)state[o+6]);
        },size);
    }

    public static PoseSource transition(LivingEntity entity,PoseSource target,boolean physical,float delta) {
        // The incoming physics pose is also the authoritative hit geometry. A visual-only
        // blend here would draw limbs outside it for several ticks after every impact.
        if (physical) { STATES.remove(entity); return target; }
        if(ClientBodies.severed(entity.getId())!=0) {STATES.remove(entity);return target;}
        float now=entity.tickCount+delta;
        Transition s=STATES.get(entity);
        if(s==null) {s=new Transition();s.physical=physical;s.start=now-10;STATES.put(entity,s);}
        if(s.physical!=physical) {s.from=s.last;s.start=now;s.physical=physical;}
        double[] values=new double[70],p=new double[3];Quaternionf q=new Quaternionf();
        float blend=Mth.clamp((now-s.start)/(physical?3:6),0,1);
        blend=blend*blend*(3-2*blend);
        for(int part=0;part<10;part++) {
            target.lerpPart(part,delta,p,q);int o=part*7;
            boolean mix=s.from!=null && blend<1;
            // Teleports must never drag the old pose through the world.
            if(mix && Math.abs(p[0]-s.from[o])+Math.abs(p[1]-s.from[o+1])+Math.abs(p[2]-s.from[o+2])>3) mix=false;
            for(int a=0;a<3;a++) values[o+a]=mix?Mth.lerp(blend,s.from[o+a],p[a]):p[a];
            if(mix) q.set(new Quaternionf((float)s.from[o+3],(float)s.from[o+4],(float)s.from[o+5],(float)s.from[o+6]).slerp(q,blend));
            values[o+3]=q.x;values[o+4]=q.y;values[o+5]=q.z;values[o+6]=q.w;
        }
        s.last=values;
        if(blend>=1)s.from=null;
        return source(values,target.size());
    }
}
