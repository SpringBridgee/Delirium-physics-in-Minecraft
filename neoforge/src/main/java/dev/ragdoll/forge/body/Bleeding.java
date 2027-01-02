package dev.ragdoll.forge.body;

import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.net.Net;

/** Bounded, persistent wounds anchored to the physical part rather than the vanilla hitbox. */
public final class Bleeding {
    public static final String KEY="RagdollBleeding";
    private static final String RESERVE="RagdollBloodReserve", DEATH="RagdollBleedingDeath";
    static final int MAX_SOURCES=96;
    private Bleeding() {}

    /** Cosmetic circulation only; this never changes health or damage. */
    static float circulation(double reserve, long deadTicks) {
        return (float)Math.sqrt(Math.max(0,Math.min(1,reserve)))
                * (deadTicks<0?1f:.65f*Math.max(0,1-deadTicks/600f));
    }

    static void appendSource(ListTag wounds, CompoundTag wound) {
        if(wounds.size()>=MAX_SOURCES) {
            // Preserve stronger, fresher wounds rather than evicting by insertion order.
            int weakest=0;
            for(int i=1;i<wounds.size();i++)
                if(wounds.getCompound(i).getInt("Ticks")<wounds.getCompound(weakest).getInt("Ticks"))weakest=i;
            if(wounds.getCompound(weakest).getInt("Ticks")>=wound.getInt("Ticks"))return;
            wounds.remove(weakest);
        }
        wounds.add(wound);
    }

    /** Add a persistent wound at the already confirmed impact. Initial spray belongs to the hit caller. */
    public static void impact(Entity owner,NmBody body,Wounds.Entry entry,float damage,String kind) {
        impact(owner, body, entry, damage, new CombatHit(kind));
    }

    static void impact(Entity owner, NmBody body, Wounds.Entry entry, float damage, CombatHit hit) {
        if (entry == null) return;
        LimbInjuries.hit(owner, entry.part(), damage, entry.local()[1]);
        try (var marks = new BloodMarks.Batch(owner)) {
            add(marks, body, body.renderState(), entry.part(), entry.world(), hitDuration(damage), false, hit.kind(), 0, hit.sweep());
        }
    }

    /** Use the cow's pick volumes for both the initial burst and later drops.
     * The standing host owns the marks until they transfer to its corpse. */
    public static void cowImpact(Entity owner, CowPose pose, CowParts.Contact hit, float damage, CombatHit strike) {
        var part = CowParts.part(pose, hit.part());
        var dir = part.rotation().transform(hit.direction().toVector3f());
        Wounds.bleed(owner, HostEnvironment.xyz(hit.point()), new double[]{dir.x, dir.y, dir.z},
                Math.min(1.5, .45 + .12 * damage), strike);
        int ticks = BloodOptions.CONTINUOUS_BLEEDING.get() ? duration(damage) : 0;
        var sweep = strike.sweep().lengthSqr() == 0 ? null : part.rotation().transformInverse(strike.sweep().toVector3f());
        BloodMarks.addSource(owner, hit.part(), HostEnvironment.xyz(hit.local()), 1, false, strike.kind(), ticks, 0,
                sweep == null ? null : new double[]{sweep.x, sweep.y, sweep.z});
    }

    public static void tickCow(Entity owner, CowPose pose, int corpseAge) {
        if (!(owner.level() instanceof ServerLevel level) || !owner.getPersistentData().contains(BloodMarks.KEY)
                || !BloodOptions.CONTINUOUS_BLEEDING.get()) return;
        long now = level.getGameTime();
        if ((now + owner.getId()) % 5 != 0) return;
        var marks = owner.getPersistentData().getList(BloodMarks.KEY, Tag.TAG_COMPOUND);
        float pressure = circulation(1, corpseAge == 0 ? -1 : corpseAge);
        for (int i = marks.size() - 1; i >= 0; i--) {
            var mark = marks.getCompound(i);
            int part = mark.getInt("Part"), total = mark.getInt("BleedFor");
            long age = now - mark.getLong("Born");
            if (part < 0 || part >= CowParts.COUNT || age < 5 || age >= total) continue;
            if (level.random.nextFloat() > pressure * intensity(total - (int) age, total)) continue;
            var local = new net.minecraft.world.phys.Vec3(-mark.getDouble("X"), -mark.getDouble("Y"), mark.getDouble("Z"));
            var at = CowParts.part(pose, part).world(local.scale(1.0 / 16));
            Net.runoffDrop(level, HostEnvironment.xyz(at), 1);
            break;
        }
    }

    static void gunHit(Entity owner, NmBody body, int part, double[] point, float damage) {
        try (var marks = new BloodMarks.Batch(owner)) {
            gunHit(marks, body, body.renderState(), part, point, damage, Double.NaN);
        }
    }

