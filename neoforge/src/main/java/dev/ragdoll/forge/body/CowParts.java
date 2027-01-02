package dev.ragdoll.forge.body;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Shared pick volumes and arrow coordinates. Body axes are X right, Y up, Z forward. */
public final class CowParts {
    private CowParts() {}
    public static final int HEAD = 0, BODY = 1, COUNT = 10;
    private static final Vec3 NECK = new Vec3(0, 3.0 / 16, 9.0 / 16);
    private static final AABB BARREL = new AABB(-.375, -.3125, -.5625, .375, .3125, .5625);
    private static final AABB SKULL = new AABB(-.25, -.25, 0, .25, .25, .375);
    private static final AABB LINK = new AABB(-.125, -.375, -.125, .125, 0, .125);

    public record Part(Vec3 origin, Quaternionf rotation, AABB box) {
        public Vec3 local(Vec3 point) {
            return new Vec3(rotation.transformInverse(point.subtract(origin).toVector3f()));
        }
        public Vec3 world(Vec3 point) {
            return origin.add(new Vec3(rotation.transform(point.toVector3f())));
        }
    }

    public record Contact(int part, Vec3 point, Vec3 local, Vec3 direction) {
        public CompoundTag encode() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("part", part);
            tag.putFloat("x", (float) local.x);
            tag.putFloat("y", (float) local.y);
            tag.putFloat("z", (float) local.z);
            tag.putFloat("dx", (float) direction.x);
            tag.putFloat("dy", (float) direction.y);
            tag.putFloat("dz", (float) direction.z);
            return tag;
        }
    }

    public static Part part(CowPose pose, int index) {
        if (index == BODY) return new Part(pose.center(), pose.rotation(), BARREL);
        Quaternionf rotation = new Quaternionf(pose.rotation());
        float[] a = pose.angles();
        if (index == HEAD) {
            Vec3 neck = pose.center().add(new Vec3(rotation.transform(NECK.toVector3f())));
            return new Part(neck, rotation.rotateY(-a[1]).rotateX(a[0]), SKULL);
        }
        int leg = (index - 2) / 2, j = 2 + leg * 3;
        Vec3 pivot = CowPose.hip(leg);
        if ((index & 1) != 0) pivot = pivot.add(CowPose.segment(a[j], a[j + 2], CowPose.UPPER));
        Vec3 origin = pose.center().add(new Vec3(rotation.transform(pivot.toVector3f())));
        return new Part(origin, rotation.rotateZ(-a[j + 2]).rotateX(a[j + (index & 1)]), LINK);
    }

    public static Contact trace(CowPose pose, Vec3 from, Vec3 to) {
        if (pose == null || from.distanceToSqr(to) < 1e-10) return null;
        double nearest = Double.POSITIVE_INFINITY;
        Contact hit = null;
        for (int i = 0; i < COUNT; i++) {
            Part p = part(pose, i);
            Vec3 a = p.local(from), b = p.local(to);
            Vec3 at = p.box.contains(a) ? a : p.box.clip(a, b).orElse(null);
            if (at == null || a.distanceToSqr(at) >= nearest) continue;
            nearest = a.distanceToSqr(at);
            hit = new Contact(i, p.world(at), at, b.subtract(a).normalize());
        }
        return hit;
    }
}
