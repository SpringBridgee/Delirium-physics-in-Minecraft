package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.Wounds;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.entity.CowBodyEntity;
import dev.ragdoll.forge.body.CowParts;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.function.Predicate;

public final class MeleePicking {
    private MeleePicking() {}

    private static PoseSource pose(Entity entity) {
        if (entity instanceof RagdollEntity ragdoll) return ragdoll.hasState() ? ragdoll : null;
        return ClientBodies.get(entity.getId());
    }

    public static boolean hasPose(Entity entity) {
        return pose(entity) != null || (entity instanceof CowBodyEntity cow && cow.isCorpse())
                || CowBodyEntity.attached(entity) != null;
    }

    public static EntityHitResult pick(Entity viewer, Vec3 from, Vec3 to, AABB area, Predicate<Entity> pickable,
                                       double distanceSq, float partialTick) {
        EntityHitResult closest = ProjectileUtil.getEntityHitResult(viewer, from, to, area,
                target -> pickable.test(target) && !hasPose(target), distanceSq);
        if (closest != null) distanceSq = Math.min(distanceSq, from.distanceToSqr(closest.getLocation()));
        if (distanceSq <= 0) return closest;

        Vec3 end = from.add(to.subtract(from).normalize().scale(Math.sqrt(distanceSq)));
        // A prone mob's legs can leave the spatial query around its upright entity box.
        for (Entity target : viewer.level().getEntities(viewer, new AABB(from, end).inflate(2),
                candidate -> pickable.test(candidate) && candidate.getRootVehicle() != viewer.getRootVehicle())) {
            var cow = CowBodyEntity.targetPose(target, partialTick);
            if (cow != null) {
                var hit = CowParts.trace(cow, from, end);
                if (hit != null && from.distanceToSqr(hit.point()) < distanceSq) {
                    closest = new EntityHitResult(target, hit.point());
                    distanceSq = from.distanceToSqr(hit.point());
                }
                continue;
            }
            PoseSource pose = pose(target);
            if (pose == null) continue;
            var hit = Wounds.entry(snapshot(pose, partialTick), from, end, HostTypes.size(target));
            if (hit == null) continue;
            double[] point = hit.world();
            Vec3 at = new Vec3(point[0], point[1], point[2]);
            double distance = from.distanceToSqr(at);
            if (distance < distanceSq) {
                closest = new EntityHitResult(target, at);
                distanceSq = distance;
            }
        }
        return closest;
    }

    private static double[] snapshot(PoseSource pose, float partialTick) {
        double[] state = new double[Skeleton.PARTS * 7];
        double[] position = new double[3];
        Quaternionf rotation = new Quaternionf();
        for (int part = 0; part < Skeleton.PARTS; part++) {
            pose.lerpPart(part, partialTick, position, rotation);
            int offset = part * 7;
            System.arraycopy(position, 0, state, offset, 3);
            state[offset + 3] = rotation.x;
            state[offset + 4] = rotation.y;
            state[offset + 5] = rotation.z;
            state[offset + 6] = rotation.w;
        }
        return state;
    }
}
