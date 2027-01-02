package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.RagdollForge;
import net.minecraft.world.entity.Mob;

import java.lang.reflect.Method;

/** Cancel queued swings once on handoff, before either mod runs its next tick. */
public final class CombatInterrupt {
    private CombatInterrupt() {}

    @FunctionalInterface
    interface Interrupt {
        void cancel(Object entity) throws ReflectiveOperationException;
    }
    private static final Interrupt NONE = entity -> {};

    private static final ClassValue<Interrupt> HOOK = new ClassValue<>() {
        @Override protected Interrupt computeValue(Class<?> type) {
            try {
                for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                    if (base.getName().equals("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity")) {
                        Class<?> api = Class.forName("ydmsama.hundred_years_war.main.utils.BetterCombatIntegration",
                                false, type.getClassLoader());
                        return soldier(base, api);
                    }
                }
                return ordinary(type);
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return NONE;
            }
        }
    };

    static Interrupt soldier(Class<?> base, Class<?> api) throws ReflectiveOperationException {
        Method state = base.getMethod("getBetterCombatState");
        var windup = state.getReturnType().getField("upswingTicks");
        var pending = state.getReturnType().getField("delayedUpswing");
        Method cancel = api.getMethod("cancelCurrentAttack", base);
        return mob -> {
            Object attack = state.invoke(mob);
            if (attack != null && (windup.getInt(attack) > 0 || pending.get(attack) != null)) {
                cancel.invoke(null, mob);
            }
        };
    }

    static Interrupt ordinary(Class<?> type) throws ReflectiveOperationException {
        Method cancel = type.getMethod("bettermobcombat$cancelUpswing");
        Method delayed = type.getMethod("bettermobcombat$hasDelayedUpswing");
        Method schedule = type.getMethod("bettermobcombat$setDelayedUpswing", Runnable.class);
        return mob -> {
            if (Boolean.TRUE.equals(delayed.invoke(mob))) schedule.invoke(mob, (Runnable) () -> {});
            cancel.invoke(mob);
        };
    }

    public static void cancel(Mob mob) {
        try {
            HOOK.get(mob.getClass()).cancel(mob);
        } catch (ReflectiveOperationException | LinkageError error) {
            RagdollForge.LOG.warn("Failed to interrupt optional combat animation on {}", mob.getType(), error);
        }
    }
}
