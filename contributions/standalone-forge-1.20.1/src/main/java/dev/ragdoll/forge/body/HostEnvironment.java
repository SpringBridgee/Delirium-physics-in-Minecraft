package dev.ragdoll.forge.body;

import dev.ragdoll.forge.mixin.EntityStepAccessor;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.pose.V3;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.VoxelShape;

final class HostEnvironment {
   private HostEnvironment() {
   }

   static boolean isVehicle(Entity e) {
      return e instanceof Boat || e instanceof AbstractMinecart;
   }

   static HostEnvironment.Vehicle vehicle(Entity entity) {
      AABB box = entity.getBoundingBox();
      Vec3 now = entity.getDeltaMovement();
      Vec3 displacement = entity.position().subtract(entity.xo, entity.yo, entity.zo);
      double moved = displacement.lengthSqr();
      if (moved > 1.0E-4 && moved <= 1.0) {
         now = displacement;
      }

      return new HostEnvironment.Vehicle(entity, box.getCenter(), new Vec3(box.getXsize() / 2.0, box.getYsize() / 2.0, box.getZsize() / 2.0), now.scale(20.0));
   }

   static boolean movingPlayerContact(List<double[]> players, AABB body) {
      AABB contactArea = body.inflate(0.07);

      for (double[] p : players) {
         double dx = p[6] * 0.05;
         double dz = p[8] * 0.05;
         if (!(dx * dx + dz * dz < 4.0E-4)) {
            AABB player = new AABB(p[0] - p[3], p[1] - p[4], p[2] - p[5], p[0] + p[3], p[1] + p[4], p[2] + p[5]);
            if (player.expandTowards(dx, 0.0, dz).intersects(contactArea)) {
               return true;
            }
         }
      }

      return false;
   }

   static HostEnvironment.Vehicle threat(ServerLevel level, Mob mob) {
      HostEnvironment.Vehicle closest = null;
      double distance = Double.POSITIVE_INFINITY;
      AABB bounds = mob.getBoundingBox();

      for (Entity entity : level.getEntities(mob, bounds.inflate(3.5, 0.75, 3.5), e -> e.isAlive() && isVehicle(e))) {
         HostEnvironment.Vehicle candidate = vehicle(entity);
         double d = candidate.center.distanceToSqr(bounds.getCenter());
         if (d < distance && candidate.approaching(bounds)) {
            closest = candidate;
            distance = d;
         }
      }

      return closest;
   }

   static boolean walking(Mob mob) {
      if (mob.onGround() && !mob.isInWater() && !mob.isInLava() && !mob.onClimbable() && !mob.isNoAi() && !(mob.getDeltaMovement().y > 0.1)) {
         Path path = mob.getNavigation().getPath();
         return path != null && !path.isDone() && !(mob.getDeltaMovement().horizontalDistanceSqr() < 4.0E-4) ? path.getNextNode().y == mob.getBlockY() : false;
      } else {
         return false;
      }
   }

   static double lowStepHeight(Mob mob) {
      return Math.min((double)mob.getStepHeight(), 0.6) + 1.0E-5;
   }

   static HostEnvironment.Step stepAhead(ServerLevel level, Mob mob, double x, double z) {
      Vec3 toward = new Vec3(x - mob.getX(), 0.0, z - mob.getZ());
      double distance = toward.horizontalDistance();
      if (mob.onGround() && !(distance < 0.02)) {
         Vec3 probe = toward.scale(Math.min(0.8, distance + 0.1) / distance);
         Vec3 moved = ((EntityStepAccessor)mob).activeragdoll$resolveStep(probe.add(0.0, -0.02, 0.0));
         double maxStep = lowStepHeight(mob);
         Vec3 feet = mob.position().add(moved);
         if (!(moved.y > 0.02)) {
            if (moved.subtract(probe).horizontalDistanceSqr() >= 0.0025) {
               return HostEnvironment.Step.BLOCKED;
            } else {
               AABB centre = new AABB(
                  feet.x - 0.05, feet.y, feet.z - 0.05, feet.x + 0.05, feet.y + 0.02, feet.z + 0.05
               );
               double drop = floorDistance(level, mob, centre, maxStep);
               if (drop >= maxStep) {
                  return HostEnvironment.Step.BLOCKED;
               } else {
                  return drop > 0.02 ? HostEnvironment.Step.DOWN : HostEnvironment.Step.LEVEL;
               }
            }
         } else {
            return moved.y <= maxStep && moved.horizontalDistanceSqr() > 4.0E-4 && canStandAt(level, mob, feet)
               ? HostEnvironment.Step.UP
               : HostEnvironment.Step.BLOCKED;
         }
      } else {
         return HostEnvironment.Step.BLOCKED;
      }
   }

