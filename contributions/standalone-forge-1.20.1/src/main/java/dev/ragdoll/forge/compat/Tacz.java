package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.RagdollForge;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

public final class Tacz {
   private static final Tacz.Profile PISTOL = new Tacz.Profile("pistol", "PISTOL_WEAPON", 30.0, 400.0, 6.0, false);
   private static final Tacz.Profile SMG = new Tacz.Profile("smg", "SMG_WEAPON", 25.0, 400.0, 5.0, false);
   private static final Tacz.Profile MG = new Tacz.Profile("mg", "SMG_WEAPON", 35.0, 500.0, 7.0, false);
   private static final Tacz.Profile RIFLE = new Tacz.Profile("rifle", "POWERFUL_WEAPON", 45.0, 600.0, 8.0, false);
   private static final Tacz.Profile SNIPER = new Tacz.Profile("sniper", "POWERFUL_WEAPON", 80.0, 900.0, 22.0, false);
   private static final Tacz.Profile SHOTGUN = new Tacz.Profile("shotgun", "POWERFUL_WEAPON", 22.0, 400.0, 4.0, true);
   private static final Tacz.Profile OTHER = new Tacz.Profile("other", "POWERFUL_WEAPON", 40.0, 500.0, 8.0, false);
   private static boolean loaded;
   private static Class<?> bulletClass;
   private static Method getGunId;
   private static Method getDamage;
   private static Method getCommonGunIndex;
   private static Method indexType;
   private static Method indexBulletData;
   private static Method bulletAmount;
   private static final Map<ResourceLocation, Tacz.Profile> PROFILES = new HashMap<>();
   private static final Set<Entity> HEADSHOTS = Collections.newSetFromMap(new WeakHashMap<>());
   private static BiPredicate<Entity, Entity> hitFilter = (hurt, bullet) -> true;

   private Tacz() {
   }

   public static boolean loaded() {
      return loaded;
   }

   private static Class<?> find(String name) throws ClassNotFoundException {
      return Class.forName(name, false, Tacz.class.getClassLoader());
   }

   public static void register(IEventBus bus) {
      if (ModList.get().isLoaded("tacz")) {
         try {
            bulletClass = find("com.tacz.guns.entity.EntityKineticBullet");
            loaded = true;
         } catch (LinkageError | ReflectiveOperationException var6) {
            RagdollForge.LOG.warn("TACZ found but not its bullet class: gun hits use the generic projectile reaction", var6);
            return;
         }

         getGunId = method(bulletClass, "getGunId");
         getDamage = method(bulletClass, "getDamage", Vec3.class);

         try {
            getCommonGunIndex = method(find("com.tacz.guns.api.TimelessAPI"), "getCommonGunIndex", ResourceLocation.class);
            Class<?> index = find("com.tacz.guns.resource.index.CommonGunIndex");
            indexType = method(index, "getType");
            indexBulletData = method(index, "getBulletData");
            bulletAmount = method(find("com.tacz.guns.resource.pojo.data.gun.BulletData"), "getBulletAmount");
         } catch (LinkageError | ReflectiveOperationException var5) {
            RagdollForge.LOG.warn("TACZ gun index not found: every gun gets the default reaction", var5);
         }

         if (getGunId == null || getCommonGunIndex == null || indexType == null) {
            RagdollForge.LOG.warn("TACZ gun types unavailable in this version: every gun gets the default reaction");
         }

         try {
            Class<?> pre = find("com.tacz.guns.api.event.common.EntityHurtByGunEvent$Pre");
            Method getBullet = pre.getMethod("getBullet");
            Method isHeadShot = pre.getMethod("isHeadShot");
            Method getHurt = pre.getMethod("getHurtEntity");
            listen(bus, pre, event -> {
               try {
                  Entity bullet = (Entity)getBullet.invoke(event);
                  if (bullet == null || bullet.level().isClientSide) return;
                  Entity hurt = (Entity)getHurt.invoke(event);
                  if (hurt != null && !hitFilter.test(hurt, bullet) && event instanceof Event forgeEvent && forgeEvent.isCancelable()) {
                     forgeEvent.setCanceled(true);
                     return;
                  }
                  if ((Boolean)isHeadShot.invoke(event)) HEADSHOTS.add(bullet);
               } catch (ReflectiveOperationException var4x) {
               }
            });
         } catch (LinkageError | ReflectiveOperationException var4) {
            RagdollForge.LOG.warn("TACZ hurt event not found: headshots go by the physical body only", var4);
         }
      }
   }

