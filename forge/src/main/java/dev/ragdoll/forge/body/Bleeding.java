package dev.ragdoll.forge.body;

import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;

/** Bounded, persistent wounds anchored to the physical part rather than the vanilla hitbox. */
public final class Bleeding {
    public static final String KEY="RagdollBleeding";
    private Bleeding() {}

    /** Add a persistent wound at the already confirmed impact. Initial spray belongs to the hit caller. */
    public static void impact(Entity owner,NmBody body,Wounds.Entry entry,float damage,String kind) {
        if(entry!=null)add(owner,body,entry.part(),entry.world(),Math.min(160,40+(int)(damage*8)),false,kind);
    }

    public static void gunHit(Entity owner,NmBody body,Wounds.Entry entry,float damage) {
        if(entry!=null)add(owner,body,entry.part(),entry.world(),Math.min(160,40+(int)(damage*8)),false,"gun");
    }

    public static void sever(Entity owner,NmBody body,int upper) {
        double[] pivot=Skeleton.PIVOT[upper];
        double[] local={-pivot[0]/16*body.size().body,-pivot[1]/16*body.size().body,pivot[2]/16*body.size().body};
        double[] state=body.renderState();
        double[] point=world(state,1,local);
        add(owner,body,1,point,240,true);
        // The detached side follows its own native body after separation.
        add(owner,body,upper,point,120,true);
        if(owner.level() instanceof ServerLevel level) Wounds.bleed(level,point,new double[]{0,-1,0},1.5);
    }

    private static void add(Entity owner,NmBody body,int part,double[] point,int ticks,boolean cut) {
        add(owner,body,part,point,ticks,cut,"blood");
    }
    private static void add(Entity owner,NmBody body,int part,double[] point,int ticks,boolean cut,String kind) {
        double[] state=body.renderState(); int o=part*7;
        double[] q={state[o+3],state[o+4],state[o+5],state[o+6]};
        double[] local=M.rot(M.qConj(q),M.sub(point,new double[]{state[o],state[o+1],state[o+2]}));
        ListTag wounds=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        while(wounds.size()>=12) wounds.remove(0);
        CompoundTag wound=new CompoundTag();
        wound.putInt("Part",part);wound.putInt("Ticks",ticks);wound.putBoolean("Cut",cut);
        wound.putDouble("X",local[0]);wound.putDouble("Y",local[1]);wound.putDouble("Z",local[2]);
        wounds.add(wound);owner.getPersistentData().put(KEY,wounds);
        BloodMarks.add(owner,part,local,body.size().part(part),cut,kind);
    }

    static double[] world(double[] pose,int part,double[] local) {
        int o=part*7;
        return M.add(new double[]{pose[o],pose[o+1],pose[o+2]},M.rot(new double[]{pose[o+3],pose[o+4],pose[o+5],pose[o+6]},local));
    }

    public static void tick(Entity owner,NmBody body) {
        if(!(owner.level() instanceof ServerLevel level) || !owner.getPersistentData().contains(KEY)) return;
        ListTag wounds=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        double[] pose=null;
        for(int i=wounds.size()-1;i>=0;i--) {
            CompoundTag w=wounds.getCompound(i);int left=w.getInt("Ticks")-1,part=w.getInt("Part");
            if(left<=0 || part<0 || part>=10) {wounds.remove(i);continue;}
            w.putInt("Ticks",left);
            if((owner.tickCount+i)%6!=0) continue;
            if(pose==null) pose=body.renderState();
            double[] at=world(pose,part,new double[]{w.getDouble("X"),w.getDouble("Y"),w.getDouble("Z")});
            if(!Double.isFinite(at[0]+at[1]+at[2])) {wounds.remove(i);continue;}
            dev.ragdoll.forge.net.Net.blood(level,at,new double[]{0,-.025,0},w.getBoolean("Cut")?2:1);
        }
        if(wounds.isEmpty()) owner.getPersistentData().remove(KEY);
    }

    public static void transfer(Entity from,Entity to) {
        BloodMarks.transfer(from,to);
        if(from.getPersistentData().contains(KEY)) {
            to.getPersistentData().put(KEY,from.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());
            from.getPersistentData().remove(KEY);
        }
    }
}
