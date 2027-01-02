package dev.ragdoll.forge.body;

import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.AbstractSkeleton;

/** Material carried by a hit burst, including when the struck mob has already become a corpse. */
public enum ImpactMaterial {
    BLOOD, BONE, STRAY_BONE, WITHER_BONE;

    public boolean isBone() {
        return this != BLOOD;
    }

    public static boolean skeletonModel(Entity entity) {
        if (entity instanceof RagdollEntity corpse) return corpse.skeletonSkin();
        return entity instanceof AbstractSkeleton || HostTypes.appearanceType(entity) == EntityType.SKELETON;
    }

    public static ImpactMaterial of(Entity entity) {
        if (!skeletonModel(entity) || BloodOptions.SERVER.isLoaded() && BloodOptions.SKELETON_BLOOD.get()) return BLOOD;
        EntityType<?> type = HostTypes.appearanceType(entity);
        if (type == EntityType.WITHER_SKELETON) return WITHER_BONE;
        return type == EntityType.STRAY ? STRAY_BONE : BONE;
    }
}
