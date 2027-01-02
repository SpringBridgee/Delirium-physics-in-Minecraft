package dev.ragdoll.forge.body;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.forge.compat.Tacz;
import dev.ragdoll.nm.McRig;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** TaCZ supplies the gun. Any registered humanoid can use the same grip and release geometry. */
public final class HumanoidGun {
    private HumanoidGun() {}

    public static boolean holding(Mob mob) {
        return ItemPhysics.isTaczGun(mob.getMainHandItem()) && HostTypes.eligible(mob);
    }

    static boolean usesPose(Mob mob) {
        return CompatOptions.gunPoses() && holding(mob);
    }

    public static boolean pistol(Mob mob) {
        return "pistol".equals(Tacz.itemGunType(mob.getMainHandItem()));
    }

    static boolean handHit(int part, double localY) {
        return (part == Skeleton.R_LARM || part == Skeleton.L_LARM) && localY <= -9.0 / 16;
    }

    /** World-space wrist and the rotation applied before the TaCZ third-person transform. */
    public record Pose(Vec3 grip, Quaternionf rotation) {}

    private static Vec3 point(PoseSource pose, float delta, int part, float x, float y) {
        double[] at = new double[3];
        Quaternionf q = new Quaternionf();
        pose.lerpPart(part, delta, at, q);
        Vector3f offset = new Vector3f(x, y, 0).mul((float) pose.size().part(part) / 16).rotate(q);
        return new Vec3(at[0] + offset.x, at[1] + offset.y, at[2] + offset.z);
    }

    private static Vec3 wrist(PoseSource pose, float delta, boolean left) {
        return point(pose, delta, left ? Skeleton.L_LARM : Skeleton.R_LARM, left ? -6 : 6, -10.5f);
    }

    public static Pose raised(PoseSource pose, float delta, boolean left, boolean pistol) {
        Vec3 rear = wrist(pose, delta, left);
        Quaternionf head = new Quaternionf();
        pose.lerpPart(Skeleton.HEAD, delta, new double[3], head);
        Vector3f forward = new Vector3f(0, 0, -1).rotate(head);
        // Invert the trigger wrist path from McRig. The rifle wrist moves on an
        // ellipse, not a circle. Never steer a long gun with a wounded support arm.
        Vec3 axis = rear.subtract(point(pose, delta, Skeleton.BODY, 0, -2));
        double horizontal = Math.max(.001, Math.hypot(forward.x, forward.z));
        double along = (forward.x * axis.x + forward.z * axis.z) / horizontal;
        double height = axis.y + (pistol ? McRig.PISTOL_GRIP_DROP : McRig.RIFLE_GRIP_DROP) * pose.size().body;
        if (!pistol) height *= McRig.RIFLE_GRIP_REACH / McRig.RIFLE_GRIP_LIFT;
        float yaw = (float) Math.atan2(-forward.x, -forward.z);
        float pitch = (float) Math.atan2(height, Math.max(.02 * pose.size().body, along));
        if (!pistol) pitch = net.minecraft.util.Mth.clamp(pitch, -.80f, .72f);
        return new Pose(rear, new Quaternionf().rotationY(yaw).rotateX(pitch));
    }

    /** Keep the muzzle clear of the water, independent of the paddling arm.
     * The chest's lateral axis stays horizontal even in the prone swim pose. */
    private static Pose swimming(PoseSource pose, float delta, boolean left) {
        Quaternionf chest = new Quaternionf();
        pose.lerpPart(Skeleton.BODY, delta, new double[3], chest);
        var right = new Vector3f(1, 0, 0).rotate(chest);
        float yaw = (float) Math.atan2(-right.z, right.x);
        return new Pose(wrist(pose, delta, left), new Quaternionf().rotationY(yaw).rotateX(.26f));
    }

    /** During a physical stagger the off hand no longer guides the weapon. Carry
     * the stock along the torso instead of pitching it up into the face. */
    private static Pose lowered(PoseSource pose, float delta, boolean left) {
        Quaternionf chest = new Quaternionf();
        pose.lerpPart(Skeleton.BODY, delta, new double[3], chest);
        return new Pose(wrist(pose, delta, left), chest.rotateX(-.35f));
    }

    static Pose held(Mob mob, double[] state, boolean swimming, boolean raised) {
        boolean left = mob.getMainArm() == HumanoidArm.LEFT;
        if (!CompatOptions.gunPoses()) {
            // Capture the ordinary grip before injury changes the arm, retaining the projectile impulse.
            int part = left ? Skeleton.L_LARM : Skeleton.R_LARM;
            return new Pose(CorpseEquipment.grip(state, part, left, HostTypes.size(mob).part(part)),
                    CorpseEquipment.handRotation(state, part));
        }
        PoseSource pose = PoseSource.fromState(state, HostTypes.size(mob));
        return held(pose, 1, left, pistol(mob), swimming, raised);
    }

    /** A lowered pistol uses the regular hand transform. */
    public static Pose held(PoseSource pose, float delta, boolean left, boolean pistol, boolean swimming, boolean raised) {
        if (swimming) return swimming(pose, delta, left);
        if (raised) return raised(pose, delta, left, pistol);
        return pistol ? null : lowered(pose, delta, left);
    }

    static Pose raised(Mob mob, double[] state) {
        return raised(PoseSource.fromState(state, HostTypes.size(mob)), 1,
                mob.getMainArm() == HumanoidArm.LEFT, pistol(mob));
    }

    record Release(long tick, Vec3 grip, Vec3 impulse, Vector3f spin, Quaternionf orientation) {}

    static Release release(Mob mob, Pose pose, Vec3 direction, float damage) {
        Vec3 impulse = direction.scale(Math.min(.18, .04 + .012 * damage));
        Vector3f spin = new Vector3f(0, 0, 1).rotate(pose.rotation()).cross(impulse.toVector3f()).mul(32);
        // DroppedWeaponRenderer applies the canonical item rotation after the rigid body.
        Quaternionf orientation = new Quaternionf(pose.rotation())
                .mul(CorpseEquipment.canonicalOrientation(mob.getMainHandItem()).conjugate()).normalize();
        return new Release(mob.level().getGameTime(), pose.grip(), impulse, spin, orientation);
    }

    static boolean ready(Mob mob) {
        if (mob.isAggressive()) return true;
        if (mob.level().isClientSide) return false;
        // A commanded HYW unit can stop pursuing and clear its vanilla target while still aiming.
        return mob.getTarget() != null || HundredYearsWar.holdingGun(mob) && BodyManager.rangedTarget(mob) != null;
    }

    static double elevation(Mob mob, float shotAge, boolean pistol, boolean ready) {
        if (Tacz.reloading(mob)) return pistol ? -.62 : -.50;
        if (shotAge >= 0 && shotAge < 4) {
            double kick = 1 - shotAge / 4;
            return .16 * kick * kick;
        }
        if (ready || shotAge >= 0 && shotAge < 12) return 0;
        return pistol ? -.42 : -.25;
    }
}