   static boolean onStairTread(ServerLevel level, Mob mob) {
      return level.getBlockState(mob.blockPosition()).is(BlockTags.STAIRS);
   }

   static double treadHeight(ServerLevel level, Mob mob, double x, double z) {
      double height = mob.getY();
      double reach = lowStepHeight(mob);
      AABB column = new AABB(x - 0.035, height - reach - 0.08, z - 0.035, x + 0.035, height + reach + 0.01, z + 0.035);
      double top = Double.NEGATIVE_INFINITY;

      for (VoxelShape shape : level.getBlockCollisions(mob, column)) {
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
      return level.noCollision(mob, box) && solidBetween(level, mob, feet.add(0.0, 0.05, 0.0), feet.add(0.0, -0.3, 0.0));
   }

   static Vec3 standingSpot(ServerLevel level, Mob mob, Vec3 hips) {
      AABB area = new AABB(hips.add(-0.45, -0.95, -0.45), hips.add(0.45, 0.22, 0.45));
      Vec3 nearest = null;
      double nearestDistance = Double.POSITIVE_INFINITY;

      for (VoxelShape shape : level.getBlockCollisions(mob, area)) {
         for (AABB block : shape.toAabbs()) {
            if (!(block.maxY > hips.y + 0.2)) {
               double marginX = Math.min(0.1, block.getXsize() / 2.0);
               double marginZ = Math.min(0.1, block.getZsize() / 2.0);
               Vec3 spot = new Vec3(
                  Mth.clamp(hips.x, block.minX + marginX, block.maxX - marginX),
                  block.maxY,
                  Mth.clamp(hips.z, block.minZ + marginZ, block.maxZ - marginZ)
               );
               double distance = hips.distanceToSqr(spot);
               if (distance < nearestDistance && canStandAt(level, mob, spot)) {
                  nearest = spot;
                  nearestDistance = distance;
               }
            }
         }
      }

      return nearest;
   }

   static boolean canStandAt(ServerLevel level, Mob mob, Vec3 feet) {
      AABB box = mob.getBoundingBox().move(feet.subtract(mob.position()));
      return floorDistance(level, mob, box, 0.08) < 0.08 && !level.getBlockCollisions(mob, box.deflate(0.01)).iterator().hasNext();
   }

   static boolean nearLanding(ServerLevel level, Mob mob, Vec3 feet, double depth) {
      AABB footprint = mob.getBoundingBox().move(feet.add(0.0, 0.15, 0.0).subtract(mob.position()));
      return floorDistance(level, mob, footprint, depth + 0.15) < depth + 0.15;
   }

   static double floorDistance(ServerLevel level, Mob mob, AABB footprint, double depth) {
      double feet = footprint.minY;
      AABB column = new AABB(footprint.minX, feet - depth, footprint.minZ, footprint.maxX, feet + 0.02, footprint.maxZ);
      double distance = depth;

      for (VoxelShape shape : level.getBlockCollisions(mob, column)) {
         for (AABB block : shape.toAabbs()) {
            if (block.maxY <= feet + 0.02
               && block.maxX > column.minX
               && block.minX < column.maxX
               && block.maxZ > column.minZ
               && block.minZ < column.maxZ) {
               distance = Math.min(distance, Math.max(0.0, feet - block.maxY));
            }
         }
      }

      return distance;
   }

   private static boolean solidBetween(ServerLevel level, Mob mob, Vec3 from, Vec3 to) {
      return level.clip(new ClipContext(from, to, Block.COLLIDER, Fluid.NONE, mob)).getType() == Type.BLOCK;
   }

   static HostEnvironment.HandSupport handSupport(ServerLevel level, Mob mob, NmBody body) {
      Vec3 motion = vector(body.motionMc()).multiply(1.0, 0.0, 1.0);
      if (motion.horizontalDistanceSqr() < 0.09) {
         return null;
      } else {
         Vec3 direction = motion.normalize();
         HostEnvironment.HandSupport best = null;
         double closest = 0.34809999999999997;

         for (boolean left : new boolean[]{true, false}) {
            Vec3 shoulder = vector(body.shoulderMc(left));
            AABB vicinity = new AABB(shoulder, shoulder).inflate(0.65);

            for (VoxelShape shape : level.getBlockCollisions(mob, vicinity)) {
               for (AABB block : shape.toAabbs()) {
                  double y = Mth.clamp(shoulder.y - 0.1, block.minY + 0.02, block.maxY - 0.02);
                  double x = Mth.clamp(shoulder.x + direction.x * 0.18, block.minX + 0.02, block.maxX - 0.02);
                  double z = Mth.clamp(shoulder.z + direction.z * 0.18, block.minZ + 0.02, block.maxZ - 0.02);
                  Vec3[] normals = new Vec3[]{
                     new Vec3(-1.0, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, -1.0), new Vec3(0.0, 0.0, 1.0), new Vec3(0.0, 1.0, 0.0)
                  };
                  Vec3[] points = new Vec3[]{
                     new Vec3(block.minX, y, z),
                     new Vec3(block.maxX, y, z),
                     new Vec3(x, y, block.minZ),
                     new Vec3(x, y, block.maxZ),
                     new Vec3(x, block.maxY, z)
                  };

                  for (int face = 0; face < points.length; face++) {
                     Vec3 point = points[face];
                     Vec3 normal = normals[face];
                     Vec3 offset = point.subtract(shoulder);
                     double distance = offset.lengthSqr();
                     if (!(distance >= closest)
                        && !(offset.dot(normal) > -0.035)
                        && !(offset.dot(direction) < 0.035)
                        && (normal.y != 0.0 || !(normal.dot(direction) > -0.35))) {
                        BlockHitResult hit = level.clip(new ClipContext(shoulder, point.subtract(normal.scale(0.025)), Block.COLLIDER, Fluid.NONE, mob));
                        if (hit.getType() == Type.BLOCK && !(hit.getLocation().distanceToSqr(point) > 0.007)) {
                           best = new HostEnvironment.HandSupport(point, normal, left);
                           closest = distance;
                        }
                     }
                  }
               }
            }
         }

         return best;
      }
   }

   static HostEnvironment.Ledge ledge(ServerLevel level, Mob mob, Vec3 shoulder) {
      AABB area = new AABB(shoulder, shoulder).inflate(0.9, 0.7, 0.9);
      HostEnvironment.Ledge closest = null;
      double distance = 0.6723999999999999;

      for (VoxelShape shape : level.getBlockCollisions(mob, area)) {
         for (AABB block : shape.toAabbs()) {
            if (!(block.maxY < shoulder.y - 0.46) && !(block.maxY > shoulder.y + 0.66)) {
               for (int axis = 0; axis < 2; axis++) {
                  double alongMin = axis == 0 ? block.minZ : block.minX;
                  double alongMax = axis == 0 ? block.maxZ : block.maxX;
                  if (!(alongMax - alongMin < 0.45)) {
                     double along = Mth.clamp(axis == 0 ? shoulder.z : shoulder.x, alongMin + 0.22, alongMax - 0.22);

                     for (int sign : new int[]{-1, 1}) {
                        double face = axis == 0 ? (sign < 0 ? block.minX : block.maxX) : (sign < 0 ? block.minZ : block.maxZ);
                        Vec3 normal = axis == 0 ? new Vec3(sign, 0.0, 0.0) : new Vec3(0.0, 0.0, sign);
                        Vec3 edge = axis == 0 ? new Vec3(face, block.maxY, along) : new Vec3(along, block.maxY, face);
                        double clearance = shoulder.subtract(edge).dot(normal);
                        if (!(clearance < 0.12) && !(clearance > 0.77)) {
                           double d = shoulder.distanceToSqr(edge);
                           if (!(d >= distance)) {
                              Vec3 outside = edge.add(normal.scale(0.16));
                              Vec3 inside = edge.subtract(normal.scale(0.16));
                              if (!solidBetween(level, mob, outside.add(0.0, 0.1, 0.0), outside.add(0.0, -0.75, 0.0))
                                 && !solidBetween(level, mob, inside.add(0.0, 0.35, 0.0), inside.add(0.0, 0.06, 0.0))) {
                                 Vec3 across = new Vec3(-normal.z, 0.0, normal.x).scale(0.2);
                                 closest = new HostEnvironment.Ledge(edge.add(across), edge.subtract(across), normal);
                                 distance = d;
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      return closest;
   }

   static double[] xyz(Vec3 v) {
      return new double[]{v.x, v.y, v.z};
   }

   static Vec3 vector(double[] v) {
      return new Vec3(v[0], v[1], v[2]);
   }

   static V3 v3(Vec3 v) {
      return new V3(v.x, v.y, v.z);
   }

   record HandSupport(Vec3 point, Vec3 normal, boolean left) {
      boolean remains(ServerLevel level, Mob mob) {
         return HostEnvironment.solidBetween(level, mob, this.point.add(this.normal.scale(0.08)), this.point.subtract(this.normal.scale(0.08)));
      }
   }

   record Ledge(Vec3 left, Vec3 right, Vec3 outward) {
      Vec3 centre() {
         return this.left.lerp(this.right, 0.5);
      }

      Vec3 keepOutside(Vec3 feet, double margin) {
         double clearance = margin - feet.subtract(this.left).dot(this.outward);
         return feet.add(this.outward.scale(Math.max(0.0, clearance)));
      }

      boolean remains(ServerLevel level, Mob mob) {
         Vec3 inside = this.left.subtract(this.outward.scale(0.12));
         return HostEnvironment.solidBetween(level, mob, inside.add(0.0, 0.1, 0.0), inside.add(0.0, -0.18, 0.0));
      }
   }

   static enum Step {
      UP,
      DOWN,
      LEVEL,
      BLOCKED;
   }

   record Vehicle(Entity entity, Vec3 center, Vec3 half, Vec3 velocity) {
      double[] mover() {
         Vec3 swept = this.center.add(this.velocity.multiply(1.0, 0.0, 1.0).normalize().scale(Math.min(0.36, this.velocity.horizontalDistance() * 0.05)));
         return new double[]{
            swept.x,
            swept.y,
            swept.z,
            this.half.x,
            this.half.y,
            this.half.z,
            this.velocity.x,
            this.velocity.y,
            this.velocity.z
         };
      }

      boolean playerDriven() {
         return this.entity.getFirstPassenger() instanceof Player;
      }

      boolean approaching(AABB mob) {
         Vec3 toward = mob.getCenter().subtract(this.center).multiply(1.0, 0.0, 1.0);
         if (!(this.velocity.horizontalDistanceSqr() < 9.0) && !(this.velocity.dot(toward) <= 0.0)) {
            AABB path = mob.inflate(this.half.x + 0.07, this.half.y, this.half.z + 0.07);
            return path.contains(this.center) || path.clip(this.center, this.center.add(this.velocity.scale(0.3))).isPresent();
         } else {
            return false;
         }
      }
   }
}
