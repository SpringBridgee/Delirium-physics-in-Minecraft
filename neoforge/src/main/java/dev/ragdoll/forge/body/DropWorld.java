package dev.ragdoll.forge.body;

import com.sun.jna.Pointer;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.nm.NmLib;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Authoritative Rapier rigid-body worlds per level, partitioned into 512-block regions
 * so float32 solver precision remains uniform across arbitrary world coordinates.
 */
final class DropWorld {
    private static final int REGION_SIZE = 512;
    private static final int REGION_HALF = 256;
    private static final double TRANSFER_LIMIT = 384.0;
    private static final double MAX_MOVER_SPEED = 24.0;
    private static final Map<ServerLevel, Map<Long, DropWorld>> LEVELS = new IdentityHashMap<>();
    private static final float[] EMPTY = {};
    private static NmLib unsupportedLibrary;

    private final NmLib lib;
    private final Pointer nativeWorld;
    private final boolean moversSupported;
    private final boolean moverFilterSupported;
    private final Vec3 origin;
    private final Map<ItemEntity, ItemPhysics.State> items = new HashMap<>();
    private final Long2ObjectOpenHashMap<Terrain> terrain = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet seen = new LongOpenHashSet();
    private final float[] snapshot = new float[20];
    private boolean mergeDirty;
    private boolean hadAwakeItems;
    private long lastMergeTick = Long.MIN_VALUE;

    private record Terrain(BlockState block, VoxelShape shape) {}

    private record Transfer(DropWorld source, ItemEntity item, ItemPhysics.State state, Vec3 center, Quaternionf rotation,
                            Vec3 linear, Vector3f angular, AABB bounds, boolean resting) {}

    private DropWorld(NmLib lib, long key, boolean moversSupported, boolean moverFilterSupported) {
        this.lib = lib;
        this.moversSupported = moversSupported;
        this.moverFilterSupported = moverFilterSupported;
        int rx = (int) (key >> 32);
        int rz = (int) key;
        this.origin = new Vec3(rx * (double) REGION_SIZE + REGION_HALF, 64, rz * (double) REGION_SIZE + REGION_HALF);
        nativeWorld = lib.nm_item_world_create();
    }

    static long regionKey(Vec3 position) {
        int rx = Math.floorDiv(Mth.floor(position.x), REGION_SIZE);
        int rz = Math.floorDiv(Mth.floor(position.z), REGION_SIZE);
        return ((long) rx << 32) | (rz & 0xffffffffL);
    }

    static DropWorld get(ServerLevel level, Vec3 position) {
        long key = regionKey(position);
        Map<Long, DropWorld> regions = LEVELS.get(level);
        DropWorld existing = regions == null ? null : regions.get(key);
        if (existing != null) return existing;
        var system = BodyManager.nm();
        if (system == null || system.lib == unsupportedLibrary) return null;
        try {
            int version = system.lib.nm_item_world_version();
            if (version >= 1) {
                var created = new DropWorld(system.lib, key, version >= 2, version >= 3);
                if (created.nativeWorld != null) {
                    LEVELS.computeIfAbsent(level, ignored -> new HashMap<>()).put(key, created);
                    return created;
                }
            }
        } catch (UnsatisfiedLinkError ignored) {
            // The optional SDK extension is absent in older installed libraries.
        }
        unsupportedLibrary = system.lib;
        RagdollForge.LOG.warn("Physical item drops require a Delirium SDK with the Rapier item-world extension");
        return null;
    }

    /** Convert Minecraft block slipperiness into Coulomb friction for Rapier. */
    static float blockFriction(BlockState block, Level level, BlockPos pos) {
        return slipperinessToFriction(block.getFriction(level, pos, null),
                block.is(BlockTags.ICE), block.is(Blocks.SLIME_BLOCK));
    }

    static float slipperinessToFriction(float slipperiness, boolean ice, boolean slime) {
        if (ice || slipperiness >= 0.95f) return 0.04f;
        if (slime) return 0.75f;
        return Mth.clamp((1.0f - slipperiness) * 1.8f, 0.04f, 0.95f);
    }

