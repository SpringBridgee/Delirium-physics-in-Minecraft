package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.body.BladeMotion;
import dev.ragdoll.forge.body.BladeHit;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.DuelPose;
import dev.ragdoll.forge.body.DuelWeapon;
import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Render the same fixed-length weapon and joint chain sampled on the server. */
public final class BladePose implements PoseSource {
    private record Action(Net.Blade current, Net.Blade previous, Net.Impact impact) {}
    private record Stop(Net.Blade previous,long tick) {}
    private record Interrupted(PoseSource pose,Vec3 direction,float length,float weight) implements PoseSource {
        @Override public BipedSize size() { return pose.size(); }
        @Override public void lerpPart(int bone,float delta,double[] t,Quaternionf q) {
            pose.lerpPart(bone,delta,t,q);
        }
    }
    private static final WeakHashMap<LivingEntity,Stop> stopped=new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity,Net.Impact> reactions=new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity, Action> actions = new WeakHashMap<>();
    private static WeakReference<Level> world = new WeakReference<>(null);
    private static boolean enabled;
    private final PoseSource base;
    private final DuelPose pose;
    private final BladeMotion motion;
    private final double age;

    BladePose(PoseSource base, DuelPose pose, BladeMotion motion, double age) {
        this.motion = motion;
        this.age = age;
        this.base=base;
        this.pose=pose;
    }

    private static boolean acceptActions(Level level) {
        boolean configured = AnimationOptions.meleeContact();
        if (world.get() != level || (enabled && !configured)) {
            actions.clear();
            stopped.clear();
            reactions.clear();
            world = new WeakReference<>(level);
        }
        enabled = configured;
        // A remote server can send a motion before its configuration reaches us.
        // Only server packets create actions. The integrated server shares our live setting.
        return configured || Minecraft.getInstance().getSingleplayerServer() == null;
    }

    public static void receive(Net.Blade msg) {
        var level=Minecraft.getInstance().level;
        if (level==null || !(level.getEntity(msg.attacker()) instanceof LivingEntity a)) return;
        boolean accept = acceptActions(level);
        if (msg.path().move()==BladeMotion.STOP) {
            var old=actions.remove(a);
            reactions.remove(a);
            stopped.remove(a);
            // An impact following this stop in the same tick may need the last pose.
            if (accept && old!=null) stopped.put(a,new Stop(old.current,msg.start()));
        } else if (accept) {
            stopped.remove(a);
            var old=actions.get(a);
            actions.put(a,new Action(msg,old==null ? null : old.current,null));
        }
    }

    public static void receive(Net.Impact msg) {
        var level=Minecraft.getInstance().level;
        if (level==null || !(level.getEntity(msg.victim()) instanceof LivingEntity victim)) return;
        if (!acceptActions(level)) return;
        reactions.put(victim,msg);
        if (msg.hit().phase()<0 || !(level.getEntity(msg.attacker()) instanceof LivingEntity a)) return;
        var action=actions.get(a);
        if (action!=null && msg.tick()-action.current.start()==Math.ceil(msg.hit().phase()))
            actions.put(a,new Action(action.current,action.previous,msg));
    }

