package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.entity.Entity;

/** Permanent cosmetic marks are separate from expiring wound timers. */
@net.neoforged.fml.common.EventBusSubscriber(modid="activeragdoll")
public final class BloodMarks {
    public static final int WOUND_LIFETIME=2400;
    public static final String KEY="RagdollBloodMarks";
    public static final int MAX_WOUNDS=96, MAX_RUNOFF=96;
    public static final int MAX=MAX_WOUNDS+MAX_RUNOFF;
    private BloodMarks() {}
    public static void add(Entity owner,int part,double[] local,double scale,boolean cut) {
        add(owner,part,local,scale,cut,"blood");
    }
    public static void add(Entity owner,int part,double[] local,double scale,boolean cut,String kind) {
        addSource(owner,part,local,scale,cut,kind,0);
    }
    public static long addSource(Entity owner,int part,double[] local,double scale,boolean cut,String kind,int duration) {
        return addSource(owner, part, local, scale, cut, kind, duration, 0);
    }

    static long addSource(Entity owner,int part,double[] local,double scale,boolean cut,String kind,int duration,float traumaRadius) {
        return addSource(owner, part, local, scale, cut, kind, duration, traumaRadius, null);
    }

    static long addSource(Entity owner, int part, double[] local, double scale, boolean cut, String kind,
                          int duration, float traumaRadius, double[] sweep) {
        try (var marks = new Batch(owner)) {
            return marks.add(part, local, scale, cut, kind, duration, traumaRadius, sweep);
        }
    }

    /** Apply each wound immediately. Only the tracking snapshot waits for the end of this synchronous hit. */
    static final class Batch implements AutoCloseable {
        final Entity owner;
        private final java.util.function.Consumer<Entity> sync;
        private boolean dirty;

        Batch(Entity owner) { this(owner, BloodMarks::send); }

        Batch(Entity owner, java.util.function.Consumer<Entity> sync) {
            this.owner = owner;
            this.sync = sync;
        }

        @Override public void close() {
            if (!dirty) return;
            dirty = false;
            sync.accept(owner);
        }

        long add(int part, double[] local, double scale, boolean cut, String kind,
                 int duration, float traumaRadius) {
            return add(part, local, scale, cut, kind, duration, traumaRadius, null);
        }

        long add(int part, double[] local, double scale, boolean cut, String kind,
                 int duration, float traumaRadius, double[] sweep) {
            return add(part, local, scale, cut, kind, duration, traumaRadius, sweep, null);
        }

        long add(int part, double[] local, double scale, boolean cut, String kind,
                 int duration, float traumaRadius, double[] sweep, net.minecraft.world.phys.Vec3 incision) {
            if(part<0 || part>=10 || !Double.isFinite(local[0]+local[1]+local[2]))return 0;
            var marks=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
            var mark=new CompoundTag();mark.putInt("Part",part);
            if (ImpactMaterial.of(owner).isBone()) mark.putBoolean("Bone", true);
            mark.putDouble("X",-local[0]*16/scale);mark.putDouble("Y",-local[1]*16/scale);mark.putDouble("Z",local[2]*16/scale);
            mark.putFloat("Radius",cut?2.1f:1.4f);mark.putLong("Born",owner.level().getGameTime());mark.putLong("Seed",owner.level().random.nextLong());
            if(duration>0){mark.putInt("BleedFor",duration);mark.putLong("WetUntil",owner.level().getGameTime()+duration);}
            if(!kind.equals("blood")){mark.putString("Kind",kind);mark.putFloat("Radius",kind.equals("slash")?2.2f:1.3f);}
            if (sweep != null && !mark.getBoolean("Bone")) {
                // Same part-local model axes as X/Y/Z. Store once so this cut stays on the skin as the limb turns.
                mark.putByteArray("Sweep", new byte[]{(byte) Math.round(-127 * sweep[0]),
                        (byte) Math.round(-127 * sweep[1]), (byte) Math.round(127 * sweep[2])});
            }
            if (incision != null) {
                // Unlike a normalized swing, a blade incision also encodes the length in pixels.
                mark.putFloat("CutX", (float) -incision.x);
                mark.putFloat("CutY", (float) -incision.y);
                mark.putFloat("CutZ", (float) incision.z);
            }
            if (traumaRadius > 0) {
                mark.putFloat("Radius", traumaRadius);
                mark.putBoolean("Trauma", true);
            }
            append(marks, mark);owner.getPersistentData().put(KEY,marks);
            stainArmor(owner,mark);
            dirty = true;
            return mark.getLong("Seed");
        }
    }