   /** Installs a physical-pose hit test; rejected vanilla-box hits are resolved by the body tick. */
   public static void setHitFilter(BiPredicate<Entity, Entity> filter) {
      hitFilter = filter == null ? (hurt, bullet) -> true : filter;
   }

   private static Method method(Class<?> owner, String name, Class<?>... args) {
      try {
         return owner.getMethod(name, args);
      } catch (LinkageError | ReflectiveOperationException var4) {
         RagdollForge.LOG.warn("TACZ has no {}.{}: using a default for it", owner.getSimpleName(), name);
         return null;
      }
   }

   private static void listen(IEventBus bus, Class<?> type, Consumer<Object> handler) {
      bus.addListener(EventPriority.LOWEST, false, (Class)type, (Consumer)handler);
   }

   public static boolean isBullet(Entity e) {
      return loaded && e != null && bulletClass.isInstance(e);
   }

   public static boolean headshot(Entity bullet) {
      return HEADSHOTS.contains(bullet);
   }

   public static float damage(Entity bullet, Vec3 at, float fallback) {
      try {
         return (Float)getDamage.invoke(bullet, at);
      } catch (RuntimeException | ReflectiveOperationException var4) {
         return fallback;
      }
   }

   public static Tacz.Profile profile(Entity bullet) {
      if (!isBullet(bullet)) {
         return OTHER;
      } else {
         ResourceLocation gun;
         try {
            gun = (ResourceLocation)getGunId.invoke(bullet);
         } catch (RuntimeException | ReflectiveOperationException var3) {
            return OTHER;
         }

         return gun == null ? OTHER : PROFILES.computeIfAbsent(gun, Tacz::lookUp);
      }
   }

   private static Tacz.Profile lookUp(ResourceLocation gun) {
      String type = "";
      int pellets = 1;

      try {
         Optional<?> index = (Optional<?>)getCommonGunIndex.invoke(null, gun);
         if (index.isPresent()) {
            Object i = index.get();
            type = String.valueOf(indexType.invoke(i)).toLowerCase(Locale.ROOT);
            Object data = indexBulletData.invoke(i);
            if (data != null) {
               pellets = (Integer)bulletAmount.invoke(data);
            }
         }
      } catch (RuntimeException | ReflectiveOperationException var6) {
         RagdollForge.LOG.debug("No TACZ gun index for {}", gun, var6);
      }
      Tacz.Profile p = switch (type) {
         case "pistol" -> PISTOL;
         case "smg" -> SMG;
         case "mg" -> MG;
         case "rifle" -> RIFLE;
         case "sniper" -> SNIPER;
         case "shotgun" -> SHOTGUN;
         default -> pellets > 1 ? SHOTGUN : OTHER;
      };
      if (pellets > 1 && !p.shotgun()) {
         p = SHOTGUN;
      }

      RagdollForge.LOG.info("TACZ gun {}: type '{}', {} pellet(s) -> {} reaction", new Object[]{gun, type, pellets, p.type()});
      return p;
   }

   public record Profile(String type, String set, double push, double force, double referenceDamage, boolean shotgun) {
      public double pushFor(float damage) {
         double k = Math.sqrt(Math.max(0.1, (double)damage) / this.referenceDamage);
         return this.push * Math.max(0.7, Math.min(1.6, k));
      }
   }
}
