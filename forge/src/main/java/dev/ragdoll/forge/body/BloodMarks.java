package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.Entity;

/** Permanent cosmetic marks are separate from expiring wound timers. */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="activeragdoll")
public final class BloodMarks {
    public static final int WOUND_LIFETIME=2400;
    public static String kind(net.minecraft.world.damagesource.DamageSource source) {
        var direct=source.getDirectEntity();
        if(dev.ragdoll.forge.compat.Tacz.isBullet(direct))return "gun";
        if(direct instanceof net.minecraft.world.entity.projectile.AbstractArrow)return "arrow";
        if(direct instanceof net.minecraft.world.entity.LivingEntity attacker &&
           (attacker.getMainHandItem().getItem() instanceof net.minecraft.world.item.SwordItem || attacker.getMainHandItem().getItem() instanceof net.minecraft.world.item.AxeItem))return "slash";
        return "blood";
    }
    public static final String KEY="RagdollBloodMarks";
    public static final int MAX=48;
    private BloodMarks() {}
    public static void add(Entity owner,int part,double[] local,double scale,boolean cut) {
        add(owner,part,local,scale,cut,"blood");
    }
    public static void add(Entity owner,int part,double[] local,double scale,boolean cut,String kind) {
        if(part<0 || part>=10 || !Double.isFinite(local[0]+local[1]+local[2]))return;
        var marks=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        var mark=new CompoundTag();mark.putInt("Part",part);
        mark.putDouble("X",-local[0]*16/scale);mark.putDouble("Y",-local[1]*16/scale);mark.putDouble("Z",local[2]*16/scale);
        mark.putFloat("Radius",cut?2.1f:1.4f);mark.putLong("Born",owner.level().getGameTime());mark.putLong("Seed",owner.level().random.nextLong());
        if(!kind.equals("blood")){mark.putString("Kind",kind);mark.putFloat("Radius",kind.equals("slash")?2.2f:1.3f);}
        append(marks, mark);owner.getPersistentData().put(KEY,marks);
        stainArmor(owner,mark);
        send(owner);
    }
    public static net.minecraft.world.entity.EquipmentSlot slot(int part) {
        return part==0?net.minecraft.world.entity.EquipmentSlot.HEAD:part<6?net.minecraft.world.entity.EquipmentSlot.CHEST
            :part==7||part==9?net.minecraft.world.entity.EquipmentSlot.FEET:net.minecraft.world.entity.EquipmentSlot.LEGS;
    }
    public static net.minecraft.world.item.ItemStack equipment(Entity owner,net.minecraft.world.entity.EquipmentSlot slot) {
        return owner instanceof net.minecraft.world.entity.LivingEntity living?living.getItemBySlot(slot)
            :owner instanceof dev.ragdoll.forge.entity.RagdollEntity corpse?corpse.equipment(slot):net.minecraft.world.item.ItemStack.EMPTY;
    }
    private static void stainArmor(Entity owner,CompoundTag mark) {
        var slot=slot(mark.getInt("Part"));
        var stack=equipment(owner,slot);
        if(!(stack.getItem() instanceof net.minecraft.world.item.ArmorItem armor) || armor.getEquipmentSlot()!=slot)return;
        var copy=stack.copy();var list=copy.getOrCreateTag().getList(KEY,Tag.TAG_COMPOUND);
        var stain=mark.copy();stain.remove("Kind");stain.putBoolean("Armor",true);append(list, stain);copy.getOrCreateTag().put(KEY,list);
        if(owner instanceof net.minecraft.world.entity.LivingEntity living)living.setItemSlot(slot,copy);
        else if(owner instanceof dev.ragdoll.forge.entity.RagdollEntity corpse)corpse.setBloodEquipment(slot,copy);
    }
    public static CompoundTag data(Entity owner) {var tag=new CompoundTag();tag.put("Marks",owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());return tag;}
    public static void send(Entity owner) {Net.toTracking(owner,new Net.Marks(owner.getId(),data(owner)));}
    static void append(ListTag marks, CompoundTag mark) {
        while (marks.size() >= MAX) {
            int redundant = -1;
            for (int i = 0; i < marks.size(); i++) {
                CompoundTag old = marks.getCompound(i);
                if (old.getInt("Part") == mark.getInt("Part") && old.getString("Kind").equals(mark.getString("Kind"))
                        && Math.abs(old.getDouble("X") - mark.getDouble("X")) < .5
                        && Math.abs(old.getDouble("Y") - mark.getDouble("Y")) < .5
                        && Math.abs(old.getDouble("Z") - mark.getDouble("Z")) < .5) {
                    redundant = i;
                    break;
                }
            }
            marks.remove(redundant < 0 ? 0 : redundant);
        }
        marks.add(mark);
    }

    static int dryWounds(ListTag marks, long now) {
        int dried = 0;
        for (int i = 0; i < marks.size(); i++) {
            CompoundTag mark = marks.getCompound(i);
            if (!mark.getBoolean("Dried") && !mark.getString("Kind").isEmpty()
                    && now - mark.getLong("Born") >= WOUND_LIFETIME) {
                mark.putBoolean("Dried", true);
                dried++;
            }
        }
        return dried;
    }
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void tick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        var entity=event.getEntity();
        if(entity.level().isClientSide || !entity.isAlive() || entity.tickCount%20!=0 || !entity.getPersistentData().contains(KEY))return;
        var marks=entity.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        if (dryWounds(marks, entity.level().getGameTime()) > 0) send(entity);
    }
    public static void transfer(Entity from,Entity to) {
        if(from.getPersistentData().contains(KEY)) {to.getPersistentData().put(KEY,from.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());send(to);}
    }
}
