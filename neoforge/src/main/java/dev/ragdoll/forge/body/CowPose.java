package dev.ragdoll.forge.body;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Torso centre, model orientation, head angles and four (upper, lower, splay) triples. */
public record CowPose(Vec3 center, Quaternionf rotation, float[] angles) {
    public static final int COUNT = 14;
    public static final double HEIGHT = 17.0 / 16;
    public static final double BACK = 1.0 / 16;
    public static final double UPPER = 6.0 / 16;
    // The hoof contact sphere is 1.75 pixels above the sole.
    public static final double HOOF = 1.75 / 16;
    public static final double LOWER = UPPER - HOOF;

    // Right hind, left hind, right front, left front, in vanilla model order.
    public static Vec3 hip(int leg) {
        return new Vec3((leg % 2 == 0 ? -4 : 4) / 16.0, -5.0 / 16, (leg < 2 ? -6 : 7) / 16.0);
    }

    /** Model +Y points down and model +Z points backwards. */
    public static Vec3 segment(double pitch, double splay, double length) {
        double down = Math.cos(pitch) * length;
        return new Vec3(-Math.sin(splay) * down, -Math.cos(splay) * down, -Math.sin(pitch) * length);
    }

    public static void leg(float[] angles, int leg, double swing, double bend, double splay) {
        int i = 2 + leg * 3;
        // Front carpus folds forward, hind hock folds backwards.
        double flex = leg < 2 ? -bend : bend;
        double upper = swing - Math.atan2(LOWER * Math.sin(flex), UPPER + LOWER * Math.cos(flex));
        angles[i] = (float) upper;
        angles[i + 1] = (float) (upper + flex);
        angles[i + 2] = (float) splay;
    }

    public static void gait(float[] angles, float phase, float speed) {
        for (int l = 0; l < 4; l++) {
            double side = l == 0 || l == 3 ? 1 : -1;
            double lift = Math.max(0, side * Math.sin(phase));
            leg(angles, l, .78 * speed * side * Math.cos(phase), speed * (.18 + .92 * lift), 0);
        }
    }

    /** Only for stains after a recovered cow has returned to vanilla locomotion. */
    public static CowPose animated(Cow cow, float t) {
        float yaw = Mth.rotLerp(t, cow.yBodyRotO, cow.yBodyRot);
        Quaternionf rotation = new Quaternionf().rotationY(-yaw * Mth.DEG_TO_RAD);
        Vec3 feet = new Vec3(Mth.lerp(t, cow.xOld, cow.getX()), Mth.lerp(t, cow.yOld, cow.getY()),
                Mth.lerp(t, cow.zOld, cow.getZ()));
        Vec3 center = feet.add(0, HEIGHT, 0).add(new Vec3(rotation.transform(new org.joml.Vector3f(0, 0, (float) -BACK))));
        float[] a = new float[COUNT];
        a[0] = Mth.lerp(t, cow.xRotO, cow.getXRot()) * Mth.DEG_TO_RAD;
        a[1] = Mth.wrapDegrees(Mth.rotLerp(t, cow.yHeadRotO, cow.yHeadRot) - yaw) * Mth.DEG_TO_RAD;
        float speed = Math.min(1, cow.walkAnimation.speed(t));
        if (speed > .01f) gait(a, cow.walkAnimation.position(t) * .6662f, speed);
        return new CowPose(center, rotation, a);
    }

    /** Quadratic B-spline. Consecutive tick windows share endpoints and velocity.
     * The half-tick delay also applies to picking and embedded arrows. */
    public CowPose sample(CowPose previous, CowPose next, float t) {
        if (previous == this && this == next) return this;
        t = Mth.clamp(t, 0, 1);
        float left = .5f * (1 - t) * (1 - t);
        float right = .5f * t * t;
        float middle = 1 - left - right;
        float[] a = new float[COUNT];
        for (int i = 0; i < COUNT; i++)
            a[i] = previous.angles[i] * left + angles[i] * middle + next.angles[i] * right;
        Vec3 p = center.add(previous.center.subtract(center).scale(left)).add(next.center.subtract(center).scale(right));
        Quaternionf q = new Quaternionf(rotation).slerp(previous.rotation, left / (1 - right)).slerp(next.rotation, right);
        return new CowPose(p, q, a);
    }

    // Keep world coordinates in doubles and pack the bounded local angles into signed shorts.
    public CompoundTag encode() {
        CompoundTag data = new CompoundTag();
        data.putDouble("x", center.x);
        data.putDouble("y", center.y);
        data.putDouble("z", center.z);
        data.putFloat("qx", rotation.x);
        data.putFloat("qy", rotation.y);
        data.putFloat("qz", rotation.z);
        data.putFloat("qw", rotation.w);
        int[] packed = new int[COUNT / 2];
        for (int i = 0; i < COUNT; i += 2)
            packed[i / 2] = (Math.round(angles[i] * 8192) << 16) | (Math.round(angles[i + 1] * 8192) & 65535);
        data.putIntArray("a", packed);
        return data;
    }

    public static CowPose decode(CompoundTag data) {
        int[] packed = data.getIntArray("a");
        if (packed.length != COUNT / 2) return null;
        Vec3 p = new Vec3(data.getDouble("x"), data.getDouble("y"), data.getDouble("z"));
        Quaternionf q = new Quaternionf(data.getFloat("qx"), data.getFloat("qy"), data.getFloat("qz"), data.getFloat("qw"));
        if (!Double.isFinite(p.lengthSqr()) || !q.isFinite() || q.lengthSquared() < .5f) return null;
        float[] a = new float[COUNT];
        for (int i = 0; i < COUNT; i += 2) {
            a[i] = (packed[i / 2] >> 16) / 8192f;
            a[i + 1] = (short) packed[i / 2] / 8192f;
        }
        return new CowPose(p, q.normalize(), a);
    }
}