    static void gunHit(BloodMarks.Batch marks, NmBody body, double[] pose, int part, double[] point, float damage, double localY) {
        LimbInjuries.hit(marks.owner, part, damage, localY);
        add(marks, body, pose, part, point, hitDuration(damage), false, "gun", 0, Vec3.ZERO);
    }

    public static void sever(Entity owner, NmBody body, int upper) {
        sever(owner, body, upper, null);
    }

    static void sever(Entity owner, NmBody body, int upper, Wounds.Entry incision) {
        double[] pivot=Skeleton.PIVOT[upper];
        double[] local={-pivot[0]/16*body.size().body,-pivot[1]/16*body.size().body,pivot[2]/16*body.size().body};
        double[] state=body.renderState();
        double[] point=world(state,Skeleton.BODY,local);
        boolean continuous = BloodOptions.CONTINUOUS_BLEEDING.get();
        try (var marks = new BloodMarks.Batch(owner)) {
            add(marks, body, state, Skeleton.BODY, point, continuous ? 900 : 240, true, "blood", 0, Vec3.ZERO);
            // Keep a confirmed cut on the detached segment. Only the trunk needs a new stump wound.
            int lifetime = continuous ? 480 : 120;
            CompoundTag source = null;
            if (incision != null && incision.part() != Skeleton.BODY && (incision.part() & ~1) == upper) {
                var localHit = HostEnvironment.vector(incision.local()).scale(body.size().part(incision.part()));
                source = findIncision(owner, incision.part(), localHit);
            }
            if (source != null) {
                source.putBoolean("Cut", true);
                source.putInt("Ticks", Math.max(source.getInt("Ticks"), lifetime));
                source.putInt("NextDrop", 1);
                if (source.contains("Until")) {
                    source.putInt("Total", source.getInt("Ticks"));
                    source.putLong("Until", owner.level().getGameTime() + source.getInt("Ticks"));
                }
            } else {
                add(marks, body, state, upper, point, lifetime, true, "blood", 0, Vec3.ZERO);
            }
        }
        Wounds.bleed(owner, incision == null ? point : incision.world(), new double[]{0,-1,0}, 1.5);
    }

    static void trauma(BloodMarks.Batch marks, NmBody body, double[] pose, Wounds.Entry contact, float damage,
                       String kind, float radius) {
        add(marks, body, pose, contact.part(), contact.world(), hitDuration(damage), false, kind, radius, Vec3.ZERO);
    }

    private static void add(BloodMarks.Batch marks, NmBody body, double[] state, int part, double[] point,
                            int ticks, boolean cut, String kind, float traumaRadius, Vec3 sweep) {
        if (part < 0 || part >= Skeleton.PARTS) return;
        int o=part*7;
        double[] q={state[o+3],state[o+4],state[o+5],state[o+6]};
        double[] local=M.rot(M.qConj(q),M.sub(point,new double[]{state[o],state[o+1],state[o+2]}));
        double[] tangent = sweep.lengthSqr() == 0 ? null : M.rot(M.qConj(q), HostEnvironment.xyz(sweep));
        addLocal(marks, body, part, local, ticks, cut, kind, traumaRadius, tangent, null);
    }

    // A duel can hit the drawn guard pose before the physical body has followed it.
    // Preserve the ray's bone coordinates instead of projecting the world point a second time.
    static void blade(Entity owner,NmBody body,int part,double[] local,float damage,Vec3 incision) {
        boolean puncture=incision.lengthSqr()==0;
        try (var marks = new BloodMarks.Batch(owner)) {
            addLocal(marks, body, part, M.mul(local, body.size().part(part)), hitDuration(damage), false,
                    puncture ? "stab" : "slash", puncture ? 1.1f : 1.65f, null, incision);
        }
    }

    /** Reopen the existing incision when the blade clears it, without making another wound. */
    static void withdraw(Entity owner,BladeHit hit,Vec3 point,Vec3 direction) {
        if (ImpactMaterial.of(owner).isBone()) return;
        var w=findIncision(owner,hit.part(),hit.local());
        if (w==null) return;
        w.putInt("NextDrop",1);
        w.putInt("Reopened",8);
        Wounds.bleed(owner,HostEnvironment.xyz(point),HostEnvironment.xyz(direction),.25+.35*hit.resistance());
    }

    private static CompoundTag findIncision(Entity owner,int part,Vec3 local) {
        var wounds=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        for (int i=wounds.size()-1;i>=0;i--) {
            var w=wounds.getCompound(i);
            if (w.getInt("Part")==part && !w.getBoolean("Cut")
                    && local.distanceToSqr(w.getDouble("X"),w.getDouble("Y"),w.getDouble("Z"))<1e-8) return w;
        }
        return null;
    }

