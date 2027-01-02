package dev.ragdoll.forge;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class RagdollOptions {
    public enum SkeletonHitbox { HUMANOID, SLIM }

    public static final int DEFAULT_SIMULATION_DISTANCE = 64;
    public static final int MAX_SIMULATION_DISTANCE = 256;
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue SIMULATION_DISTANCE;
    private static final ModConfigSpec.EnumValue<SkeletonHitbox> SKELETON_HITBOX;
    public static final ModConfigSpec.BooleanValue WALK_THROUGH_CORPSES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("projectiles");
        SKELETON_HITBOX = builder
                .comment("Skeleton projectile hitboxes: HUMANOID uses the standard limb width, SLIM uses the skin width.")
                .defineEnum("skeletonHitbox", SkeletonHitbox.SLIM);
        builder.pop();
        builder.push("physics");
        SIMULATION_DISTANCE = builder
                .comment("Simulate ragdolls only within this distance of a player, in blocks. Use 0 for unlimited distance.")
                .defineInRange("simulationDistance", DEFAULT_SIMULATION_DISTANCE, 0, MAX_SIMULATION_DISTANCE);
        WALK_THROUGH_CORPSES = builder
                .comment("When true, living ragdolls walk straight through corpses without colliding or stepping over them.")
                .define("walkThroughCorpses", false);
        builder.pop();
        SPEC = builder.build();
    }

    private RagdollOptions() {}

    public static int simulationDistance() {
        return SPEC.isLoaded() ? SIMULATION_DISTANCE.get() : DEFAULT_SIMULATION_DISTANCE;
    }

    public static void saveSimulationDistance(int distance) {
        if (!SPEC.isLoaded() || distance == SIMULATION_DISTANCE.get()) return;
        SIMULATION_DISTANCE.set(distance);
        SPEC.save();
    }

    public static boolean walkThroughCorpses() {
        return SPEC.isLoaded() && WALK_THROUGH_CORPSES.get();
    }

    public static void saveWalkThroughCorpses(boolean value) {
        if (!SPEC.isLoaded() || value == WALK_THROUGH_CORPSES.get()) return;
        WALK_THROUGH_CORPSES.set(value);
        SPEC.save();
    }

    public static SkeletonHitbox skeletonHitbox() {
        return SPEC.isLoaded() ? SKELETON_HITBOX.get() : SkeletonHitbox.SLIM;
    }

    public static void saveSkeletonHitbox(SkeletonHitbox value) {
        if (!SPEC.isLoaded() || value == SKELETON_HITBOX.get()) return;
        SKELETON_HITBOX.set(value);
        SPEC.save();
    }
}
