package dev.ragdoll.forge.body;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.Entity;
import java.util.*;

/** Bounded server cosmetic rays: never create physics agents or accept client hit claims. */
public final class BloodSplashes {
    private static final Map<ServerLevel,long[]> BUDGET=new WeakHashMap<>();
    private BloodSplashes() {}
    public static void burst(ServerLevel level,double[] at,double[] velocity,int count,long seed) {
        if(!dev.ragdoll.forge.BloodOptions.NEARBY_SPLASHES.get() || count<=2)return; // Passive dripping does not scan nearby entities.
        long[] budget=BUDGET.computeIfAbsent(level,l->new long[]{-1,0});
        if(budget[0]!=level.getGameTime()){budget[0]=level.getGameTime();budget[1]=0;}
        if(budget[1]++>=dev.ragdoll.forge.BloodOptions.SPLASH_BUDGET.get())return;
        Vec3 origin=new Vec3(at[0],at[1],at[2]);
        var originBlock=net.minecraft.core.BlockPos.containing(origin);
        for(var box:level.getBlockState(originBlock).getCollisionShape(level,originBlock).toAabbs())
            if(box.move(originBlock).contains(origin))return;
        var candidates=level.getEntities((Entity)null,new AABB(origin,origin).inflate(2.5),e->e.isAlive()
            && (BodyManager.isHost(e)||e instanceof dev.ragdoll.forge.entity.RagdollEntity)
            && !e.getBoundingBox().inflate(.08).contains(origin));
        if(candidates.isEmpty())return;
        candidates.sort(Comparator.comparingDouble(e->e.position().distanceToSqr(origin)));
        Map<Entity,double[]> poses=new LinkedHashMap<>();
        for(Entity entity:candidates.subList(0,Math.min(8,candidates.size()))) {
            var pose=BodyManager.bloodPose(entity);if(pose!=null)poses.put(entity,pose);
        }
        Set<Entity> painted=new HashSet<>();var random=net.minecraft.util.RandomSource.create(seed);
        for(int ray=0;ray<Math.min(8,count);ray++) {
            Vec3 p=origin,v=new Vec3(velocity[0]+(random.nextDouble()-.5)*.12,velocity[1]+random.nextDouble()*.12,velocity[2]+(random.nextDouble()-.5)*.12);
            random.nextFloat();random.nextLong(); // Match visual droplet radius/seed draws.
            for(int step=0;step<12;step++) {
                v=v.add(0,-.025,0).scale(.98);Vec3 end=p.add(v);
                var block=level.clip(new ClipContext(p,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,null));
                double limit=block.getType()==HitResult.Type.MISS?v.length():block.getLocation().distanceTo(p);
                Entity closest=null;Wounds.Entry wound=null;
                for(var candidate:poses.entrySet()) {
                    var hit=Wounds.entry(candidate.getValue(),new double[]{p.x,p.y,p.z},new double[]{v.x,v.y,v.z},limit,size(candidate.getKey()));
                    if(hit!=null) {closest=candidate.getKey();wound=hit;limit=new Vec3(hit.world()[0],hit.world()[1],hit.world()[2]).distanceTo(p);}
                }
                if(closest!=null) {
                    if (painted.add(closest)) {
                        // The ray already returned the point in unscaled model coordinates.
                        BloodMarks.add(closest, wound.part(), wound.local(), 1, false);
                    }
                    break;
                }
                if(block.getType()!=HitResult.Type.MISS)break;
                p=end;
            }
        }
    }
    private static dev.ragdoll.physics.BipedSize size(Entity entity) {
        return entity instanceof dev.ragdoll.forge.entity.RagdollEntity corpse ? corpse.size()
            : entity instanceof net.minecraft.world.entity.LivingEntity living && living.isBaby()
            ? dev.ragdoll.physics.BipedSize.BABY : dev.ragdoll.physics.BipedSize.ADULT;
    }
}