    /** Small overlapping deposits form a persistent trail on clothing and armour. */
    public static boolean runoff(Entity owner,BloodRunoff.Point point,long source,long until,float volume) {
        var marks=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        var mark=point.save();mark.putBoolean("Runoff",true);mark.putLong("Source",source);
        mark.putLong("Seed",source ^ (long)point.part()<<32 ^ point.hashCode());
        mark.putLong("Born",owner.level().getGameTime());mark.putLong("WetUntil",until);
        mark.putFloat("Radius",.50f+.35f*volume);
        // Merge neighbouring surface deposits, including blood from different wounds.
        for(int i=0;i<marks.size();i++) {
            var old=marks.getCompound(i);
            if(old.getBoolean("Runoff") && old.getInt("Part")==point.part()
                    && old.getInt("Face")==point.face() && Math.abs(old.getDouble("X")-point.x())<.8
                    && Math.abs(old.getDouble("Y")-point.y())<.8 && Math.abs(old.getDouble("Z")-point.z())<.8) {
                old.putFloat("Radius",Math.min(1.5f,old.getFloat("Radius")+.06f*volume));
                old.putLong("WetUntil",Math.max(old.getLong("WetUntil"),until));
                stainArmor(owner,old);
                return true;
            }
        }
        if (!append(marks, mark)) return false;
        owner.getPersistentData().put(KEY,marks);stainArmor(owner,mark);
        return true;
    }
    public static net.minecraft.world.entity.EquipmentSlot slot(int part) {
        return part==0?net.minecraft.world.entity.EquipmentSlot.HEAD:part<6?net.minecraft.world.entity.EquipmentSlot.CHEST
            :part==7||part==9?net.minecraft.world.entity.EquipmentSlot.FEET:net.minecraft.world.entity.EquipmentSlot.LEGS;
    }
    public static net.minecraft.world.item.ItemStack equipment(Entity owner,net.minecraft.world.entity.EquipmentSlot slot) {
        return owner instanceof net.minecraft.world.entity.LivingEntity living?living.getItemBySlot(slot)
            :owner instanceof dev.ragdoll.forge.entity.RagdollEntity corpse?corpse.equipment(slot):net.minecraft.world.item.ItemStack.EMPTY;
    }
    public static ListTag armorStains(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(KEY)) return new ListTag();
        return data.copyTag().getList(KEY, Tag.TAG_COMPOUND);
    }
    private static void stainArmor(Entity owner,CompoundTag mark) {
        var slot = slot(mark.getInt("Part"));
        var stack = equipment(owner, slot);
        if (!(stack.getItem() instanceof net.minecraft.world.item.ArmorItem armor) || armor.getEquipmentSlot() != slot) return;

        var corpse = owner instanceof dev.ragdoll.forge.entity.RagdollEntity ragdoll ? ragdoll : null;
        // Vanilla sync detects tag changes on worn items. Corpse entity data needs a replacement stack to sync.
        var stainedStack = corpse == null ? stack : stack.copy();
        var tag = stainedStack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var stains = tag.getList(KEY, Tag.TAG_COMPOUND);
        var stain = mark.copy();
        stain.remove("Kind");
        stain.remove("Sweep");
        stain.remove("CutX");
        stain.remove("CutY");
        stain.remove("CutZ");
        stain.putBoolean("Armor", true);
        if (!append(stains, stain)) return;
        tag.put(KEY, stains);
        stainedStack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (corpse != null) corpse.setBloodEquipment(slot, stainedStack);
    }
    public static CompoundTag data(Entity owner) {var tag=new CompoundTag();tag.put("Marks",owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());return tag;}
    public static void send(Entity owner) {Net.toTracking(owner,new Net.Marks(owner.getId(),data(owner)));}
    static boolean append(ListTag marks, CompoundTag mark) {
        boolean runoff=mark.getBoolean("Runoff");
        int count=0, oldest=-1, redundant=-1;
        for(int i=0;i<marks.size();i++) {
            var old=marks.getCompound(i);
            if(old.getBoolean("Runoff")!=runoff)continue;
            count++;
            if(oldest<0)oldest=i;
            if(old.getBoolean("Bone")==mark.getBoolean("Bone") && old.getInt("Part")==mark.getInt("Part")
                    && old.getInt("Face")==mark.getInt("Face")
                    && old.getString("Kind").equals(mark.getString("Kind"))
                    && Math.abs(old.getDouble("X")-mark.getDouble("X"))<.5
                    && Math.abs(old.getDouble("Y")-mark.getDouble("Y"))<.5
                    && Math.abs(old.getDouble("Z")-mark.getDouble("Z"))<.5)redundant=i;
        }
        // Armour receives refreshed copies of the same growing deposit.
        if(runoff && redundant>=0)marks.remove(redundant);
        else if(count >= (runoff?MAX_RUNOFF:MAX_WOUNDS))marks.remove(redundant>=0?redundant:oldest);
        marks.add(mark);
        return true;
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
    @net.neoforged.bus.api.SubscribeEvent
    public static void tick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        var entity=event.getEntity();
        if(entity.level().isClientSide || !entity.isAlive() || entity.tickCount%20!=0 || !entity.getPersistentData().contains(KEY))return;
        var marks=entity.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        if (dryWounds(marks, entity.level().getGameTime()) > 0) send(entity);
    }
    public static void transfer(Entity from,Entity to) {
        if(from.getPersistentData().contains(KEY)) {to.getPersistentData().put(KEY,from.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());send(to);}
    }
}
