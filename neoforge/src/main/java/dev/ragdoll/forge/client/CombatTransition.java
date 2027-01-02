package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.WeakHashMap;

import static dev.ragdoll.physics.Skeleton.*;

/** Crossfade changes of combat clip, never the movement of the host through the world. */
public final class CombatTransition implements PoseSource {
    private static final double BLEND_TICKS = 2.5;
    private static final WeakHashMap<LivingEntity, CombatTransition> STATES = new WeakHashMap<>();

    static void clear() { STATES.clear(); }
    static void remove(LivingEntity entity) { STATES.remove(entity); }

    public static PoseSource apply(LivingEntity entity, ClientBodies.Pose tracked, PoseSource physics,
                                   PoseSource base, PoseSource target, float delta) {
        if (!CompatOptions.smoothTransitions()) {
            if (!STATES.isEmpty()) clear();
            return target;
        }
        // Recoil and the interrupted-grip handoff already follow their own impact clock.
        if (!entity.isAlive() || entity.hurtTime > 0 || entity.isPassenger()
                || (target instanceof CombatPose pose && pose.ranged())
                || (tracked != null && !tracked.combatAllowed) || ClientBodies.severed(entity.getId()) != 0
                || (base != target && !(target instanceof BladePose)) || entity.getMainHandItem().isEmpty()) {
            remove(entity);
            // Only a real hit or lost equipment may invalidate a server attack. A packed
            // stance flag alone cannot tell a fall from a brief contact with another mob.
            if (target instanceof BladePose && (entity.hurtTime > 0 || entity.getMainHandItem().isEmpty())) return base;
            return target;
        }
        Item main = entity.getMainHandItem().getItem();
        CombatTransition state = STATES.get(entity);
        if (state == null) {
            if (!(target instanceof CombatPose || target instanceof AttackPose || target instanceof BladePose)) return target;
            state = new CombatTransition();
            STATES.put(entity, state);
        }
        double now = (double) entity.tickCount + delta;
        if (state.item != main || state.offhand != entity.getOffhandItem().getItem()) {
            state.item = main;
            state.offhand = entity.getOffhandItem().getItem();
            return state.begin(physics, target, delta, now);
        }
        return state.sample(physics, target, delta, now);
    }

    PoseSource begin(PoseSource physics, PoseSource target, float delta, double now) {
        // On regaining balance, start from the live arms. Never replay the pre-hit grip.
        // A server blade already supplies its own windup and contact interval.
        lastTick = Double.NEGATIVE_INFINITY;
        if (target instanceof AttackPose || target instanceof CombatPose) sample(physics, physics, delta, now);
        return sample(physics, target, delta, now);
    }

    static final class Grip {
        final Quaternionf wrist = new Quaternionf(), item = new Quaternionf();
        final Vector3f offset = new Vector3f();

        void read(PoseSource source, int index) {
            if (source instanceof AttackPose attack) attack.copyGrip(index, this);
            else {
                wrist.identity();
                item.identity();
                offset.zero();
            }
        }

        void blend(Grip old, float amount) {
            wrist.slerp(old.wrist, amount);
            item.slerp(old.item, amount);
            offset.lerp(old.offset, amount);
        }
    }

    private static final class Frame {
        final Quaternionf chest = new Quaternionf();
        final Quaternionf[] rotation = new Quaternionf[R_THIGH];
        final Grip[] grips = {new Grip(), new Grip()};
        final Vector3f edge = new Vector3f();
        float blade;

        Frame() {
            for (int i = 0; i < rotation.length; i++) rotation[i] = new Quaternionf();
        }

        void copy(Frame old) {
            chest.set(old.chest);
            for (int i = 0; i < rotation.length; i++) rotation[i].set(old.rotation[i]);
            for (int i = 0; i < 2; i++) {
                grips[i].wrist.set(old.grips[i].wrist);
                grips[i].item.set(old.grips[i].item);
                grips[i].offset.set(old.grips[i].offset);
            }
            edge.set(old.edge);
            blade = old.blade;
        }
    }

    private final Frame from = new Frame(), shown = new Frame();
    private final double[][] position = new double[R_THIGH][3];
    private final double[] scratch = new double[3];
    private final Quaternionf rebase = new Quaternionf(), old = new Quaternionf();
    private final Vector3f anchor = new Vector3f(), pivot = new Vector3f();
    private PoseSource lower;
    private Object clip;
    private Item item, offhand;
    private double lastTick = Double.NEGATIVE_INFINITY, start = Double.NEGATIVE_INFINITY;