    private static void addLocal(BloodMarks.Batch marks, NmBody body, int part, double[] local, int ticks, boolean cut,
                                 String kind, float traumaRadius, double[] tangent, Vec3 incision) {
        Entity owner = marks.owner;
        if (!Double.isFinite(local[0] + local[1] + local[2])) return;
        if (ImpactMaterial.of(owner).isBone()) {
            marks.add(part,local,body.size().part(part),cut,kind,0,traumaRadius);
            return;
        }
        boolean continuous = BloodOptions.CONTINUOUS_BLEEDING.get();
        ListTag wounds=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        CompoundTag wound=new CompoundTag();
        wound.putInt("Part",part);wound.putInt("Ticks",ticks);wound.putBoolean("Cut",cut);
        wound.putDouble("X",local[0]);wound.putDouble("Y",local[1]);wound.putDouble("Z",local[2]);
        appendSource(wounds,wound);owner.getPersistentData().put(KEY,wounds);
        if(!owner.getPersistentData().contains(RESERVE))owner.getPersistentData().putDouble(RESERVE,1);
        long seed = marks.add(part, local, body.size().part(part), cut, kind, continuous ? ticks : 0,
                traumaRadius, tangent, incision);
        if (!continuous) return;
        wound.putInt("Total", ticks);
        wound.putLong("Until", owner.level().getGameTime() + ticks);
        wound.putInt("NextDrop", incision==null ? 8 : 3);
        wound.putLong("Source",seed);
        double scale=16/body.size().part(part);
        wound.put("Flow",BloodRunoff.start(part,new double[]{-local[0]*scale,-local[1]*scale,local[2]*scale}).save());
    }

    static double[] world(double[] pose,int part,double[] local) {
        int o=part*7;
        return M.add(new double[]{pose[o],pose[o+1],pose[o+2]},M.rot(new double[]{pose[o+3],pose[o+4],pose[o+5],pose[o+6]},local));
    }

    public static int duration(float damage) {
        return 200+(int)(Math.max(0,Math.min(20,Float.isNaN(damage)?0:damage))*20);
    }
    private static int hitDuration(float damage) {
        return BloodOptions.CONTINUOUS_BLEEDING.get() ? duration(damage) : 40 + (int) (Math.max(0, Math.min(15, damage)) * 8);
    }
    public static float intensity(int left,int total) {
        return (float)Math.pow(Math.max(0,Math.min(1,left/(double)Math.max(1,total))),.7);
    }
    public static int interval(int left,int total) {
        float flow=intensity(left,total);return 3+Math.round((1-flow)*(1-flow)*17);
    }
    public static void tick(Entity owner,NmBody body) {
        if (!(owner.level() instanceof ServerLevel level) || !owner.getPersistentData().contains(KEY)) return;
        tick(owner, level, body.size(), body.severedMask(), () -> owner instanceof net.minecraft.world.entity.Mob mob
                ? BladeContact.reactingPose(mob,body.renderState()) : body.renderState());
    }

    static void tickAnimated(net.minecraft.world.entity.Mob mob) {
        if (!(mob.level() instanceof ServerLevel level) || !mob.getPersistentData().contains(KEY)) return;
        tick(mob, level, HostTypes.size(mob), 0, () -> BodyManager.bloodPose(mob));
    }

