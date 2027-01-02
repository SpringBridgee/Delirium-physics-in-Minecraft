package dev.ragdoll.forge.body;

import com.sun.jna.Pointer;
import dev.ragdoll.nm.BlockMesh;
import dev.ragdoll.nm.NmLib;
import dev.ragdoll.nm.NmSystem;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

/** Adapts the Playroom farm cow to a Minecraft host. The SDK owns all 26 rigid bodies. */
public final class CowPhysics implements AutoCloseable {
    private static final int PELVIS = 0, MID = 11, SHOULDERS = 12, HEAD = 24;
    private static final int[] UPPER = {2, 3, 13, 14}, HOOF = {7, 9, 18, 20};
    // CowParts pick volume -> Playroom link. Lower-leg contacts include the hoof.
    private static final int[] PART = {HEAD, MID, 2, 7, 3, 9, 13, 18, 14, 20};
    private static final double SCALE = 1.1;
    private final float[] frame = new float[270];
    private final NmSystem nm;
    private final NmLib lib;
    private final Vec3 origin;
    private Pointer animal, world;
    private CowPose pose;
    private Vec3 intent = Vec3.ZERO;
    private int sinceHit = 100, quiet, tick;
    private long terrainHash;
    private boolean dead;

    public CowPhysics(Cow cow, NmSystem system) {
        nm = system;
        lib = nm.lib;
        origin = cow.position();
        try {
            animal = lib.nm_cow_create((float) Math.toRadians(-90 - cow.yBodyRot));
            if (animal == null) throw new IllegalStateException("Cannot create Delirium farm cow");
            world = lib.nm_world_create();
            if (world == null) throw new IllegalStateException("Cannot create cow collision world");
            readPose();
        } catch (RuntimeException | LinkageError ex) {
            close();
            throw ex;
        }
    }

    @Override public void close() {
        if (animal != null) lib.nm_cow_destroy(animal);
        if (world != null) lib.nm_world_destroy(world);
        animal = world = null;
    }

    public CowPose pose() { return pose; }
    public boolean recovered() {
        return !dead && sinceHit >= 24 && frame[268] != 0 && frame[269] == 0 && frame[262] > .93f;
    }

    public void drive(Cow cow, Vec3 input) {
        // MoveControl sets forward input to movement speed, including the panic goal multiplier.
        double yaw = Math.toRadians(cow.getYRot());
        double speed = Math.min(1.9, input.horizontalDistance() * 5.5);
        intent = input.multiply(1, 0, 1).normalize().yRot((float) -yaw).scale(speed);
    }

    public void release() {
        if (dead) return;
        dead = true;
        contact(MID, Vec3.ZERO, -1);
    }