    private static Object clip(PoseSource source) {
        if (source instanceof AttackPose attack) return attack.active;
        if (source instanceof CombatPose local) return local.action;
        if (source instanceof BladePose blade) return blade.motion();
        return null;
    }

    PoseSource sample(PoseSource physics, PoseSource target, float delta, double now) {
        Object next = clip(target);
        boolean reset = now < lastTick || now - lastTick > 3;
        boolean changed = !reset && (next != clip || target instanceof AttackPose attack && now - lastTick < 1
                && now - start >= BLEND_TICKS && attack.jumped(shown.rotation[R_UARM], shown.rotation[L_UARM]));
        // Take the displayed pose, including any unfinished transition, as the new starting point.
        if (changed) from.copy(shown);
        if (reset) start = Double.NEGATIVE_INFINITY;
        else if (changed) start = lastTick;
        clip = next;
        lastTick = now;
        lower = target;
        for (int part = HEAD; part < R_THIGH; part++) {
            target.lerpPart(part, delta, position[part], shown.rotation[part]);
        }
        if (target instanceof AttackPose attack) shown.chest.set(attack.chest);
        else if (target instanceof BladePose) physics.lerpPart(BODY, delta, scratch, shown.chest);
        else shown.chest.set(shown.rotation[BODY]);
        PoseSource grip = target;
        shown.blade = 0;
        if (target instanceof BladePose blade) {
            grip = blade.base();
            shown.blade = blade.weaponWeight();
            blade.edge(shown.edge);
            // The server's collision interval is authoritative. Never filter an active strike.
            if (blade.committed()) start = Double.NEGATIVE_INFINITY;
        }
        for (int i = 0; i < 2; i++) shown.grips[i].read(grip, i);

        float t = (float) ((now - start) / BLEND_TICKS);
        if (t >= 1) return target instanceof BladePose && shown.blade < 1 ? this : target;
        float carry = 1 - t * t * (3 - 2 * t);
        rebase.set(from.chest).conjugate().premul(shown.chest);
        // No previous world positions are stored. Turn the old pose with the live chest,
        // lock the current waist, then rebuild each child at its parent's new joint.
        blend(BODY, carry);
        blend(HEAD, carry);
        for (int part = R_UARM; part < R_THIGH; part++) blend(part, carry);
        for (int i = 0; i < 2; i++) shown.grips[i].blend(from.grips[i], carry);
        if (from.blade > 0) {
            anchor.set(from.edge).rotate(rebase);
            if (shown.blade == 0) shown.edge.set(anchor);
            else {
                float length = shown.edge.length();
                shown.edge.lerp(anchor, carry);
                if (shown.edge.lengthSquared() > 1e-8f) shown.edge.normalize(length);
                else shown.edge.set(anchor);
            }
        }
        shown.blade += (from.blade - shown.blade) * carry;
        return this;
    }

    private void blend(int part, float carry) {
        Quaternionf q = shown.rotation[part];
        double[] pos = position[part];
        float unit = (float) size().body / 16;
        if (part == BODY) {
            pivot.set(0, -12 * unit, 0);
            anchor.set(pivot).rotate(q);
        } else {
            int parent = PARENT[part];
            double[] joint = JOINT_CENTER[part];
            pivot.set((float) -joint[0], (float) -joint[1], (float) joint[2]).mul(unit);
            anchor.set(pivot).rotate(shown.rotation[parent]);
            System.arraycopy(position[parent], 0, pos, 0, 3);
        }
        old.set(from.rotation[part]).premul(rebase);
        q.slerp(old, carry);
        anchor.sub(pivot.rotate(q));
        pos[0] += anchor.x;
        pos[1] += anchor.y;
        pos[2] += anchor.z;
    }

    Grip grip(boolean left) { return shown.grips[left ? 1 : 0]; }
    float bladeWeight() { return shown.blade; }
    Vector3f edge() { return shown.edge; }

    @Override public BipedSize size() { return lower.size(); }

    @Override public void lerpPart(int part, float delta, double[] pos, Quaternionf q) {
        if (part >= R_THIGH) {
            lower.lerpPart(part, delta, pos, q);
            return;
        }
        System.arraycopy(position[part], 0, pos, 0, 3);
        q.set(shown.rotation[part]);
    }
}
