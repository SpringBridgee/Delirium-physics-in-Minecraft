package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Timeless and Classics Zero (TACZ), reached by reflection so the mod runs with or without it.
 * Its bullets are ordinary Projectile entities (com.tacz.guns.entity.EntityKineticBullet): what this
 * adds is which gun fired one (its type: pistol, smg, rifle, sniper, shotgun, mg, rpg), how many
 * pellets the gun fires, the bullet's damage, and TACZ's own headshot verdict.
 */
public final class Tacz {
    private Tacz() {}

    /**
     * How a gun type reacts in GTA IV's terms: the taskparams set, the bullet's push (N s, on a GTA
     * man's scale: 60 a firm shove), the shot task's bullet force, and the damage the push is set for.
     */
    public record Profile(String type, String set, double push, double force, double referenceDamage, boolean shotgun) {
        /** The push for a bullet of this damage: heavier rounds push harder, within limits. */
        public double pushFor(float damage) {
            double k = Math.sqrt(Math.max(0.1, damage) / referenceDamage);
            return push * Math.max(0.7, Math.min(1.6, k));
        }
    }

    private static final Profile PISTOL = new Profile("pistol", "PISTOL_WEAPON", 30, 400, 6, false);
    private static final Profile SMG = new Profile("smg", "SMG_WEAPON", 25, 400, 5, false);
    private static final Profile MG = new Profile("mg", "SMG_WEAPON", 35, 500, 7, false);
    private static final Profile RIFLE = new Profile("rifle", "POWERFUL_WEAPON", 45, 600, 8, false);
    private static final Profile SNIPER = new Profile("sniper", "POWERFUL_WEAPON", 80, 900, 22, false);
    private static final Profile SHOTGUN = new Profile("shotgun", "POWERFUL_WEAPON", 22, 400, 4, true);
    private static final Profile OTHER = new Profile("other", "POWERFUL_WEAPON", 40, 500, 8, false);

    private static boolean loaded;
    private static Class<?> bulletClass;
    private static Field explosive;
    private static Constructor<?> entityResult;
    private static Method resultEntity, resultPos, candidateHit;
    private static Method getGunId, getCommonGunIndex, indexType, indexBulletData, bulletAmount;
    private static Method itemGunId;
    private static Method reloadState, stateType, isReloading;
    public record Weapon(ResourceLocation id, Profile profile) {
        /** Choose the reaction per impact, preserving the cached weapon and shotgun grouping. */
        public Weapon forImpact() {
            if (profile.shotgun() || profile == OTHER || dev.ragdoll.forge.CompatOptions.Feature.GUN_PROFILES.enabled()) return this;
            return new Weapon(id, OTHER);
        }
    }

    private record Contact(long tick, BodyManager.ProjectileContact hit) {}

    private static final Weapon UNKNOWN_WEAPON = new Weapon(null, OTHER);
    private static final Map<ResourceLocation, Weapon> WEAPONS = new HashMap<>();
    private static final Map<Entity, Map<Integer, Contact>> CONTACTS = new WeakHashMap<>();
    private static final Set<Entity> HEADSHOTS = Collections.newSetFromMap(new WeakHashMap<>());

    public static boolean loaded() { return loaded; }

    /**
     * A TACZ class, looked up without running its static initialiser: TACZ's bullet class creates its entity type
     * there, which must happen in TACZ's own registration ("Registry is already frozen" from our constructor).
     */
    private static Class<?> find(String name) throws ClassNotFoundException {
        return Class.forName(name, false, Tacz.class.getClassLoader());
    }