    public CowParts.Contact hit(DamageSource source, float damage, CowParts.Contact hit) {
        Vec3 from = source.getSourcePosition();
        Vec3 direction = from == null ? Vec3.ZERO : pose.center().subtract(from);
        if (source.getDirectEntity() instanceof Projectile projectile) {
            direction = projectile.getDeltaMovement();
        } else if (source.getEntity() != null) {
            var attacker = source.getEntity();
            Vec3 eye = attacker.getEyePosition();
            hit = CowParts.trace(pose, eye, eye.add(attacker.getLookAngle().scale(6)));
            direction = (hit == null ? pose.center() : hit.point()).subtract(eye);
        }
        if (direction.lengthSqr() < 1e-6) direction = new Vec3(pose.rotation().transform(1, 0, 0, new org.joml.Vector3f()));
        if (hit == null && (source.getDirectEntity() != null || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)))
            hit = CowParts.trace(pose, pose.center().subtract(direction.normalize().scale(2)), pose.center());
        double strength = Math.min(1.65, .24 + damage * .15);
        Vec3 kick = direction.normalize().multiply(1, .32, 1).scale(strength);
        if (dead) {
            Vec3 along = direction.multiply(1, 0, 1);
            if (along.lengthSqr() < .001 && source.getEntity() != null) along = source.getEntity().getLookAngle().multiply(1, 0, 1);
            kick = along.normalize().scale(Math.min(2.5, .95 + strength)).add(0, .32, 0);
        }
        contact(hit == null ? MID : PART[hit.part()], kick, Math.min(10, damage));
        return hit;
    }

    public void shove(Vec3 point, Vec3 direction, double strength) {
        var hit = CowParts.trace(pose, point, pose.center());
        int part = hit == null ? MID : PART[hit.part()];
        contact(part, direction.normalize().scale(Math.min(2.4, strength * (dead ? .033 : .017))), 0);
    }

    private void contact(int part, Vec3 kick, float damage) {
        sinceHit = quiet = 0;
        nm.check(lib.nm_cow_hit(animal, part, (float) kick.x, (float) -kick.z, (float) kick.y, damage), "cow contact");
    }

    public void step(ServerLevel level, Cow cow) {
        sinceHit++;
        tick++;
        Vec3 target = dead || sinceHit < 12 ? Vec3.ZERO : intent;
        intent = Vec3.ZERO;
        if (target.lengthSqr() > 1e-6) quiet = 0;
        if (quiet > 15 && tick % 5 != 0) return;
        Vec3 before = pose.center();
        if (quiet > 15 || tick % 3 == 1 || Math.abs(frame[266]) > 4) {
            terrain(BodyIO.collectTerrain(level, new double[]{before.x, before.y, before.z}));
        }
        if (quiet > 15) return;
        nm.check(lib.nm_cow_step(animal, world, (float) target.x, (float) -target.z), "cow step");
        readPose();
        if (before.distanceToSqr(pose.center()) > 9) throw new IllegalStateException("Invalid cow displacement");
        boolean rest = (dead || recovered() && frame[267] == 15) && target.lengthSqr() < 1e-6
                && before.distanceToSqr(pose.center()) < .000001 && Math.abs(frame[266]) < .03;
        quiet = rest ? quiet + 1 : 0;
        if (cow == null) return;
        double bottom = origin.y + SCALE * frame[263];
        Vec3 pos = pose.center();
        cow.setPos(pos.x, bottom, pos.z);
        cow.setDeltaMovement(Vec3.ZERO);
        cow.setOnGround(frame[267] != 0 || Math.abs(frame[266]) < .05);
    }

    private void terrain(List<double[]> boxes) {
        long hash = 0xcbf29ce484222325L;
        for (double[] b : boxes) for (double value : b)
            hash = (hash ^ Double.doubleToLongBits(value)) * 0x100000001b3L;
        if (hash == terrainHash) return;
        BlockMesh.Mesh mesh = BlockMesh.build(boxes);
        float[] p = new float[mesh.verts.size() * 3];
        for (int i = 0; i < mesh.verts.size(); i++) {
            double[] v = mesh.verts.get(i);
            p[3*i] = (float) ((v[0] - origin.x) / SCALE);
            p[3*i+1] = (float) ((origin.z - v[2]) / SCALE);
            p[3*i+2] = (float) ((v[1] - origin.y) / SCALE);
        }
        int[] indices = new int[mesh.tris.size() * 3];
        for (int i = 0; i < mesh.tris.size(); i++) System.arraycopy(mesh.tris.get(i), 0, indices, i*3, 3);
        nm.check(lib.nm_world_set_mesh(world, 0, p, mesh.verts.size(), indices, mesh.tris.size(), mesh.materialRows()), "cow terrain");
        terrainHash = hash;
        quiet = 0;
    }

    private Vec3 vector(int i) { return new Vec3(frame[i], frame[i + 2], -frame[i + 1]); }
    private Vec3 position(int k) { return vector(k * 10); }

    /** Retarget the native spine, neck and three-link legs to the shorter two-link block model. */
    private void readPose() {
        nm.check(lib.nm_cow_frames(animal, frame, frame.length), "cow frames");
        Vec3 pelvis = position(PELVIS), chest = position(SHOULDERS);
        Vec3 mid = pelvis.lerp(chest, .5);
        Vec3 up = vector(260).normalize();
        Vec3 right = up.cross(chest.subtract(pelvis)).normalize();
        Vec3 forward = right.cross(up).normalize();
        if (forward.lengthSqr() < .9 || !Double.isFinite(mid.lengthSqr())) throw new IllegalStateException("Invalid cow frame");
        Quaternionf q = new Matrix3f(right.toVector3f(), up.toVector3f(), forward.toVector3f())
                .getNormalizedRotation(new Quaternionf()).normalize();
        Vec3 center = origin.add(mid.scale(SCALE)).add(0, .055, 0);
        Vec3 neck = position(HEAD).subtract(chest);
        float[] angles = new float[CowPose.COUNT];
        angles[0] = (float) Mth.clamp(.24 - Math.atan2(neck.dot(up), neck.dot(forward)), -1.3, 1.3);
        angles[1] = (float) Mth.clamp(-Math.atan2(neck.dot(right), neck.dot(forward)), -1.5, 1.5);
        for (int i = 0; i < 4; i++) {
            int k = HOOF[i];
            Vec3 ankle = vector(10*k + 7);
            Vec3 sole = position(k).scale(2).subtract(ankle);
            Vec3 foot = sole.subtract(mid);
            // Measure the sweep about each actual hip/shoulder pivot. The
            // Playroom cow has a longer trunk than the two-link block model.
            Vec3 pivot = vector(10 * UPPER[i] + 7);
            double dx = foot.dot(right) - (i % 2 == 0 ? -.22 : .22);
            double dz = sole.subtract(pivot).dot(forward);
            double down = Math.max(.15, -foot.dot(up) - .15);
            double swing = Math.atan2(-dz, down);
            double splay = Mth.clamp(Math.atan2(-dx, Math.hypot(down, dz)), -.67, .67);
            // Preserve the actual carpus/hock angle even near full extension.
            // Inverting a straight two-link chain with acos(reach) amplified
            // millimetres of contact motion into visible snaps at the knee.
            Vec3 shin = ankle.subtract(vector(10*(k-1) + 7)).normalize();
            Vec3 lower = sole.subtract(ankle).normalize();
            double hinge = Math.atan2(shin.cross(lower).length(), shin.dot(lower));
            double reach = Math.sqrt(dx*dx + dz*dz + down*down);
            double bend = Math.min(2.2, hinge * .64 + 3.6 * Math.max(0, .73 - reach));
            CowPose.leg(angles, i, swing, bend, splay);
        }
        pose = new CowPose(center, q, angles);
    }
}
