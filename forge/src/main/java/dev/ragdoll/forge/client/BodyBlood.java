package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.HashMap;
import java.util.Map;

public final class BodyBlood {
    private static final ResourceLocation TEXTURE=new ResourceLocation("activeragdoll","textures/effect/blood.png");
    private static final Map<Integer,ListTag> MARKS=new HashMap<>();
    public static void receive(int id,CompoundTag tag) {
        if(tag==null)return;
        ListTag list=tag.getList("Marks",Tag.TAG_COMPOUND).copy();
        while(list.size()>24)list.remove(list.size()-1);
        MARKS.put(id,list);
    }
    public static void remove(int id) {MARKS.remove(id);}
    public static void clear() {MARKS.clear();}
    public static void draw(PoseSource pose,Entity entity,float delta,PoseStack matrices,MultiBufferSource buffers,int light) {
        if(entity.isInvisible())return;
        ListTag marks=new ListTag();
        var skin=MARKS.get(entity.getId());if(skin!=null && dev.ragdoll.forge.FeatureOptions.BODY_BLOOD.get())marks.addAll(skin);
        if(dev.ragdoll.forge.FeatureOptions.ARMOR_BLOOD.get()) for(var slot:new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.HEAD,net.minecraft.world.entity.EquipmentSlot.CHEST,net.minecraft.world.entity.EquipmentSlot.LEGS,net.minecraft.world.entity.EquipmentSlot.FEET}) {
            var stack=dev.ragdoll.forge.body.BloodMarks.equipment(entity,slot);
            if(stack.getItem() instanceof net.minecraft.world.item.ArmorItem armor && armor.getEquipmentSlot()==slot && stack.hasTag())
                marks.addAll(stack.getTag().getList(dev.ragdoll.forge.body.BloodMarks.KEY,Tag.TAG_COMPOUND));
        }
        if(marks.isEmpty())return;
        boolean skeleton=entity instanceof net.minecraft.world.entity.monster.AbstractSkeleton || entity instanceof dev.ragdoll.forge.entity.RagdollEntity corpse && corpse.skeletonSkin();
        double ex=Mth.lerp(delta,entity.xOld,entity.getX()),ey=Mth.lerp(delta,entity.yOld,entity.getY()),ez=Mth.lerp(delta,entity.zOld,entity.getZ());
        for(int n=0;n<marks.size();n++) {
            CompoundTag mark=marks.getCompound(n);int part=mark.getInt("Part");if(part<0||part>=10)continue;
            String kind=mark.getString("Kind");boolean wound=kind.equals("gun")||kind.equals("arrow")||kind.equals("slash");
            if(wound && !dev.ragdoll.forge.FeatureOptions.WOUNDS.get())continue;
            long woundAge=Math.max(0,entity.level().getGameTime()-mark.getLong("Born"));
            float fade=wound && entity instanceof net.minecraft.world.entity.LivingEntity && entity.isAlive()
                ? Mth.clamp((dev.ragdoll.forge.body.BloodMarks.WOUND_LIFETIME-woundAge)/400f,0,1):1;
            if(fade<=0)continue;
            double[] min=Skeleton.BOX_MIN[part].clone(),max=Skeleton.BOX_MAX[part].clone();
            boolean armored=mark.getBoolean("Armor");
            if(skeleton && part>=2 && !armored){min[0]++;max[0]--;min[2]++;max[2]--;}
            double[] point={mark.getDouble("X"),mark.getDouble("Y"),mark.getDouble("Z")};
            if(!Double.isFinite(point[0]+point[1]+point[2]))continue;
            int axis=0,sign=1;double nearest=Double.MAX_VALUE;
            for(int a=0;a<3;a++)for(int side=-1;side<=1;side+=2) {
                double distance=Math.abs(point[a]-(side<0?min[a]:max[a]));
                if(distance<nearest){nearest=distance;axis=a;sign=side;}
            }
            int u=(axis+1)%3,v=(axis+2)%3;
            long age=Math.max(0,entity.level().getGameTime()-mark.getLong("Born"));
            float fresh=Math.max(0,1-age/1200f),radius=Mth.clamp(mark.getFloat("Radius"),.5f,3f)*(1+Math.min(1,age/100f)*.3f);
            boolean piglin=entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || entity instanceof dev.ragdoll.forge.entity.RagdollEntity corpse && corpse.piglinSkin();
            double pad=skeleton?0:part==0?(piglin?.02:.52):.27;
            if(armored)pad=dev.ragdoll.forge.body.BloodMarks.slot(part)==net.minecraft.world.entity.EquipmentSlot.LEGS?.52:1.02;
            point[axis]=(sign<0?min[axis]-pad:max[axis]+pad)+sign*.018;
            double[] pos=new double[3];Quaternionf q=new Quaternionf();pose.lerpPart(part,delta,pos,q);
            Vector3f normal=new Vector3f(axis==0?-sign:0,axis==1?-sign:0,axis==2?sign:0).rotate(q);
            // Deterministic lobes expand existing marks without extra NBT records or packets.
            var random=net.minecraft.util.RandomSource.create(mark.getLong("Seed"));
            for(int patch=0;patch<4;patch++) {
            boolean detail=wound && patch==3;
            var vc=buffers.getBuffer(RenderType.entityTranslucent(detail?new ResourceLocation("activeragdoll","textures/effect/wound_"+kind+".png"):TEXTURE));
            float patchRadius=radius*(detail?1:patch==0?1.75f:.65f);
            double centerU=point[u]+(patch==1||patch==2?(random.nextDouble()-.5)*radius*2.4:0);
            double centerV=point[v]+(patch==1||patch==2?(random.nextDouble()-.35)*radius*2.8:0);
            for(int corner=0;corner<4;corner++) {
                double[] p=point.clone();p[axis]+=sign*patch*.006;
                p[u]=Mth.clamp(centerU+(corner==0||corner==3?-patchRadius:patchRadius),min[u],max[u]);
                p[v]=Mth.clamp(centerV+(corner<2?-patchRadius:patchRadius),min[v],max[v]);
                double[] world;
                if(part>=2) {
                    PoseSource sample=PoseSource.sized((index,ignored,t,r)->pose.lerpPart(index,delta,t,r),pose.size());
                    world=LimbMesh.skinPoint(sample,(part-2)/2,p[0],p[1],p[2]);
                } else {
                    float scale=(float)pose.size().part(part)/16;
                    Vector3f offset=new Vector3f((float)-p[0],(float)-p[1],(float)p[2]).mul(scale).rotate(q);
                    world=new double[]{pos[0]+offset.x,pos[1]+offset.y,pos[2]+offset.z};
                }
                vc.vertex(matrices.last().pose(),(float)(world[0]-ex),(float)(world[1]-ey),(float)(world[2]-ez))
                  .color(detail?1:.28f+.3f*fresh,detail?1:.008f,detail?1:.015f,(detail?.98f:patch==0?.82f:.9f)*fade).uv(corner==0||corner==3?0:1,corner<2?0:1)
                  .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(matrices.last().normal(),normal.x,normal.y,normal.z).endVertex();
            }
            }
        }
    }
}