    private static PoseSource recoil(LivingEntity a,PoseSource base,float delta) {
        var impact=reactions.get(a);
        if (impact==null) {
            var old = stopped.get(a);
            if (old != null && a.level().getGameTime() - old.tick >= 3) stopped.remove(a);
            return base;
        }
        double age=a.level().getGameTime()-impact.tick()+delta;
        if (age>=impact.hit().duration() || !a.isAlive() || ClientBodies.severed(a.getId())!=0) {
            reactions.remove(a);
            stopped.remove(a);
            return base;
        }
        // Damage cancels the victim's action before the impact packet arrives.
        // Reconstruct that sub-tick from the old path instead of snapping to idle.
        Stop stop=stopped.get(a);
        if (stop!=null && stop.tick==impact.tick() && age>=0 && age<3) {
            var old=stop.previous;
            var hit=impact.hit();
            double remainder=hit.phase()<0?0:Math.ceil(hit.phase())-hit.phase();
            double time=stop.tick-old.start()-remainder;
            Vec3 feet=a.getPosition(delta);
            var frame=old.path().sample(feet,base.size(),time);
            var held=new DuelPose(old.path(),frame,base.size(),feet);
            var blended=BladeHit.handoff(held,base,age,frame.weight());
            var reacted=hit.react(blended,delta,age);
            int arm=old.path().left()?dev.ragdoll.physics.Skeleton.L_LARM:dev.ragdoll.physics.Skeleton.R_LARM;
            Quaternionf before=new Quaternionf(), after=new Quaternionf();
            held.lerpPart(arm,delta,new double[3],before);
            reacted.lerpPart(arm,delta,new double[3],after);
            Vector3f direction=frame.blade().tip().subtract(frame.blade().hand()).toVector3f().normalize();
            direction.rotate(before.conjugate());
            float blend=(float)Math.min(1,age/3);
            var rotation=new Quaternionf().rotationTo(new Vector3f(0,0,-1),direction);
            float release = blend * blend * (3 - 2 * blend);
            rotation.slerp(new Quaternionf(), release);
            float weight = dev.ragdoll.forge.CompatOptions.smoothTransitions() ? 1 - release : 1;
            return new Interrupted(reacted, new Vec3(new Vector3f(0,0,-1).rotate(rotation).rotate(after)),
                    old.path().length(), weight);
        }
        return impact.hit().react(base,delta,age);
    }

    private static DuelPose.Frame sample(LivingEntity a,Action action,Vec3 feet,BipedSize size,double age,float delta) {
        var path=action.current.path();
        var impact=action.impact;
        if (impact!=null && age-impact.hit().phase()<impact.hit().release(path.move())
                && a.level().getEntity(impact.victim()) instanceof LivingEntity victim
                && victim.isAlive() && reactions.get(victim)==impact && ClientBodies.severed(victim.getId())==0
                && a.distanceToSqr(victim)<9 && a.hasLineOfSight(victim)) {
            var tracked=ClientBodies.get(victim.getId());
            PoseSource target=tracked==null ? AnimatedPose.base(victim,delta)
                    : PoseSource.sized(tracked,HostTypes.size(victim));
            var pose=recoil(victim,target,delta);
            return path.embedded(feet,size,age,impact.hit(),impact.hit().anchor(pose,delta));
        }
        return path.sample(feet,size,age);
    }

    public static PoseSource apply(LivingEntity a, PoseSource base, float delta) {
        if (actions.isEmpty() && reactions.isEmpty() && stopped.isEmpty()) return base;
        if (!acceptActions(a.level())) return base;
        base=recoil(a,base,delta);
        var action=actions.get(a);
        if (action==null) return base;
        var msg=action.current;
        var path=msg.path();
        double age=a.level().getGameTime()-msg.start()+delta;
        if (age>=path.move().total || !a.isAlive() || ClientBodies.severed(a.getId())!=0
                || DuelWeapon.of(a.getMainHandItem().getItem()) == DuelWeapon.NONE) {
            actions.remove(a);
            return base;
        }
        if (age<0) return base;
        Vec3 feet=a.getPosition(delta);
        // On a bind, carry the previous contact pose into recoil instead of flashing through idle.
        var old=action.previous;
        if (old!=null && age<2 && msg.start()-old.start()<old.path().move().total) {
            var held=old.path().sample(feet,base.size(),msg.start()-old.start());
            base=new DuelPose(old.path(),held,base.size(),feet);
        }
        var frame=sample(a,action,feet,base.size(),age,delta);
        return new BladePose(base, new DuelPose(path, frame, base.size(), feet), path.move(), age);
    }

    @Override public BipedSize size() { return base.size(); }

    @Override public void lerpPart(int part,float delta,double[] t,Quaternionf q) {
        pose.lerpPart(part,delta,t,q);
        double mix=1-pose.frame.weight();
        if (mix<=0) return;
        double[] old=new double[3];
        Quaternionf rotation=new Quaternionf();
        base.lerpPart(part,delta,old,rotation);
        for (int i=0;i<3;i++) t[i]+=(old[i]-t[i])*mix;
        q.slerp(rotation,(float)mix);
    }