    public static void register(IEventBus bus) {
        if (!ModList.get().isLoaded("tacz")) return;
        // Only the bullet class is essential: recognising bullets keeps them off the arrow reaction (whose push goes
        // with speed and would throw the body). Everything else refines the hit and falls back to defaults if this
        // TACZ version names it differently.
        try {
            bulletClass = find("com.tacz.guns.entity.EntityKineticBullet");
            loaded = true;
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ found but not its bullet class: gun hits use the generic projectile reaction", e);
            return;
        }
        getGunId = method(bulletClass, "getGunId");
        try {
            reloadState = find("com.tacz.guns.api.entity.IGunOperator").getMethod("getSynReloadState");
            stateType = reloadState.getReturnType().getMethod("getStateType");
            isReloading = stateType.getReturnType().getMethod("isReloading");
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Still show carry, aim and recoil on versions without synced reload state.
        }
        try {
            itemGunId = method(find("com.tacz.guns.api.item.IGun"), "getGunId", ItemStack.class);
        } catch (ClassNotFoundException | LinkageError ignored) {
            // Older TACZ forks can still use the default prop dimensions.
        }
        try {
            explosive = bulletClass.getDeclaredField("explosion");
            explosive.setAccessible(true);
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ explosive projectile flag unavailable in this version", e);
        }
        try {
            Class<?> result = find(bulletClass.getName() + "$EntityResult");
            resultEntity = result.getMethod("getEntity");
            resultPos = result.getMethod("getHitPos");
            Class<?> util = find("com.tacz.guns.util.EntityUtil");
            candidateHit = util.getDeclaredMethod("getHitResult", Projectile.class, Entity.class, Vec3.class, Vec3.class);
            candidateHit.setAccessible(true);
            entityResult = result.getConstructor(Entity.class, Vec3.class, boolean.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ physical collision integration unavailable in this version", e);
        }
        try {
            getCommonGunIndex = method(find("com.tacz.guns.api.TimelessAPI"), "getCommonGunIndex", ResourceLocation.class);
            Class<?> index = find("com.tacz.guns.resource.index.CommonGunIndex");
            indexType = method(index, "getType");
            indexBulletData = method(index, "getBulletData");
            bulletAmount = method(find("com.tacz.guns.resource.pojo.data.gun.BulletData"), "getBulletAmount");
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ gun index not found: every gun gets the default reaction", e);
        }
        if (getGunId == null || getCommonGunIndex == null || indexType == null) {
            RagdollForge.LOG.warn("TACZ gun types unavailable in this version: every gun gets the default reaction");
        }
        try {
            Class<?> pre = find("com.tacz.guns.api.event.common.EntityHurtByGunEvent$Pre");
            Method getBullet = pre.getMethod("getBullet"), isHeadShot = pre.getMethod("isHeadShot");
            listen(bus, pre, event -> {
                try {
                    Entity bullet = (Entity) getBullet.invoke(event);
                    if (bullet == null || bullet.level().isClientSide) return;
                    if ((Boolean) isHeadShot.invoke(event)) HEADSHOTS.add(bullet);
                    else HEADSHOTS.remove(bullet);
                } catch (ReflectiveOperationException ignored) {
                    // the hit goes ahead as TACZ judged it
                }
            });
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ hurt event not found: bullets hit the vanilla hitbox only", e);
        }
    }

    /** A public method, or null if this TACZ version has none by that name. */
    private static Method method(Class<?> owner, String name, Class<?>... args) {
        try {
            return owner.getMethod(name, args);
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ has no {}.{}: using a default for it", owner.getSimpleName(), name);
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void listen(IEventBus bus, Class<?> type, Consumer<Object> handler) {
        bus.addListener(EventPriority.LOWEST, false, (Class) type, (Consumer<Event>) handler::accept);
    }

    public static boolean isBullet(Entity e) {
        return loaded && e != null && bulletClass.isInstance(e);
    }

    public static boolean isExplosive(Entity bullet) {
        if (!isBullet(bullet) || explosive == null) return false;
        try {
            return explosive.getBoolean(bullet);
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    public static boolean usesPhysicalCollision(Projectile bullet) {
        return !bullet.level().isClientSide && entityResult != null && isBullet(bullet);
    }

    /** Called after TACZ's entity blacklist and friendly-fire checks. */
    public static Object physicalHit(Projectile bullet, Entity target, Vec3 from, Vec3 to) {
        BodyManager.ProjectileContact hit = BodyManager.projectileContact(target, from, to);
        if (hit == null) {
            Map<Integer, Contact> hits = CONTACTS.get(bullet);
            if (hits != null) hits.remove(target.getId());
            return null;
        }
        try {
            Object result = entityResult.newInstance(target, hit.position(), hit.part() == Skeleton.HEAD);
            CONTACTS.computeIfAbsent(bullet, projectile -> new HashMap<>())
                    .put(target.getId(), new Contact(bullet.level().getGameTime(), hit));
            return result;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not construct a TACZ hit result", e);
        }
    }

    public static Object closestPhysicalHit(Projectile bullet, Vec3 from, Vec3 to, Object closest) {
        if (!usesPhysicalCollision(bullet)) return closest;
        try {
            double distance = closest == null ? Double.POSITIVE_INFINITY : from.distanceToSqr((Vec3) resultPos.invoke(closest));
            Entity selected = closest == null ? null : (Entity) resultEntity.invoke(closest);
            for (Entity target : BodyManager.projectileBodies(bullet, from, to)) {
                if (target == selected) continue;
                Object hit = candidateHit.invoke(null, bullet, target, from, to);
                if (hit == null) continue;
                double at = from.distanceToSqr((Vec3) resultPos.invoke(hit));
                if (at < distance) {
                    distance = at;
                    closest = hit;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not find the closest TACZ hit", e);
        }
        return closest;
    }

    /** TACZ sorts this list along the flight and consumes its own penetration budget. */
    public static List<?> additionalPhysicalHits(Projectile bullet, Vec3 from, Vec3 to, List<?> hits) {
        if (!usesPhysicalCollision(bullet)) return hits;
        List<Entity> bodies = BodyManager.projectileBodies(bullet, from, to);
        if (bodies.isEmpty()) return hits;
        List<Object> out = new ArrayList<>();
        Set<Entity> alreadyHit = new HashSet<>();
        try {
            if (hits != null) {
                out.addAll(hits);
                for (Object hit : hits) alreadyHit.add((Entity) resultEntity.invoke(hit));
            }
            for (Entity target : bodies) {
                if (alreadyHit.contains(target)) continue;
                Object hit = candidateHit.invoke(null, bullet, target, from, to);
                if (hit != null) out.add(hit);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not collect TACZ penetration hits", e);
        }
        return out;
    }

    /** The headshot verdict for a bullet that hit something this tick. */
    public static boolean headshot(Entity bullet) {
        return HEADSHOTS.contains(bullet);
    }

    public static BodyManager.ProjectileContact contact(Entity bullet, Entity target) {
        Map<Integer, Contact> hits = CONTACTS.get(bullet);
        Contact contact = hits == null ? null : hits.remove(target.getId());
        return contact != null && contact.tick() == bullet.level().getGameTime() ? contact.hit() : null;
    }

    /** The gun identity and its reaction profile. */
    public static Weapon weapon(Entity bullet) {
        if (!isBullet(bullet)) return UNKNOWN_WEAPON;
        ResourceLocation gun;
        try {
            gun = (ResourceLocation) getGunId.invoke(bullet);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return UNKNOWN_WEAPON;
        }
        if (gun == null) return UNKNOWN_WEAPON;
        return WEAPONS.computeIfAbsent(gun, id -> new Weapon(id, lookUp(id)));
    }

    public static boolean reloading(Entity owner) {
        if (isReloading == null || !reloadState.getDeclaringClass().isInstance(owner)) return false;
        try {
            Object state = reloadState.invoke(owner);
            return state != null && Boolean.TRUE.equals(isReloading.invoke(stateType.invoke(state)));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    public static String itemGunType(ItemStack stack) {
        if (itemGunId == null || getCommonGunIndex == null || indexType == null
                || !itemGunId.getDeclaringClass().isInstance(stack.getItem())) return "";
        try {
            ResourceLocation id = (ResourceLocation) itemGunId.invoke(stack.getItem(), stack);
            if (id == null) return "";
            Optional<?> index = (Optional<?>) getCommonGunIndex.invoke(null, id);
            return index.isEmpty() ? "" : String.valueOf(indexType.invoke(index.get())).toLowerCase(Locale.ROOT);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return "";
        }
    }

    private static Profile lookUp(ResourceLocation gun) {
        String type = "";
        int pellets = 1;
        try {
            Optional<?> index = (Optional<?>) getCommonGunIndex.invoke(null, gun);
            if (index.isPresent()) {
                Object i = index.get();
                type = String.valueOf(indexType.invoke(i)).toLowerCase(Locale.ROOT);
                Object data = indexBulletData.invoke(i);
                if (data != null) pellets = (Integer) bulletAmount.invoke(data);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            RagdollForge.LOG.debug("No TACZ gun index for {}", gun, e);
        }
        Profile p = switch (type) {
            case "pistol" -> PISTOL;
            case "smg" -> SMG;
            case "mg" -> MG;
            case "rifle" -> RIFLE;
            case "sniper" -> SNIPER;
            case "shotgun" -> SHOTGUN;
            default -> pellets > 1 ? SHOTGUN : OTHER;
        };
        if (pellets > 1 && !p.shotgun()) p = SHOTGUN;
        RagdollForge.LOG.info("TACZ gun {}: type '{}', {} pellet(s) -> {} reaction", gun, type, pellets, p.type());
        return p;
    }
}
