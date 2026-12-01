package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Shared helpers: block collision around a body, network sync of the render boxes. */
public final class BodyIO {
    private static final Map<Entity, Net.State> SENT = new WeakHashMap<>();

    private BodyIO() {}

    /** Solid block boxes around a point (the static level the NM body collides with). */
    public static List<double[]> collectTerrain(Level level, double[] center) {
        return collectTerrain(level, terrainAround(center));
    }

    /** Refresh every tick while falling fast, including after a living body becomes a corpse. */
    public static void refreshTerrain(Level level, NmBody body, boolean refreshMesh) {
        double[] motion = body.motionMc();
        boolean falling = body.needsFallTerrain(motion[1]);
        if (!refreshMesh && !falling) return;
        AABB query = terrainAround(body.hipsMc());
        if (falling) {
            query = query.expandTowards(Mth.clamp(motion[0] * NmBody.DT, -6, 6),
                    Mth.clamp(motion[1] * NmBody.DT, -12, 0),
                    Mth.clamp(motion[2] * NmBody.DT, -6, 6));
        }
        List<double[]> terrain = collectTerrain(level, query);
        body.setTerrain(terrain);
        body.setFallTerrain(terrain, motion);
    }

    private static AABB terrainAround(double[] center) {
        return new AABB(center[0] - 3, center[1] - 2.5, center[2] - 3, center[0] + 3, center[1] + 3, center[2] + 3);
    }

    private static List<double[]> collectTerrain(Level level, AABB query) {
        List<double[]> out = new ArrayList<>();
        for (VoxelShape shape : level.getBlockCollisions(null, query)) {
            for (AABB b : shape.toAabbs()) out.add(new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
        }
        return out;
    }

    /** Render state (7 doubles per box) to everyone tracking the entity: they draw it from this. */
    public static void sendState(Entity entity, double[] state) {
        sendState(entity, state, false, -1);
    }

    static void sendState(Entity entity, double[] state, boolean combatAllowed, int shotAge) {
        int mask = entity.getPersistentData().getInt(Dismemberment.KEY);
        if (SENT.get(entity) != null && SENT.get(entity).severed() == mask && PoseUpdates.identical(SENT.get(entity), state, combatAllowed, shotAge)) return;
        Net.State snapshot = new Net.State(entity.getId(), state.clone(), combatAllowed, shotAge, mask);
        SENT.put(entity, snapshot);
        Net.toTracking(entity, snapshot);
    }

    public static void sendState(int entityId, double[] state, ServerPlayer player) {
        sendState(entityId, state, player, false, -1);
    }

    static void sendState(int entityId, double[] state, ServerPlayer player, boolean combatAllowed, int shotAge) {
        Net.toPlayer(player, new Net.State(entityId, state.clone(), combatAllowed, shotAge, player.level().getEntity(entityId) == null ? 0 : player.level().getEntity(entityId).getPersistentData().getInt(Dismemberment.KEY)));
    }

    /** Tells the players to draw the entity with its own animations again. */
    public static void sendDrop(Entity entity) {
        SENT.remove(entity);
        Net.toTracking(entity, new Net.Drop(entity.getId()));
    }

    /** Axis aligned bounds of the render boxes. */
    public static AABB bounds(double[] state) {
        return bounds(state, BipedSize.ADULT);
    }

    public static AABB bounds(double[] state, BipedSize size) {
        return bounds(state, size, 0, Skeleton.PARTS);
    }

    static AABB partBounds(double[] state, BipedSize size, int part) {
        return bounds(state, size, part, part + 1);
    }

    private static AABB bounds(double[] state, BipedSize size, int first, int end) {
        double minX = 1e18, minY = 1e18, minZ = 1e18;
        double maxX = -1e18, maxY = -1e18, maxZ = -1e18;
        for (int part = first; part < end; part++) {
            int offset = part * 7;
            double qx = state[offset + 3], qy = state[offset + 4], qz = state[offset + 5], qw = state[offset + 6];
            double scale = size.part(part);
            for (double[] bind : Skeleton.BIND[part]) {
                double x = bind[0] * scale, y = bind[1] * scale, z = bind[2] * scale;
                double tx = (qy * z - qz * y) * 2, ty = (qz * x - qx * z) * 2, tz = (qx * y - qy * x) * 2;
                double wx = state[offset] + ((x + tx * qw) + (qy * tz - qz * ty));
                double wy = state[offset + 1] + ((y + ty * qw) + (qz * tx - qx * tz));
                double wz = state[offset + 2] + ((z + tz * qw) + (qx * ty - qy * tx));
                minX = Math.min(minX, wx);
                minY = Math.min(minY, wy);
                minZ = Math.min(minZ, wz);
                maxX = Math.max(maxX, wx);
                maxY = Math.max(maxY, wy);
                maxZ = Math.max(maxZ, wz);
            }
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
