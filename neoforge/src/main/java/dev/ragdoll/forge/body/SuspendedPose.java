package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.nm.NmBody;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Mob;

/** The temporary pose of a living host outside simulation range. Limb loss is saved separately. */
final class SuspendedPose {
    static final String KEY = "ActiveRagdollSuspendedPose";

    private SuspendedPose() {}

    static void save(BodyManager.Host host) {
        if (host.locomotion && host.body.severedMask() == 0) return;
        var values = new ListTag();
        for (double value : host.body.saveBodyState()) values.add(DoubleTag.valueOf(value));
        var saved = new CompoundTag();
        saved.put("Parts", values);
        saved.putDouble("X", host.lastFeet.x);
        saved.putDouble("Y", host.lastFeet.y);
        saved.putDouble("Z", host.lastFeet.z);
        host.mob.getPersistentData().put(KEY, saved);
    }

    /** Only malformed data is discarded. A transient native failure must keep the pose for retry. */
    static boolean resume(Mob mob, NmBody body, double[] feet) {
        CompoundTag data = mob.getPersistentData();
        if (!data.contains(KEY)) return false;
        CompoundTag saved = data.getCompound(KEY);
        var values = saved.getList("Parts", Tag.TAG_DOUBLE);
        if (saved.contains("X", Tag.TAG_DOUBLE) && saved.contains("Y", Tag.TAG_DOUBLE)
                && saved.contains("Z", Tag.TAG_DOUBLE) && values.size() == body.bodyStateLength()) {
            double[] pose = new double[values.size()];
            for (int i = 0; i < pose.length; i++) pose[i] = values.getDouble(i);
            double[] delta = {feet[0] - saved.getDouble("X"), feet[1] - saved.getDouble("Y"),
                    feet[2] - saved.getDouble("Z")};
            if (body.tryResumeLivingPose(data.getInt(Dismemberment.KEY), pose, delta)) return true;
        }
        data.remove(KEY);
        RagdollForge.LOG.warn("Ignoring invalid suspended pose for {} ({} values)", mob.getUUID(), values.size());
        return false;
    }
}
