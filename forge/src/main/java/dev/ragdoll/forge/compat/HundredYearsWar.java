package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.body.HostTypes;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;

/** Optional integration with the common-side skin catalogue in Hundred Years War 0.6.4r. */
public final class HundredYearsWar {
    private HundredYearsWar() {}

    private record Catalog(Method target, Method humanoid, Method assigned, Method entryForEntity, Method entryPath, Method defaultPath, Method texture) {
        ResourceLocation skin(Mob mob) {
            try {
                String path = (String) assigned.invoke(mob);
                if (path.startsWith("builtin:")) path = path.substring("builtin:".length());
                if (path.isBlank() || path.contains(":")) {
                    Object entry = entryForEntity.invoke(null, mob);
                    path = (String) (entry == null ? defaultPath.invoke(null, mob) : entryPath.invoke(entry));
                }
                return (ResourceLocation) texture.invoke(null, path);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot resolve soldier skin", e);
            }
        }
    }

    private static final ClassValue<Optional<Catalog>> CATALOG = new ClassValue<>() {
        @Override protected Optional<Catalog> computeValue(Class<?> type) {
            for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                if (!base.getName().equals("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity")) continue;
                try {
                    Class<?> catalog = Class.forName("ydmsama.hundred_years_war.main.entity.skin.EntitySkinCatalog",
                            false, base.getClassLoader());
                    Class<?> packs = Class.forName("ydmsama.hundred_years_war.main.entity.skin.EntitySkinPackCatalog", false, base.getClassLoader());
                    Method entry = packs.getMethod("getDefaultEntryForEntity", base);
                    return Optional.of(new Catalog(base.getMethod("getHywTarget"), catalog.getMethod("usesHumanoidSkinLayout", base),
                            base.getMethod("getAssignedPackSkinId"), entry, entry.getReturnType().getMethod("texturePath"),
                            catalog.getMethod("getDefaultTextureRelativePath", base),
                            catalog.getMethod("toBuiltInResourceLocation", String.class)));
                } catch (ReflectiveOperationException e) {
                    dev.ragdoll.forge.RagdollForge.LOG.warn("Unsupported Hundred Years War skin API", e);
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    private static final HostTypes.Profile SOLDIER = new HostTypes.Profile(0, true,
            mob -> CATALOG.get(mob.getClass()).orElseThrow().skin(mob));

    private static final ClassValue<Optional<Method>> INTRINSIC_EQUIPMENT = new ClassValue<>() {
        @Override protected Optional<Method> computeValue(Class<?> type) {
            if (CATALOG.get(type).isEmpty()) return Optional.empty();
            try {
                return Optional.of(type.getMethod("isIntrinsicEquipmentStack", ItemStack.class));
            } catch (NoSuchMethodException ignored) {
                // Older Hundred Years War builds expose the same marker check on the base class.
                for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                    if (!base.getName().equals("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity")) continue;
                    try {
                        Method legacy = base.getDeclaredMethod("isIntrinsicEquipmentItem", ItemStack.class);
                        legacy.setAccessible(true);
                        return Optional.of(legacy);
                    } catch (NoSuchMethodException unsupported) {
                        return Optional.empty();
                    }
                }
                return Optional.empty();
            }
        }
    };

    /** The soldier's default loadout is owned and replenished by Hundred Years War. */
    public static boolean intrinsicEquipment(LivingEntity entity, ItemStack stack) {
        var method = INTRINSIC_EQUIPMENT.get(entity.getClass());
        if (method.isEmpty()) return false;
        try {
            return Boolean.TRUE.equals(method.get().invoke(entity, stack));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot identify intrinsic soldier equipment", e);
        }
    }

    private record Loadout(Method get, Method set, Method makeLoot) {}
    private static final ClassValue<Optional<Loadout>> LOADOUT = new ClassValue<>() {
        @Override protected Optional<Loadout> computeValue(Class<?> type) {
            for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                if (!base.getName().equals("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity")) continue;
                try {
                    var get = base.getDeclaredMethod("getIntrinsicEquipment", EquipmentSlot.class);
                    var set = base.getDeclaredMethod("setIntrinsicEquipment", EquipmentSlot.class, ItemStack.class);
                    var makeLoot = base.getDeclaredMethod("clearIntrinsicMarker", ItemStack.class);
                    get.setAccessible(true);
                    set.setAccessible(true);
                    makeLoot.setAccessible(true);
                    return Optional.of(new Loadout(get, set, makeLoot));
                } catch (NoSuchMethodException ignored) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    /** Reads the default equipment for any slot, including temporarily hidden equipment. */
    public static ItemStack stowedEquipment(LivingEntity entity, EquipmentSlot slot) {
        var loadout = LOADOUT.get(entity.getClass());
        if (loadout.isEmpty()) return ItemStack.EMPTY;
        try {
            return (ItemStack) loadout.get().get.invoke(entity, slot);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read soldier equipment", e);
        }
    }

    public static ItemStack copyEquipmentLoot(LivingEntity entity, ItemStack stack) {
        var loadout = LOADOUT.get(entity.getClass());
        if (loadout.isEmpty()) return stack.copy();
        try {
            return (ItemStack) loadout.get().makeLoot.invoke(entity, stack.copy());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot transfer soldier equipment", e);
        }
    }

    /** Commit once after the corpse has joined the level, before the soldier rolls its own loot. */
    public static void clearStowedEquipment(LivingEntity entity, EquipmentSlot slot) {
        setStowedEquipment(entity, slot, ItemStack.EMPTY);
    }

    /** Restore ownership when a physical equipment spawn is rejected. */
    public static void setStowedEquipment(LivingEntity entity, EquipmentSlot slot, ItemStack stack) {
        var loadout = LOADOUT.get(entity.getClass());
        if (loadout.isEmpty()) return;
        try {
            loadout.get().set.invoke(entity, slot, stack);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot detach soldier equipment", e);
        }
    }

    private record GunState(Method hasGun, Method aiming) {}
    private static final ClassValue<Optional<GunState>> GUN_STATE = new ClassValue<>() {
        @Override protected Optional<GunState> computeValue(Class<?> type) {
            for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                if (!base.getName().endsWith(".main.entity.entities.BaseTaczCombatEntity")) continue;
                try {
                    var loader = base.getClassLoader();
                    var integration = Class.forName("ydmsama.hundred_years_war.main.utils.TaczIntegration", false, loader);
                    var operator = Class.forName("com.tacz.guns.api.entity.IGunOperator", false, loader);
                    return Optional.of(new GunState(integration.getMethod("isGunItem", net.minecraft.world.item.ItemStack.class),
                            operator.getMethod("getSynIsAiming")));
                } catch (ReflectiveOperationException ignored) { return Optional.empty(); }
            }
            return Optional.empty();
        }
    };

    public static boolean holdingGun(Mob mob) {
        var state = GUN_STATE.get(mob.getClass());
        if (state.isEmpty()) return false;
        try {
            return Boolean.TRUE.equals(state.get().hasGun.invoke(null, mob.getMainHandItem()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot identify soldier weapon", e);
        }
    }

    public static boolean aimingGun(Mob mob) {
        var state = GUN_STATE.get(mob.getClass());
        if (state.isEmpty()) return false;
        try {
            return Boolean.TRUE.equals(state.get().hasGun.invoke(null, mob.getMainHandItem()))
                    && Boolean.TRUE.equals(state.get().aiming.invoke(mob));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read TACZ soldier aim", e);
        }
    }

    // Combat AI may clear its selected target before the end-of-level physics step.
    private record RecentTarget(java.lang.ref.WeakReference<net.minecraft.world.entity.LivingEntity> entity, long tick) {}
    private static final java.util.Map<Mob, RecentTarget> RECENT = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void rememberTarget(Mob mob, net.minecraft.world.entity.LivingEntity target) {
        RECENT.put(mob, new RecentTarget(new java.lang.ref.WeakReference<>(target), mob.level().getGameTime()));
    }

    public static net.minecraft.world.entity.LivingEntity aimTarget(Mob mob) {
        var current = target(mob);
        if (current != null && current.isAlive()) return current;
        var recent = RECENT.get(mob);
        if (recent == null || mob.level().getGameTime() - recent.tick() > 4 || !aimingGun(mob)) return null;
        var last = recent.entity().get();
        return last != null && last.isAlive() && last.level() == mob.level() ? last : null;
    }

    public static net.minecraft.world.entity.LivingEntity target(Mob mob) {
        var catalog = CATALOG.get(mob.getClass());
        if (catalog.isPresent()) {
            try {
                var target = (net.minecraft.world.entity.LivingEntity) catalog.get().target.invoke(mob);
                if (target != null && target.isAlive()) return target;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot read soldier target", e);
            }
        }
        return mob.getTarget();
    }

    public static HostTypes.Profile profile(Mob mob) {
        var catalog = CATALOG.get(mob.getClass());
        if (catalog.isEmpty()) return null;
        try {
            return Boolean.TRUE.equals(catalog.get().humanoid().invoke(null, mob)) ? SOLDIER : null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot determine soldier model", e);
        }
    }
}
