package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Shared by animated and physical hosts. The gun mod owns targeting, ammo and firing. */
public final class ZombieGun {
    private ZombieGun() {}

    public static boolean holding(Mob mob) {
        return mob instanceof Zombie && ItemPhysics.isTaczGun(mob.getMainHandItem());
    }

    public static boolean pistol(Mob mob) {
        return "pistol".equals(Tacz.itemGunType(mob.getMainHandItem()));
    }

    static boolean handHit(int part, double localY) {
        return (part == Skeleton.R_LARM || part == Skeleton.L_LARM) && localY <= -9.0 / 16;
    }

    /** Same wrist centre as the gun IK target and the client item transform. */
    public static final float WRIST_Y = -10.5f;

    private static Vec3 grip(double[] pose, boolean left, double scale) {
        int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
        return HostEnvironment.vector(Bleeding.world(pose, part,
                new double[]{(left ? -6 : 6) * scale / 16, WRIST_Y * scale / 16, 0}));
    }

    record Release(long tick, Vec3 grip, Vec3 impulse, Vector3f spin) {}

    /** Sample before the hit reaction pulls the arm away. A pellet batch gives just one kick. */
    static Release release(Mob mob, double[] pose, double scale, Vec3 direction, float damage) {
        boolean left = mob.getMainArm() == HumanoidArm.LEFT;
        Vec3 at = grip(pose, left, scale);
        Vec3 impulse = direction.scale(Math.min(.18, .04 + .012 * damage));
        // Torque about the gun's centre from a push near the rear grip.
        Vec3 front = grip(pose, !left, scale);
        Vec3 angular = at.subtract(front).normalize().cross(impulse).scale(32);
        return new Release(mob.level().getGameTime(), at, impulse, angular.toVector3f());
    }

    static double elevation(Mob mob, float shotAge, boolean pistol) {
        if (Tacz.reloading(mob)) return pistol ? -.62 : -.50;
        // A whole shotgun blast has one timestamp. Recoil decays over four game ticks.
        if (shotAge >= 0 && shotAge < 4) {
            double kick = 1 - shotAge / 4;
            return .16 * kick * kick;
        }
        if (mob.isAggressive() || mob.getTarget() != null || shotAge >= 0 && shotAge < 12) return 0;
        return pistol ? -.42 : -.25;
    }
}
