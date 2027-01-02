package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.BipedSize;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;

/** Types whose humanoid model can be driven by the current physics rig. */
public final class HostTypes {
   private static final Map<EntityType<? extends Mob>, Profile> PROFILES = new LinkedHashMap<>();

   private static final Map<ResourceLocation, EntityType<?>> VANILLA_SKINS = new HashMap<>();

   static {
      Profile zombie = new Profile(-1.4, true);
      Profile humanoid = new Profile(0, true);
      registerVanilla(EntityType.ZOMBIE, zombie, "zombie/zombie");
      registerVanilla(EntityType.HUSK, zombie, "zombie/husk");
      registerVanilla(EntityType.DROWNED, zombie, "zombie/drowned");
      registerVanilla(EntityType.SKELETON, humanoid, "skeleton/skeleton");
      registerVanilla(EntityType.STRAY, humanoid, "skeleton/stray");
      registerVanilla(EntityType.WITHER_SKELETON, humanoid, "skeleton/wither_skeleton");
      registerVanilla(EntityType.PIGLIN, humanoid, "piglin/piglin");
      registerVanilla(EntityType.PIGLIN_BRUTE, humanoid, "piglin/piglin_brute");
      registerVanilla(EntityType.ZOMBIFIED_PIGLIN, humanoid, "piglin/zombified_piglin");
      registerVanilla(EntityType.PILLAGER, humanoid, "illager/pillager");
      registerVanilla(EntityType.VINDICATOR, humanoid, "illager/vindicator");
      registerVanilla(EntityType.EVOKER, humanoid, "illager/evoker");
   }

   private static void registerVanilla(EntityType<? extends Mob> type, Profile profile, String skin) {
      ResourceLocation texture = ResourceLocation.parse("textures/entity/" + skin + ".png");
      register(type, profile, mob -> texture);
      VANILLA_SKINS.put(texture, type);
   }

   /** Corpses already retain their vanilla skin through tracking and saves. */
   public static EntityType<?> appearanceType(Entity entity) {
      if (entity instanceof RagdollEntity corpse) return VANILLA_SKINS.getOrDefault(corpse.skinTexture(), entity.getType());
      var undead = dev.ragdoll.forge.compat.HundredYearsWar.undeadModel(entity);
      return undead != null ? undead : entity.getType();
   }

   public static boolean piglinModel(Entity entity) {
      if (entity instanceof RagdollEntity corpse) return corpse.piglinSkin();
      return entity instanceof AbstractPiglin || entity.getType() == EntityType.ZOMBIFIED_PIGLIN;
   }

   public static boolean illagerModel(EntityType<?> type) {
      return type == EntityType.PILLAGER || type == EntityType.VINDICATOR || type == EntityType.EVOKER;
   }

   public static boolean usesNativePose(LivingEntity entity) {
      return entity.isSleeping() || usesVanillaSwimming(entity);
   }

   /** Keep vanilla movement and buoyancy while an intact living host is swimming. */
   public static boolean swimming(Entity entity) {
      return Double.isFinite(swimSurface(entity));
   }

   /** Water surface for a swimming pose. Grounded hosts wade up to the physics body's depth limit. */
   static double swimSurface(Entity entity) {
      // Sample blocks on both sides: remote entities do not reliably update vanilla fluid heights.
      // Surface swimmers can have only their feet submerged; touching a deep riverbed is not wading.
      double surface = BodyIO.waterSurface(entity.level(), new double[]{entity.getX(), entity.getY(), entity.getZ()});
      double depth = surface - entity.getY();
      return depth > .08 && (!entity.onGround() || depth > wadingDepth(size(entity))) ? surface : Double.NaN;
   }

   static double wadingDepth(BipedSize size) { return .75 * size.body * 1.5; }

   public static boolean usesVanillaSwimming(Entity entity) {
      return entity.getType() == EntityType.DROWNED && entity.isSwimming();
   }

   public static BipedSize size(Entity entity) {
      if (entity instanceof RagdollEntity corpse) return corpse.size();
      return vanillaSize(entity.getType(), entity instanceof LivingEntity living && living.isBaby());
   }

   public static BipedSize vanillaSize(EntityType<?> type, boolean baby) {
      if (type == EntityType.HUSK) return baby ? BipedSize.HUSK_BABY : BipedSize.HUSK;
      if (type == EntityType.WITHER_SKELETON) return BipedSize.TALL;
      return baby ? BipedSize.BABY : BipedSize.ADULT;
   }

   private HostTypes() {
   }

   /** Register during mod setup, before client renderer layers are created. */
   public static synchronized void register(EntityType<? extends Mob> type, Profile profile) {
      java.util.Objects.requireNonNull(type);java.util.Objects.requireNonNull(profile);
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

   public static synchronized Set<EntityType<? extends Mob>> types() {
      return Set.copyOf(PROFILES.keySet());
   }

   public static synchronized Profile profile(Entity entity) {
      Profile registered = PROFILES.get(entity.getType());
      if (registered != null || !(entity instanceof Mob mob)) return registered;
      var undead=dev.ragdoll.forge.compat.HundredYearsWar.undeadModel(mob);
      if (undead!=null) return PROFILES.get(undead);
      return dev.ragdoll.forge.compat.HundredYearsWar.profile(mob);
   }

   public static boolean eligible(Entity entity) {
      return entity instanceof Mob mob && profile(mob) != null && !mob.isPassenger();
   }

   /** Arm pitch used when physics takes over a non walking mob. */
   public record Profile(double hitArmPitch, boolean autoWalkingTakeover, Function<Mob, ResourceLocation> corpseTexture) {
      public Profile {if(!Double.isFinite(hitArmPitch))throw new IllegalArgumentException("Nonfinite arm pitch");}
      public Profile(double hitArmPitch, boolean autoWalkingTakeover) {
         this(hitArmPitch, autoWalkingTakeover, null);
      }

      private Profile withCorpseTexture(Function<Mob, ResourceLocation> texture) {
         return new Profile(this.hitArmPitch, this.autoWalkingTakeover, texture);
      }
   }
}