    private static void tick(Entity owner, ServerLevel level, BipedSize size, int severed,
                             java.util.function.Supplier<double[]> sample) {
        var data=owner.getPersistentData();ListTag wounds=data.getList(KEY,Tag.TAG_COMPOUND);
        if (ImpactMaterial.of(owner).isBone()) {
            // A world upgraded from the blood-only version can contain active skeleton wounds.
            data.remove(KEY);
            data.remove("RagdollBloodDirty");
            return;
        }
        double[] pose=null;int drops=0,stains=0;
        long now=level.getGameTime();
        boolean continuous = BloodOptions.CONTINUOUS_BLEEDING.get();
        boolean dead=owner instanceof dev.ragdoll.forge.entity.RagdollEntity
                || owner instanceof net.minecraft.world.entity.LivingEntity living && !living.isAlive();
        if(dead && !data.contains(DEATH))data.putLong(DEATH,now);
        double reserve=data.contains(RESERVE)?data.getDouble(RESERVE):1;
        float pressure=circulation(reserve,dead?Math.max(0,now-data.getLong(DEATH)):-1);
        double loss=0;
        // Rotate service order so old wounds get the same limited rendering budget as new ones.
        var active=new java.util.ArrayList<CompoundTag>();
        for(int i=0;i<wounds.size();i++)active.add(wounds.getCompound(i));
        java.util.Collections.rotate(active,(int)(now%Math.max(1,active.size())));
        for(int i=0;i<active.size();i++) {
            var w=active.get(i);int part=w.getInt("Part");
            boolean runoff = w.contains("Until");
            int left = w.getInt("Ticks") - 1;
            if (runoff) left = continuous ? (int) Math.max(0, Math.min(left, w.getLong("Until") - now)) : 0;
            if(pressure<=.01f || left<=0 || part<0 || part>=Skeleton.PARTS){wounds.remove(w);continue;}
            w.putInt("Ticks",left);
            float flow=intensity(left,w.contains("Total")?w.getInt("Total"):200)*pressure*(w.getBoolean("Cut")?1.5f:part<=1?1.15f:.8f);
            int reopened=w.getInt("Reopened");
            if (reopened>0) {
                flow*=1+.09f*reopened;
                w.putInt("Reopened",reopened-1);
            }
            loss+=flow*.00012;
            if (!runoff) {
                if ((owner.tickCount + part) % Math.max(6,(int)(6/Math.max(.05f,flow))) != 0 || drops>=4) continue;
                drops++;
                if (pose == null) pose = sample.get();
                double[] at = world(pose, part, new double[]{w.getDouble("X"), w.getDouble("Y"), w.getDouble("Z")});
                Net.blood(level, at, new double[]{0, -.025, 0}, w.getBoolean("Cut") ? 2 : 1);
                continue;
            }
            int phase=(int)Math.floorMod(w.getLong("Source"),4);
            if((owner.tickCount+phase)%4!=0 && w.getInt("NextDrop")>1){w.putInt("NextDrop",w.getInt("NextDrop")-1);continue;}
            if(pose==null)pose=sample.get();
            var tip=BloodRunoff.load(w.getCompound("Flow"));
            if(tip==null) {
                double scale=16/size.part(part);
                double[] local={w.getDouble("X"),w.getDouble("Y"),w.getDouble("Z")};
                if(!Double.isFinite(local[0]+local[1]+local[2])){wounds.remove(w);continue;}
                tip=BloodRunoff.start(part,new double[]{-local[0]*scale,-local[1]*scale,local[2]*scale});
            }
            if((owner.tickCount+phase)%4==0 && stains<4 && w.getInt("Steps")<BloodRunoff.MAX_STEPS) {
                var next=BloodRunoff.next(tip,pose,size,severed);
                if (next != null) {
                    double distance = w.getDouble("Distance") + M.len(M.sub(
                            BloodRunoff.world(next, pose, size, 0), BloodRunoff.world(tip, pose, size, 0)));
                    if (distance <= 1) {
                        tip = next;
                        w.putDouble("Distance", distance);
                        w.putInt("Steps", w.getInt("Steps") + 1);
                    } else w.putInt("Steps", BloodRunoff.MAX_STEPS);
                }
                if(BloodMarks.runoff(owner,tip,w.getLong("Source"),w.getLong("Until"),flow))
                    data.putBoolean("RagdollBloodDirty",true);
                stains++;
            }
            w.put("Flow",tip.save());
            int nextDrop=w.getInt("NextDrop")-1;w.putInt("NextDrop",nextDrop);
            if(nextDrop>0 || drops>=4)continue;
            // Blood pools/soaks on upward-facing clothing; never drip through the torso.
            if(BloodRunoff.normal(tip,pose)[1]>-.15) {w.putInt("NextDrop",4);continue;}
            boolean armor=BloodMarks.equipment(owner,BloodMarks.slot(tip.part())).getItem() instanceof net.minecraft.world.item.ArmorItem;
            double pad=armor?1.12:tip.part()==0?.62:.37;
            var at=BloodRunoff.world(tip,pose,size,pad);
            if(!Double.isFinite(at[0]+at[1]+at[2])){wounds.remove(w);continue;}
            Net.runoffDrop(level, at, flow > .22 ? 2 : 1);
            w.putInt("NextDrop",Math.min(100,Math.round(interval(left,w.getInt("Total"))/Math.max(.15f,pressure))));drops++;
        }
        data.putDouble(RESERVE,Math.max(0,reserve-loss));
        if(data.getBoolean("RagdollBloodDirty") && (owner.tickCount%20==0 || wounds.isEmpty())) {
            BloodMarks.send(owner);data.remove("RagdollBloodDirty");
        }
        if (wounds.isEmpty()) {
            data.remove(KEY);
        }
    }

    public static void transfer(Entity from,Entity to) {
        BloodMarks.transfer(from,to);
        if(from.getPersistentData().contains(RESERVE))to.getPersistentData().putDouble(RESERVE,from.getPersistentData().getDouble(RESERVE));
        to.getPersistentData().putLong(DEATH,from.getPersistentData().contains(DEATH)
                ?from.getPersistentData().getLong(DEATH):to.level().getGameTime());
        if(from.getPersistentData().contains(KEY)) {
            if (!ImpactMaterial.of(to).isBone()) {
                to.getPersistentData().put(KEY,from.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());
            }
            from.getPersistentData().remove(KEY);
        }
    }
}