    PoseSource base() { return base; }
    BladeMotion motion() { return motion; }
    boolean committed() { return age >= motion.windup && age <= motion.end; }
    float weaponWeight() { return base instanceof DuelPose ? 1 : (float) pose.frame.weight(); }

    void edge(Vector3f out) {
        var blade = pose.frame.blade();
        out.set((float) (blade.tip().x - blade.hand().x), (float) (blade.tip().y - blade.hand().y),
                (float) (blade.tip().z - blade.hand().z));
        if (base instanceof DuelPose held && pose.frame.weight() < 1) {
            var old = held.frame.blade();
            float length = out.length();
            out.lerp(old.tip().subtract(old.hand()).toVector3f(), 1 - (float) pose.frame.weight());
            if (out.lengthSquared() > 1e-8f) out.normalize(length);
        }
    }

    static float weaponMix(PoseSource source) {
        if (source instanceof Interrupted stopped) return stopped.weight;
        if (source instanceof CombatTransition transition) return transition.bladeWeight();
        return 1;
    }

    static boolean controlsWeapon(PoseSource source) {
        return source instanceof BladePose || source instanceof Interrupted
                || source instanceof CombatTransition transition && transition.bladeWeight() > 0;
    }

    static boolean place(PoseSource source, PoseStack matrices, Vector3f grip, net.minecraft.world.item.Item item) {
        DuelWeapon weapon = DuelWeapon.of(item);
        if (weapon == DuelWeapon.NONE) return false;
        if (source instanceof Interrupted stopped) {
            placeWeapon(matrices,grip,stopped.direction,stopped.length,weapon);
            return true;
        }
        if (source instanceof CombatTransition transition) {
            var direction = transition.edge();
            float length = direction.length();
            if (!(length > 0)) return false;
            placeWeapon(matrices, grip, new Vec3(direction), length, weapon);
            return true;
        }
        if (!(source instanceof BladePose duel)) return false;
        var blade=duel.pose.frame.blade();
        Vec3 dir=blade.tip().subtract(blade.hand());
        float length=(float)dir.length();
        if (duel.base instanceof DuelPose held && duel.pose.frame.weight()<1) {
            Vec3 old=held.frame.blade().tip().subtract(held.frame.blade().hand());
            dir=old.lerp(dir,duel.pose.frame.weight());
        }
        placeWeapon(matrices,grip,dir,length,weapon);
        return true;
    }

    static void placeWeapon(PoseStack matrices,Vector3f grip,Vec3 dir,float length,DuelWeapon weapon) {
        matrices.translate(grip.x,grip.y,grip.z);
        // Face the broad side of the sprite across the swing plane, even for vertical cuts.
        float yaw=(float)Math.atan2(-dir.x,-dir.z);
        float pitch=(float)Math.atan2(dir.y,dir.horizontalDistance());
        matrices.mulPose(new Quaternionf().rotationY(yaw).rotateX(pitch).rotateY((float)Math.PI/2));
        if (weapon==DuelWeapon.TRIDENT) {
            // The built-in trident model runs along Y, with its center tine at -4 px.
            // Undo ItemRenderer's half-block offset and grip it at +19 px.
            matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/2));
            float scale=length*16/23;
            matrices.scale(scale,scale,scale);
            matrices.translate(.5,.5+19.0/16,.5);
        } else {
            float span=switch (weapon) {
                case PIKE, LANCE, GLAIVE -> .89f;
                case GREAT_AXE -> .81f;
                default -> 1.06f;
            };
            // The axe edge sits above the sprite diagonal. Roll around the haft
            // so the edge, not the poll, leads the descending arc.
            if (weapon==DuelWeapon.AXE || weapon==DuelWeapon.GREAT_AXE)
                matrices.mulPose(new Quaternionf().rotationX((float)Math.PI));
            matrices.translate(length*.32,0,0);
            matrices.mulPose(new Quaternionf().rotateZ(-(float)Math.PI/4));
            float scale=length/span;
            matrices.scale(scale,scale,scale);
        }
    }
}