    /** Only depenetrate spawns that actually intersect solid blocks; open-air throws stay untouched. */
    static Vec3 resolveSpawnCenter(ServerLevel level, ItemPhysics.Shape shape, Vec3 center, Quaternionf rotation) {
        AABB box = ItemVolume.bounds(shape, center, rotation);
        List<AABB> hits = new ArrayList<>();
        for (VoxelShape voxel : level.getBlockCollisions(null, box)) {
            for (AABB aabb : voxel.toAabbs()) {
                if (aabb.intersects(box)) hits.add(aabb);
            }
        }
        if (hits.isEmpty()) return center;

        double maxTop = Double.NEGATIVE_INFINITY;
        for (AABB aabb : hits) maxTop = Math.max(maxTop, aabb.maxY);
        double up = maxTop - box.minY + 0.002;
        if (up > 0 && up <= Math.min(0.6, box.getYsize() + 0.05) && noBlockOverlap(level, box.move(0, up, 0))) {
            return center.add(0, up, 0);
        }

        Vec3 best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        double maxNudge = 0.5;
        for (AABB hit : hits) {
            double[] dx = {hit.minX - box.maxX - 0.002, hit.maxX - box.minX + 0.002};
            double[] dy = {hit.maxY - box.minY + 0.002};
            double[] dz = {hit.minZ - box.maxZ - 0.002, hit.maxZ - box.minZ + 0.002};
            for (double x : dx) {
                if (Math.abs(x) <= maxNudge && x * x < bestDistSq && noBlockOverlap(level, box.move(x, 0, 0))) {
                    bestDistSq = x * x;
                    best = center.add(x, 0, 0);
                }
            }
            for (double y : dy) {
                if (y > 0 && y <= maxNudge && y * y < bestDistSq && noBlockOverlap(level, box.move(0, y, 0))) {
                    bestDistSq = y * y;
                    best = center.add(0, y, 0);
                }
            }
            for (double z : dz) {
                if (Math.abs(z) <= maxNudge && z * z < bestDistSq && noBlockOverlap(level, box.move(0, 0, z))) {
                    bestDistSq = z * z;
                    best = center.add(0, 0, z);
                }
            }
        }
        return best != null ? best : center;
    }

    private static boolean noBlockOverlap(ServerLevel level, AABB box) {
        for (VoxelShape voxel : level.getBlockCollisions(null, box)) {
            for (AABB aabb : voxel.toAabbs()) {
                if (aabb.intersects(box)) return false;
            }
        }
        return true;
    }

