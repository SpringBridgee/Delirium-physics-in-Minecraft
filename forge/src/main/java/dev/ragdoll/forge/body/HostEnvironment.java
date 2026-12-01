package dev.ragdoll.forge.body;

import dev.ragdoll.forge.mixin.EntityStepAccessor;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.V3;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class HostEnvironment {
    private HostEnvironment() {}

    record Vehicle(Entity entity, Vec3 center, Vec3 half, Vec3 velocity) {
        double[] mover() {
            // Sweep ahead of the vanilla box, which stops against the mob's wider upright hitbox.
            Vec3 swept = center.add(velocity.multiply(1, 0, 1).normalize()
                    .scale(Math.min(0.36, velocity.horizontalDistance() * 0.05)));
            return new double[]{swept.x, swept.y, swept.z, half.x, half.y, half.z,
                    velocity.x, velocity.y, velocity.z};
        }

        boolean playerDriven() { return entity.getFirstPassenger() instanceof Player; }

        boolean approaching(AABB mob) {
            Vec3 toward = mob.getCenter().subtract(center).multiply(1, 0, 1);
            if (velocity.horizontalDistanceSqr() < 9 || velocity.dot(toward) <= 0) return false;
            AABB path = mob.inflate(half.x + 0.07, half.y, half.z + 0.07);
            return path.contains(center) || path.clip(center, center.add(velocity.scale(0.30))).isPresent();
        }
    }

    static boolean isVehicle(Entity e) {
        return e instanceof Boat || e instanceof AbstractMinecart;
    }

    static Vehicle vehicle(Entity entity) {
        AABB box = entity.getBoundingBox();
        Vec3 now = entity.getDeltaMovement();
        Vec3 displacement = entity.position().subtract(entity.xo, entity.yo, entity.zo);
        // Rail travel is capped independently of the cart's reported velocity. It can also lose
        // that velocity entirely in the tick when Minecraft stops it against another entity.
        double moved = displacement.lengthSqr();
        if (moved > 0.0001 && moved <= 1.0) now = displacement;
        return new Vehicle(entity, box.getCenter(), new Vec3(box.getXsize() / 2, box.getYsize() / 2, box.getZsize() / 2),
                now.scale(20));
    }

    /** Let the physical root follow a nearby moving box while its push is still being resolved. */
    static boolean movingPlayerContact(List<double[]> players, AABB body) {
        AABB contactArea = body.inflate(0.07);
        for (double[] p : players) {
            double dx = p[6] * 0.05, dz = p[8] * 0.05;
            if (dx * dx + dz * dz < 0.0004) continue;
            AABB player = new AABB(p[0] - p[3], p[1] - p[4], p[2] - p[5],
                    p[0] + p[3], p[1] + p[4], p[2] + p[5]);
            if (player.expandTowards(dx, 0, dz).intersects(contactArea)) return true;
        }
        return false;
    }

    static Vehicle threat(ServerLevel level, Mob mob) {
        Vehicle closest = null;
        double distance = Double.POSITIVE_INFINITY;
        AABB bounds = mob.getBoundingBox();
        for (Entity entity : level.getEntities(mob, bounds.inflate(3.5, 0.75, 3.5),
                e -> e.isAlive() && isVehicle(e))) {
            Vehicle candidate = vehicle(entity);
            double d = candidate.center.distanceToSqr(bounds.getCenter());
            if (d < distance && candidate.approaching(bounds)) {
                closest = candidate;
                distance = d;
            }
        }
        return closest;
    }

    /** The level-ground case where physics can drive the root position. */
    static boolean walking(Mob mob) {
        return mob.getDeltaMovement().horizontalDistanceSqr() >= 0.0004 && walkablePath(mob);
    }

    static boolean walkablePath(Mob mob) {
        if (!mob.onGround() || mob.isInWater() || mob.isInLava() || mob.onClimbable()
                || mob.isNoAi() || mob.getDeltaMovement().y > 0.10) return false;
        Path path = mob.getNavigation().getPath();
        return path != null && !path.isDone() && path.getNextNode().y == mob.getBlockY();
    }

    static double lowStepHeight(Mob mob) {
        return Math.min(mob.getStepHeight(), 0.6) + 1e-5;
    }

    enum Step {
        UP, DOWN, BALANCE_UP, BALANCE_DOWN, LEVEL, BLOCKED;

        boolean rises() { return this == UP || this == BALANCE_UP; }
    }

    static Step stepAhead(ServerLevel level, Mob mob, double x, double z) {
        Vec3 toward = new Vec3(x - mob.getX(), 0, z - mob.getZ());
        double distance = toward.horizontalDistance();
        if (!mob.onGround() || distance < 0.02) return Step.BLOCKED;
        Vec3 probe = toward.scale(Math.min(0.8, distance + 0.10) / distance);
        Vec3 moved = ((EntityStepAccessor) mob).activeragdoll$resolveStep(probe.add(0, -0.02, 0));
        double maxStep = lowStepHeight(mob);
        double bodyScale = (mob.isBaby() ? BipedSize.BABY : BipedSize.ADULT).body;
        Vec3 feet = mob.position().add(moved);
        if (moved.y > 0.02) {
            return moved.y <= maxStep && moved.horizontalDistanceSqr() > 0.0004 && canStandAt(level, mob, feet)
                    ? (NmBody.canBalanceStep(moved.y, bodyScale) ? Step.BALANCE_UP : Step.UP) : Step.BLOCKED;
        }
        if (moved.subtract(probe).horizontalDistanceSqr() >= 0.0025) return Step.BLOCKED;
        // Check near the centre so an overlap with the old tread at the back of the hitbox doesn't hide a drop.
        AABB centre = new AABB(feet.x - 0.05, feet.y, feet.z - 0.05, feet.x + 0.05, feet.y + 0.02, feet.z + 0.05);
        double drop = floorDistance(level, mob, centre, maxStep);
        if (drop >= maxStep) return Step.BLOCKED;
        if (drop <= 0.02) return Step.LEVEL;
        return NmBody.canBalanceStep(-drop, bodyScale) ? Step.BALANCE_DOWN : Step.DOWN;
    }

    static boolean onStairTread(ServerLevel level, Mob mob) {
        return level.getBlockState(mob.blockPosition()).is(BlockTags.STAIRS);
    }

    static float stairPace(ServerLevel level, Mob mob, double wantedX, double wantedZ, boolean guided) {
        Vec3 forward = new Vec3(wantedX - mob.getX(), 0, wantedZ - mob.getZ()).normalize();
        if (forward.lengthSqr() < 0.5) return guided ? 0.82f : 1;
        Vec3 pos = mob.position();
        BlockPos ahead = BlockPos.containing(pos.add(forward.scale(0.70)));
        if (!guided && !onStairTread(level, mob) && !level.getBlockState(mob.blockPosition().below()).is(BlockTags.STAIRS)
                && !level.getBlockState(ahead).is(BlockTags.STAIRS) && !level.getBlockState(ahead.below()).is(BlockTags.STAIRS)) {
            return 1;
        }
        float pace = guided ? 0.82f : 1;
        AABB lane = mob.getBoundingBox().expandTowards(forward).inflate(0.12, 0.54, 0.12);
        for (Mob leader : level.getEntitiesOfClass(Mob.class, lane,
                entity -> entity != mob && entity.isAlive() && BodyManager.isHost(entity))) {
            Vec3 offset = leader.position().subtract(pos);
            double aheadDistance = offset.dot(forward);
            double sideways = Math.abs(offset.x * forward.z - offset.z * forward.x);
            double width = (mob.getBbWidth() + leader.getBbWidth()) * 0.5;
            if (aheadDistance < 0.06 || aheadDistance > 1.15 || sideways > width + 0.04 || Math.abs(offset.y) > 0.65) continue;
            var path = leader.getNavigation().getPath();
            if (path != null && !path.isDone()) {
                Vec3 heading = path.getNextEntityPos(leader).subtract(leader.position()).multiply(1, 0, 1).normalize();
                if (heading.dot(forward) < -0.2) continue;
            }
            pace = Math.min(pace, (float) Mth.clamp((aheadDistance - width * 0.72) / 0.52, 0.38, 1));
        }
        return pace;
    }

    static double treadHeight(ServerLevel level, Mob mob, double x, double z) {
        double height = mob.getY(), reach = lowStepHeight(mob);
        AABB column = new AABB(x - 0.035, height - reach - 0.08, z - 0.035,
                x + 0.035, height + reach + 0.01, z + 0.035);
        double top = Double.NEGATIVE_INFINITY;
        for (var shape : level.getBlockCollisions(mob, column)) {
            for (AABB block : shape.toAabbs()) {
                if (block.maxY <= height + reach && block.maxY >= height - reach - 0.08) {
                    top = Math.max(top, block.maxY);
                }
            }
        }
        return top;
    }

    static boolean safeWalk(ServerLevel level, Mob mob, Vec3 feet) {
        AABB box = mob.getBoundingBox().move(feet.subtract(mob.position())).deflate(0.02);
        return level.noCollision(mob, box)
                && solidBetween(level, mob, feet.add(0, 0.05, 0), feet.add(0, -0.30, 0));
    }

    static Vec3 standingSpot(ServerLevel level, Mob mob, Vec3 hips) {
        double scale = (mob.isBaby() ? BipedSize.BABY : BipedSize.ADULT).body;
        AABB area = new AABB(hips.add(-0.45, -0.95 * scale, -0.45), hips.add(0.45, 0.22 * scale, 0.45));
        Vec3 nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (var shape : level.getBlockCollisions(mob, area)) {
            for (AABB block : shape.toAabbs()) {
                if (block.maxY > hips.y + 0.20 * scale) continue;
                double marginX = Math.min(0.10, block.getXsize() / 2);
                double marginZ = Math.min(0.10, block.getZsize() / 2);
                Vec3 spot = new Vec3(Mth.clamp(hips.x, block.minX + marginX, block.maxX - marginX), block.maxY,
                        Mth.clamp(hips.z, block.minZ + marginZ, block.maxZ - marginZ));
                double distance = hips.distanceToSqr(spot);
                if (distance < nearestDistance && canStandAt(level, mob, spot)) {
                    nearest = spot;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    static boolean canStandAt(ServerLevel level, Mob mob, Vec3 feet) {
        AABB box = mob.getBoundingBox().move(feet.subtract(mob.position()));
        return floorDistance(level, mob, box, 0.08) < 0.08
                && !level.getBlockCollisions(mob, box.deflate(0.01)).iterator().hasNext();
    }

    static boolean nearLanding(ServerLevel level, Mob mob, Vec3 feet, double depth) {
        AABB footprint = mob.getBoundingBox().move(feet.add(0, 0.15, 0).subtract(mob.position()));
        return floorDistance(level, mob, footprint, depth + 0.15) < depth + 0.15;
    }

    static double floorDistance(ServerLevel level, Mob mob, AABB footprint, double depth) {
        double feet = footprint.minY;
        AABB column = new AABB(footprint.minX, feet - depth, footprint.minZ,
                footprint.maxX, feet + 0.02, footprint.maxZ);
        double distance = depth;
        for (var shape : level.getBlockCollisions(mob, column)) {
            for (AABB block : shape.toAabbs()) {
                if (block.maxY <= feet + 0.02 && block.maxX > column.minX && block.minX < column.maxX
                        && block.maxZ > column.minZ && block.minZ < column.maxZ) {
                    distance = Math.min(distance, Math.max(0, feet - block.maxY));
                }
            }
        }
        return distance;
    }

    private static boolean solidBetween(ServerLevel level, Mob mob, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.BLOCK;
    }

    record HandSupport(Vec3 point, Vec3 normal, boolean left) {
        boolean remains(ServerLevel level, Mob mob) {
            return solidBetween(level, mob, point.add(normal.scale(0.08)), point.subtract(normal.scale(0.08)));
        }
    }

    /** Pick a reachable face the stagger is carrying one of the shoulders towards. */
    static HandSupport handSupport(ServerLevel level, Mob mob, NmBody body) {
        Vec3 motion = vector(body.motionMc()).multiply(1, 0, 1);
        if (motion.horizontalDistanceSqr() < 0.09) return null;
        Vec3 direction = motion.normalize();
        HandSupport best = null;
        double closest = 0.59 * 0.59;
        for (boolean left : new boolean[]{true, false}) {
            Vec3 shoulder = vector(body.shoulderMc(left));
            AABB vicinity = new AABB(shoulder, shoulder).inflate(0.65);
            for (var shape : level.getBlockCollisions(mob, vicinity)) {
                for (AABB block : shape.toAabbs()) {
                    double y = Mth.clamp(shoulder.y - 0.10, block.minY + 0.02, block.maxY - 0.02);
                    double x = Mth.clamp(shoulder.x + direction.x * 0.18, block.minX + 0.02, block.maxX - 0.02);
                    double z = Mth.clamp(shoulder.z + direction.z * 0.18, block.minZ + 0.02, block.maxZ - 0.02);
                    Vec3[] normals = {new Vec3(-1, 0, 0), new Vec3(1, 0, 0),
                            new Vec3(0, 0, -1), new Vec3(0, 0, 1), new Vec3(0, 1, 0)};
                    Vec3[] points = {new Vec3(block.minX, y, z), new Vec3(block.maxX, y, z),
                            new Vec3(x, y, block.minZ), new Vec3(x, y, block.maxZ), new Vec3(x, block.maxY, z)};
                    for (int face = 0; face < points.length; face++) {
                        Vec3 point = points[face], normal = normals[face], offset = point.subtract(shoulder);
                        double distance = offset.lengthSqr();
                        if (distance >= closest || offset.dot(normal) > -0.035 || offset.dot(direction) < 0.035) continue;
                        if (normal.y == 0 && normal.dot(direction) > -0.35) continue;
                        var hit = level.clip(new ClipContext(shoulder, point.subtract(normal.scale(0.025)),
                                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
                        if (hit.getType() != HitResult.Type.BLOCK || hit.getLocation().distanceToSqr(point) > 0.007) continue;
                        best = new HandSupport(point, normal, left);
                        closest = distance;
                    }
                }
            }
        }
        return best;
    }

    record Ledge(Vec3 left, Vec3 right, Vec3 outward) {
        Vec3 centre() { return left.lerp(right, 0.5); }

        Vec3 keepOutside(Vec3 feet, double margin) {
            double clearance = margin - feet.subtract(left).dot(outward);
            return feet.add(outward.scale(Math.max(0, clearance)));
        }

        boolean remains(ServerLevel level, Mob mob) {
            Vec3 inside = left.subtract(outward.scale(0.12));
            return solidBetween(level, mob, inside.add(0, 0.10, 0), inside.add(0, -0.18, 0));
        }
    }

    /** Find the top of a nearby exposed collision face, within reach of the shoulders. */
    static Ledge ledge(ServerLevel level, Mob mob, Vec3 shoulder) {
        AABB area = new AABB(shoulder, shoulder).inflate(0.9, 0.7, 0.9);
        Ledge closest = null;
        double distance = 0.82 * 0.82;
        for (var shape : level.getBlockCollisions(mob, area)) {
            for (AABB block : shape.toAabbs()) {
                if (block.maxY < shoulder.y - 0.46 || block.maxY > shoulder.y + 0.66) continue;
                for (int axis = 0; axis < 2; axis++) {
                    double alongMin = axis == 0 ? block.minZ : block.minX;
                    double alongMax = axis == 0 ? block.maxZ : block.maxX;
                    if (alongMax - alongMin < 0.45) continue;
                    double along = Mth.clamp(axis == 0 ? shoulder.z : shoulder.x, alongMin + 0.22, alongMax - 0.22);
                    for (int sign : new int[]{-1, 1}) {
                        double face = axis == 0 ? (sign < 0 ? block.minX : block.maxX) : (sign < 0 ? block.minZ : block.maxZ);
                        Vec3 normal = axis == 0 ? new Vec3(sign, 0, 0) : new Vec3(0, 0, sign);
                        Vec3 edge = axis == 0 ? new Vec3(face, block.maxY, along) : new Vec3(along, block.maxY, face);
                        double clearance = shoulder.subtract(edge).dot(normal);
                        if (clearance < 0.12 || clearance > 0.77) continue;
                        double d = shoulder.distanceToSqr(edge);
                        if (d >= distance) continue;
                        Vec3 outside = edge.add(normal.scale(0.16));
                        Vec3 inside = edge.subtract(normal.scale(0.16));
                        if (solidBetween(level, mob, outside.add(0, 0.1, 0), outside.add(0, -0.75, 0))
                                || solidBetween(level, mob, inside.add(0, 0.35, 0), inside.add(0, 0.06, 0))) continue;
                        Vec3 across = new Vec3(-normal.z, 0, normal.x).scale(0.20);
                        closest = new Ledge(edge.add(across), edge.subtract(across), normal);
                        distance = d;
                    }
                }
            }
        }
        return closest;
    }

    static double[] xyz(Vec3 v) { return new double[]{v.x, v.y, v.z}; }

    static Vec3 vector(double[] v) { return new Vec3(v[0], v[1], v[2]); }

    static V3 v3(Vec3 v) { return new V3(v.x, v.y, v.z); }
}
