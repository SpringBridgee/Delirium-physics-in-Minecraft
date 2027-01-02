package dev.ragdoll.forge.client;

import dev.ragdoll.pose.PoseBuffer;
import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Client copies of living-body poses streamed by the server, keyed by entity id. */
public final class ClientBodies {
    private ClientBodies() {}

    /** State may arrive before the entity's spawn packet. */
    private static final int SPAWN_GRACE_TICKS = 10;

    public static final class Pose extends PoseBuffer {
        private Pose(double[] first) { super(first); }

        int missingTicks;
        boolean combatAllowed;
        int shotAge = -1;
        int swingStarted = -1;
        private int lastSwingTime = -1;
        private boolean freshCombatState;

        void tickCombat(LivingEntity entity) {
            if (!freshCombatState && shotAge >= 0) shotAge = shotAge < Byte.MAX_VALUE ? shotAge + 1 : -1;
            freshCombatState = false;
            int swingTime = entity.swinging ? entity.swingTime : -1;
            if (!combatAllowed) {
                swingStarted = -1;
            } else if (swingTime >= 0 && (lastSwingTime < 0 || swingTime < lastSwingTime)) {
                swingStarted = entity.tickCount - swingTime;
            }
            lastSwingTime = swingTime;
        }
    }

    private static final Map<Integer, Pose> POSES = new HashMap<>();
    private static final Map<Integer, AnimationFrames.Gait> GAITS = new HashMap<>();
    private static final Map<Integer, Integer> SEVERED = new HashMap<>();

    static void receiveGait(int entityId, AnimationFrames.Gait gait) { GAITS.put(entityId, gait); }
    static AnimationFrames.Gait gait(int entityId) { return GAITS.get(entityId); }

    public static void receive(int entityId, double[] state, boolean combatAllowed, int shotAge) {
        Pose p = POSES.get(entityId);
        if (p == null) {
            p = new Pose(state);
            POSES.put(entityId, p);
        } else p.receive(state);
        p.combatAllowed = combatAllowed;
        p.shotAge = shotAge;
        p.freshCombatState = true;
        if (!combatAllowed) p.swingStarted = -1;
        p.missingTicks = 0;
    }

    public static Pose get(int entityId) {
        return POSES.get(entityId);
    }

    public static void tick(ClientLevel level) {
        Iterator<Map.Entry<Integer, Pose>> it = POSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Pose> entry = it.next();
            Pose p = entry.getValue();
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null) {
                if (++p.missingTicks > SPAWN_GRACE_TICKS) {
                    it.remove();
                    GAITS.remove(entry.getKey());
                    SEVERED.remove(entry.getKey());
                }
                continue;
            }
            if (entity instanceof RagdollEntity corpse) {
                // A sleeping corpse may never send a second packet. Never overwrite a newer direct update.
                if (!corpse.hasState()) corpse.receiveState(p.latest(), severed(entry.getKey()));
                it.remove();
                continue;
            }
            p.missingTicks = 0;
            p.advance();
            if (entity instanceof LivingEntity living) p.tickCombat(living);
        }
    }

    public static void remove(int entityId) {
        POSES.remove(entityId);
        GAITS.remove(entityId);
        SEVERED.remove(entityId);
    }

    public static void clear() {
        POSES.clear();
        GAITS.clear();
        SEVERED.clear();
    }

    public static int severed(int id) { return SEVERED.getOrDefault(id, 0); }

    static void setSevered(int id, int mask) {
        if (mask == 0) SEVERED.remove(id);
        else SEVERED.put(id, mask);
    }
}
