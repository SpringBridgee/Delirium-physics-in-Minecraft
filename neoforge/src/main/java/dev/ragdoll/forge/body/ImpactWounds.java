package dev.ragdoll.forge.body;

import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class ImpactWounds {
    private ImpactWounds() {}

    static void terrain(Entity owner, NmBody body, NmBody.StaticImpact contact, float damage) {
        record(owner, body, body.impactRenderPart(contact.nativePart()), HostEnvironment.vector(contact.point()),
                HostEnvironment.vector(contact.normal()).scale(-1), damage, "impact");
    }

    static Wounds.Entry fall(Entity owner, NmBody body, Vec3 ground, float damage) {
        double[] pose = body.renderState();
        var hit = Wounds.nearest(pose, ground, 3, body.size(), point -> true);
        if (hit != null) record(owner, body, pose, hit.part(), ground, new Vec3(0, -1, 0), damage, "impact");
        return hit;
    }

    static void blast(Entity owner, NmBody body, Vec3 source, float damage) {
        fromSource(owner, body, source, damage, "blast");
    }

    static void vehicle(Entity owner, NmBody body, Vec3 source, float damage) {
        fromSource(owner, body, source, damage, "impact");
    }

    private static void fromSource(Entity owner, NmBody body, Vec3 source, float damage, String kind) {
        Vec3 chest = HostEnvironment.vector(body.chestMc());
        if (source == null) source = chest.add(0, .5, 0);
        Vec3 origin = source;
        double[] pose = body.renderState();
        var hit = Wounds.nearest(pose, source, 24, body.size(), point -> owner.level().clip(
                new ClipContext(origin, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner))
                .getType() == HitResult.Type.MISS);
        if (hit == null) hit = Wounds.nearest(pose, source, Double.POSITIVE_INFINITY, body.size(), point -> true);
        if (hit == null) return;
        Vec3 at = HostEnvironment.vector(hit.world());
        Vec3 normal = source.subtract(at).normalize();
        if (normal.lengthSqr() < 1e-6) normal = source.subtract(chest).normalize();
        record(owner, body, pose, hit.part(), at, normal, damage, kind);
    }

    static void record(Entity owner, NmBody body, int part, Vec3 at, Vec3 normal, float damage, String kind) {
        record(owner, body, body.renderState(), part, at, normal, damage, kind);
    }

    private static void record(Entity owner, NmBody body, double[] pose, int part, Vec3 at, Vec3 normal,
                               float damage, String kind) {
        if (!(damage > 0) || !Float.isFinite(damage)) return;
        double severity = Math.sqrt(Math.min(24, damage) / 24);
        float radius = (float) (.65 + 2.55 * severity);
        var wound = onSurface(body, pose, part, at, normal);
        Vec3 outward = normal.lengthSqr() > 1e-6 ? normal.normalize() : new Vec3(0, 1, 0);
        try (var marks = new BloodMarks.Batch(owner)) {
            Bleeding.trauma(marks, body, pose, wound, damage, kind, radius);
            Vec3 tangent = outward.cross(Math.abs(outward.y) > .75 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
            Vec3 binormal = outward.cross(tangent);
            int extra = Math.min(3, (int) (damage / 6));
            for (int index = 0; index < extra; index++) {
                double angle = owner.level().random.nextDouble() * (2 * Math.PI);
                double spread = (.09 + .15 * severity) * body.size().part(part);
                Vec3 offset = tangent.scale(Math.cos(angle) * spread).add(binormal.scale(Math.sin(angle) * spread));
                var fleck = onSurface(body, pose, part, at.add(offset), outward);
                if (M.len(M.sub(wound.local(), fleck.local())) < .035) continue;
                double scale = body.size().part(part);
                marks.add(part, M.mul(fleck.local(), scale), scale, false, kind, 0, radius * .55f);
            }
        }
        Vec3 incoming = kind.equals("impact") ? outward : outward.scale(-1);
        Wounds.bleed(owner, wound.world(), HostEnvironment.xyz(incoming), .25 + 2.6 * severity);
    }

    private static Wounds.Entry onSurface(NmBody body, double[] pose, int part, Vec3 at, Vec3 normal) {
        int o = part * 7;
        double[] center = {pose[o], pose[o + 1], pose[o + 2]};
        double[] q = {pose[o + 3], pose[o + 4], pose[o + 5], pose[o + 6]};
        double scale = body.size().part(part);
        double[] local = M.mul(M.rot(M.qConj(q), M.sub(HostEnvironment.xyz(at), center)), 1 / scale);
        double[] direction = M.rot(M.qConj(q), HostEnvironment.xyz(normal));
        int face = 0;
        for (int axis = 0; axis < 3; axis++) {
            local[axis] = M.clamp(local[axis], Skeleton.LMIN[part][axis], Skeleton.LMAX[part][axis]);
            if (Math.abs(direction[axis]) > Math.abs(direction[face])) face = axis;
        }
        if (Math.abs(direction[face]) > .001) {
            local[face] = direction[face] > 0 ? Skeleton.LMAX[part][face] : Skeleton.LMIN[part][face];
        }
        return new Wounds.Entry(part, M.add(center, M.rot(q, M.mul(local, scale))), local, direction);
    }
}