    static ServerPlayer findThrower(ServerLevel level, ItemEntity item, AABB spawnBounds) {
        if (item.getOwner() instanceof ServerPlayer owner && owner.isAlive()
                && owner.distanceToSqr(item) < 9.0) {
            return owner;
        }
        if (item.tickCount > 2) return null;
        ServerPlayer nearest = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            if (!player.getBoundingBox().inflate(0.12).intersects(spawnBounds)) continue;
            double dist = player.distanceToSqr(item);
            if (dist < bestDist) {
                bestDist = dist;
                nearest = player;
            }
        }
        return nearest;
    }

    /** Release a player-thrown item cleanly in front of the player's body without piercing walls. */
    static Vec3 releaseThrowCenter(ServerLevel level, ServerPlayer thrower, ItemPhysics.Shape shape,
                                   Vec3 start, Vec3 velocity) {
        Vec3 horiz = new Vec3(velocity.x, 0, velocity.z);
        Vec3 dir;
        if (horiz.lengthSqr() > 1e-4) {
            dir = horiz.normalize();
        } else {
            Vec3 look = thrower.getLookAngle();
            Vec3 lookHoriz = new Vec3(look.x, 0, look.z);
            dir = lookHoriz.lengthSqr() > 1e-4 ? lookHoriz.normalize() : look.normalize();
        }
        if (dir.lengthSqr() < 1e-6) return start;
        double clearDist = 0.38 + Math.min(0.30, Math.max(shape.x(), shape.z()) * 0.5);
        Vec3 target = start.add(dir.scale(clearDist));
        var hit = level.clip(new ClipContext(start, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, thrower));
        if (hit.getType() != HitResult.Type.MISS) {
            double safe = Math.max(0.0, hit.getLocation().distanceTo(start) - 0.16);
            return start.add(dir.scale(safe));
        }
        return target;
    }

    boolean add(ItemEntity item, ItemPhysics.State state, ItemPhysics.Pose pose, Vec3 motion, Vector3f spin) {
        Vec3 center = pose.position().subtract(origin);
        var q = pose.rotation();
        float[] values = {
                (float) center.x, (float) center.y, (float) center.z, q.x, q.y, q.z, q.w,
                (float) (motion.x * 20), (float) (motion.y * 20), (float) (motion.z * 20), spin.x, spin.y, spin.z
        };
        var shape = state.shape();
        if (lib.nm_item_world_add(nativeWorld, item.getId(), values, shape.nativeParts(), shape.parts().size(),
                shape.mass(), .13f) != 0) return false;
        if (moverFilterSupported && state.ignoringMovers()) {
            lib.nm_item_world_set_mover_collision(nativeWorld, item.getId(), 0);
        }
        items.put(item, state);
        mergeDirty = true;
        return true;
    }

    static void leave(ItemEntity item) {
        if (!(item.level() instanceof ServerLevel level)) return;
        ItemPhysics.State state = ItemPhysics.state(item);
        if (state != null && state.world != null) {
            state.world.remove(item, state);
            return;
        }
        Map<Long, DropWorld> regions = LEVELS.get(level);
        if (regions == null) return;
        for (DropWorld world : regions.values()) {
            if (world.items.containsKey(item)) {
                world.remove(item, world.items.get(item));
                return;
            }
        }
    }

    void remove(ItemEntity item, ItemPhysics.State state) {
        if (items.remove(item) != null) lib.nm_item_world_remove(nativeWorld, item.getId());
        if (state != null && state.world == this) state.world = null;
    }

    Map<ItemEntity, ItemPhysics.State> items() {
        return items;
    }

    static void unload(ServerLevel level) {
        Map<Long, DropWorld> regions = LEVELS.remove(level);
        if (regions == null) return;
        for (DropWorld world : regions.values()) {
            world.items.values().forEach(state -> state.world = null);
            world.lib.nm_item_world_destroy(world.nativeWorld);
        }
    }

    static void tick(ServerLevel level) {
        Map<Long, DropWorld> regions = LEVELS.get(level);
        if (regions == null || regions.isEmpty()) return;
        long now = level.getGameTime();
        boolean shouldMerge = false;
        int totalItems = 0;
        for (DropWorld world : regions.values()) {
            totalItems += world.items.size();
            if (world.mergeDirty || (world.hadAwakeItems && now - world.lastMergeTick >= 2)
                    || now - world.lastMergeTick >= 40) {
                shouldMerge = true;
            }
        }
        if (totalItems >= 2 && shouldMerge) {
            ItemMerging.mergeLevel(level, regions.values());
            for (DropWorld world : regions.values()) {
                world.mergeDirty = false;
                world.lastMergeTick = now;
            }
        }
        // A region may already exist on the other side of a transfer. Finish every
        // solver's 50 ms step before adding any incoming bodies to its native world.
        List<Transfer> transfers = new ArrayList<>();
        for (DropWorld world : regions.values()) {
            if (!world.items.isEmpty()) world.step(level, transfers);
        }
        for (Transfer transfer : transfers) {
            if (transfer.state.world != transfer.source) continue;
            transfer.source.remove(transfer.item, transfer.state);
            if (transfer.item.isRemoved()) continue;
            DropWorld next = get(level, transfer.center);
            if (next != null && next.add(transfer.item, transfer.state,
                    new ItemPhysics.Pose(transfer.center, transfer.rotation), transfer.linear, transfer.angular)) {
                transfer.state.world = next;
            }
            transfer.state.publish(transfer.item, transfer.center, transfer.rotation, transfer.linear,
                    transfer.angular, transfer.bounds, transfer.resting);
        }
        var iterator = regions.entrySet().iterator();
        while (iterator.hasNext()) {
            DropWorld world = iterator.next().getValue();
            if (world.items.isEmpty()) {
                world.lib.nm_item_world_destroy(world.nativeWorld);
                iterator.remove();
            }
        }
        if (regions.isEmpty()) LEVELS.remove(level);
    }

    private void step(ServerLevel level, List<Transfer> transfers) {
        seen.clear();
        AABB regionBounds = null;
        Set<UUID> fallbackIgnoredPlayers = null;
        for (var entry : items.entrySet()) {
            ItemEntity item = entry.getKey();
            ItemPhysics.State state = entry.getValue();
            if (item.isRemoved()) continue;
            Vec3 position = state.center(1);
            AABB bounds = ItemVolume.bounds(state.shape(), position, state.orientation(1));
            regionBounds = regionBounds == null ? bounds : regionBounds.minmax(bounds);
            boolean ignoreMovers = state.updateMoverIgnore(level, bounds);
            if (moverFilterSupported) {
                lib.nm_item_world_set_mover_collision(nativeWorld, item.getId(), ignoreMovers ? 0 : 1);
            } else if (ignoreMovers && state.ignoredMoverPlayer() != null) {
                if (fallbackIgnoredPlayers == null) fallbackIgnoredPlayers = new HashSet<>();
                fallbackIgnoredPlayers.add(state.ignoredMoverPlayer());
            }
            var motion = item.getDeltaMovement();
            collectTerrain(level, bounds.expandTowards(motion.scale(1.5)).inflate(.19));
            var impulse = state.externalVelocity(item);
            var sample = BlockPos.containing(position.x, bounds.minY, position.z);
            var fluid = level.getFluidState(sample);
            double height = sample.getY() + fluid.getHeight(level, sample);
            if (height >= sample.getY() + .99 && level.getFluidState(sample.above()).is(fluid.getType())) height++;
            float submerged = fluid.isEmpty() ? 0 : (float) Mth.clamp((height - bounds.minY) / bounds.getYsize(), 0, 1);
            float buoyancy = item.isNoGravity() ? 1 : submerged * 1.18f;
            Vec3 dv = impulse.scale(20);
            if (submerged > 0) {
                Vec3 flow = fluid.getFlow(level, sample);
                Vec3 currentVel = state.velocity().scale(20);
                dv = dv.add(flow.scale(2.5).subtract(currentVel).scale(0.08 * submerged));
            }
            state.prepareStepTelemetry(state.velocity(), impulse.lengthSqr() > 1e-4, submerged, buoyancy);
            lib.nm_item_world_input(nativeWorld, item.getId(), (float) dv.x, (float) dv.y, (float) dv.z,
                    buoyancy, submerged * 5.0f);
        }
        var blocks = terrain.long2ObjectEntrySet().fastIterator();
        while (blocks.hasNext()) {
            long key = blocks.next().getLongKey();
            if (!seen.contains(key)) {
                lib.nm_item_world_block(nativeWorld, key, EMPTY, 0, 0, 0);
                blocks.remove();
            }
        }
        if (moversSupported) updateMovers(level, regionBounds, fallbackIgnoredPlayers);
        lib.nm_item_world_step(nativeWorld);
        boolean anyAwake = false;
        // Publishing only changes the item entity. The native world already finished the full shared step.
        for (var entry : items.entrySet()) {
            ItemEntity item = entry.getKey();
            ItemPhysics.State state = entry.getValue();
            if (item.isRemoved() || lib.nm_item_world_read(nativeWorld, item.getId(), snapshot) != 0) continue;
            Vec3 center = point(snapshot, 0).add(origin);
            var rotation = new Quaternionf(snapshot[3], snapshot[4], snapshot[5], snapshot[6]);
            Vec3 linear = point(snapshot, 7).scale(.05);
            var angular = new Vector3f(snapshot[10], snapshot[11], snapshot[12]);
            var bounds = new AABB(point(snapshot, 14).add(origin), point(snapshot, 17).add(origin));
            boolean resting = snapshot[13] > 0;
            if (!resting) anyAwake = true;
            state.emitStepSounds(level, item, center, linear, resting);
            if (Math.abs(center.x - origin.x) > TRANSFER_LIMIT || Math.abs(center.z - origin.z) > TRANSFER_LIMIT) {
                transfers.add(new Transfer(this, item, state, center, rotation, linear, angular, bounds, resting));
                continue;
            }
            state.publish(item, center, rotation, linear, angular, bounds, resting);
        }
        hadAwakeItems = anyAwake;
    }

    private void updateMovers(ServerLevel level, AABB regionBounds, Set<UUID> ignoredPlayers) {
        if (regionBounds == null) {
            lib.nm_item_world_set_movers(nativeWorld, EMPTY, 0);
            return;
        }
        AABB area = regionBounds.inflate(1.5);
        List<double[]> players = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.getBoundingBox().intersects(area)) continue;
            if (ignoredPlayers != null && ignoredPlayers.contains(p.getUUID())) continue;
            AABB b = p.getBoundingBox();
            Vec3 v = BodyManager.velocity(p).scale(20);
            Vec3 c = b.getCenter();
            players.add(new double[]{c.x, c.y, c.z, b.getXsize() / 2, b.getYsize() / 2, b.getZsize() / 2, v.x, v.y, v.z});
        }
        int count = Math.min(64, players.size());
        if (count == 0) {
            lib.nm_item_world_set_movers(nativeWorld, EMPTY, 0);
            return;
        }
        float[] boxes = new float[count * 13];
        for (int i = 0; i < count; i++) {
            double[] b = players.get(i);
            double vx = b[6], vy = b[7], vz = b[8];
            double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
            if (speed > MAX_MOVER_SPEED) {
                double scale = MAX_MOVER_SPEED / speed;
                vx *= scale;
                vy *= scale;
                vz *= scale;
            }
            int o = i * 13;
            // Sweep from start-of-tick position to current position over the 0.05s step.
            boxes[o] = (float) (b[0] - vx * 0.05 - origin.x);
            boxes[o + 1] = (float) (b[1] - vy * 0.05 - origin.y);
            boxes[o + 2] = (float) (b[2] - vz * 0.05 - origin.z);
            boxes[o + 6] = 1;
            boxes[o + 7] = (float) b[3];
            boxes[o + 8] = (float) b[4];
            boxes[o + 9] = (float) b[5];
            boxes[o + 10] = (float) vx;
            boxes[o + 11] = (float) vy;
            boxes[o + 12] = (float) vz;
        }
        lib.nm_item_world_set_movers(nativeWorld, boxes, count);
    }

    private static Vec3 point(float[] source, int start) {
        return new Vec3(source[start], source[start + 1], source[start + 2]);
    }

    private void collectTerrain(ServerLevel level, AABB search) {
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(search.minX, search.minY, search.minZ),
                BlockPos.containing(search.maxX, search.maxY, search.maxZ))) {
            long key = pos.asLong();
            if (!level.hasChunkAt(pos) || !seen.add(key)) continue;
            BlockState block = level.getBlockState(pos);
            VoxelShape shape = block.getCollisionShape(level, pos);
            Terrain old = terrain.get(key);
            if (old != null && old.block == block && old.shape == shape) continue;
            if (shape.isEmpty() && old == null) continue;
            var boxes = shape.toAabbs();
            if (old != null && old.block == block && old.shape.toAabbs().equals(boxes)) continue;
            float[] packed = new float[boxes.size() * 6];
            int i = 0;
            for (AABB box : boxes) {
                Vec3 center = box.getCenter().add(pos.getX(), pos.getY(), pos.getZ()).subtract(origin);
                packed[i++] = (float) center.x;
                packed[i++] = (float) center.y;
                packed[i++] = (float) center.z;
                packed[i++] = (float) (box.getXsize() * .5);
                packed[i++] = (float) (box.getYsize() * .5);
                packed[i++] = (float) (box.getZsize() * .5);
            }
            lib.nm_item_world_block(nativeWorld, key, packed, boxes.size(), blockFriction(block, level, pos),
                    block.is(Blocks.SLIME_BLOCK) ? .72f : .06f);
            if (boxes.isEmpty()) terrain.remove(key);
            else terrain.put(key, new Terrain(block, shape));
        }
    }

    double rayTime(ItemEntity item, Vec3 from, Vec3 to) {
        Vec3 local = from.subtract(origin), direction = to.subtract(from);
        if (direction.lengthSqr() < 1e-12) return Double.POSITIVE_INFINITY;
        return lib.nm_item_world_ray(nativeWorld, item.getId(), new float[]{
                (float) local.x, (float) local.y, (float) local.z,
                (float) direction.x, (float) direction.y, (float) direction.z});
    }
}
