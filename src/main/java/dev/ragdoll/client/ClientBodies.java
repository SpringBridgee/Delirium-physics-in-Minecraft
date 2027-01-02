package dev.ragdoll.client;

import dev.ragdoll.pose.PoseBuffer;
import dev.ragdoll.entity.RagdollEntity;
import net.minecraft.client.world.ClientWorld;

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
    }

    private static final Map<Integer, Pose> POSES = new HashMap<>();

    public static void receive(int entityId, double[] state) {
        Pose p = POSES.get(entityId);
        if (p == null) {
            p = new Pose(state);
            POSES.put(entityId, p);
        } else p.receive(state);
        p.missingTicks = 0;
    }

    public static Pose get(int entityId) {
        return POSES.get(entityId);
    }

    public static void tick(ClientWorld world) {
        Iterator<Map.Entry<Integer, Pose>> it = POSES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Pose> entry = it.next();
            Pose p = entry.getValue();
            var entity = world.getEntityById(entry.getKey());
            if (entity == null) {
                if (++p.missingTicks > SPAWN_GRACE_TICKS) {
                    it.remove();
                }
                continue;
            }
            if (entity instanceof RagdollEntity corpse) {
                // A sleeping corpse may never send a second packet. Never overwrite a newer direct update.
                if (!corpse.hasState()) corpse.receiveState(p.latest());
                it.remove();
                continue;
            }
            p.missingTicks = 0;
            p.advance();
        }
    }

    public static void remove(int entityId) {
        POSES.remove(entityId);
    }

    public static void clear() {
        POSES.clear();
    }
}
