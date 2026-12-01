package dev.ragdoll.forge.body;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/** Types whose humanoid model can be driven by the current physics rig. */
public final class HostTypes {
   private static final Map<EntityType<? extends Mob>, Profile> PROFILES = new LinkedHashMap<>();
   private static final Map<EntityType<? extends Mob>, Double> MELEE_IMPULSE_SCALES = new LinkedHashMap<>();

   static {
      register(
         EntityType.ZOMBIE,
         new Profile(-1.4, true),
         mob -> new ResourceLocation("textures/entity/zombie/zombie.png")
      );
      register(
         EntityType.SKELETON,
         new Profile(-1.4, true),
         mob -> new ResourceLocation("textures/entity/skeleton/skeleton.png")
      );

      register(EntityType.PIGLIN,new Profile(0,true),mob->new ResourceLocation("textures/entity/piglin/piglin.png"));
      register(EntityType.PIGLIN_BRUTE,new Profile(0,true),mob->new ResourceLocation("textures/entity/piglin/piglin_brute.png"));

   }

   public static dev.ragdoll.physics.BipedSize size(Entity entity) {
      if (entity instanceof dev.ragdoll.forge.entity.RagdollEntity corpse) return corpse.size();
      return entity instanceof net.minecraft.world.entity.LivingEntity living && living.isBaby()
         ? dev.ragdoll.physics.BipedSize.BABY : dev.ragdoll.physics.BipedSize.ADULT;
   }

   private HostTypes() {
   }

   /** Register during mod setup, before client renderer layers are created. */
   public static synchronized void register(EntityType<? extends Mob> type, Profile profile) {
      if (PROFILES.putIfAbsent(type, profile) != null) {
         throw new IllegalArgumentException("Ragdoll host already registered: " + type);
      }
   }

   /** Register a host together with the texture its corpse should keep. */
   public static synchronized void register(
      EntityType<? extends Mob> type,
      Profile profile,
      Function<Mob, ResourceLocation> corpseTexture
   ) {
      register(type, profile);
      registerCorpseTexture(type, corpseTexture);
   }

   /** Add corpse appearance data after registering a host through the basic API. */
   public static synchronized void registerCorpseTexture(
      EntityType<? extends Mob> type,
      Function<Mob, ResourceLocation> corpseTexture
   ) {
      Profile profile = PROFILES.get(type);
      if (profile == null) {
         throw new IllegalArgumentException("Ragdoll host must be registered before its corpse texture: " + type);
      }
      PROFILES.put(type, profile.withCorpseTexture(corpseTexture));
   }

   public static ResourceLocation corpseTexture(Mob mob) {
      Profile profile = profile(mob);
      return profile == null || profile.corpseTexture() == null ? null : profile.corpseTexture().apply(mob);
   }

   /** Optional per-host strength for ordinary melee reactions; 1.0 keeps the default behavior. */
   public static synchronized void registerMeleeImpulseScale(EntityType<? extends Mob> type, double scale) {
      if (!PROFILES.containsKey(type) || !Double.isFinite(scale) || scale < 0.0 || scale > 1.0) {
         throw new IllegalArgumentException("Invalid ragdoll melee impulse scale for " + type + ": " + scale);
      }
      MELEE_IMPULSE_SCALES.put(type, scale);
   }

   public static synchronized double meleeImpulseScale(Entity entity) {
      return MELEE_IMPULSE_SCALES.getOrDefault(entity.getType(), 1.0);
   }

   public static synchronized Set<EntityType<? extends Mob>> types() {
      return Set.copyOf(PROFILES.keySet());
   }

   public static synchronized Profile profile(Entity entity) {
      return PROFILES.get(entity.getType());
   }

   public static boolean eligible(Entity entity) {
      return entity instanceof Mob mob && profile(mob) != null && (!mob.isBaby() || mob.getType() == EntityType.ZOMBIE || mob.getType() == EntityType.PIGLIN) && !mob.isPassenger();
   }

   /** Arm pitch used when physics takes over a non walking mob. */
   public record Profile(double hitArmPitch, boolean autoWalkingTakeover, Function<Mob, ResourceLocation> corpseTexture) {
      public Profile(double hitArmPitch, boolean autoWalkingTakeover) {
         this(hitArmPitch, autoWalkingTakeover, null);
      }

      private Profile withCorpseTexture(Function<Mob, ResourceLocation> texture) {
         return new Profile(this.hitArmPitch, this.autoWalkingTakeover, texture);
      }
   }
}
