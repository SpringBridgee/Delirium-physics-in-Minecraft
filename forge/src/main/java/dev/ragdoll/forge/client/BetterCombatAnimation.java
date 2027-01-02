package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.compat.HundredYearsWar;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/** Optional read-only access to the already playing animation. Never advances either combat clock. */
public final class BetterCombatAnimation {
    private BetterCombatAnimation() {}

    private record Access(Method animation, Method active, boolean soldier) {}

    // HYW explicitly returns null from Mob Player Animator's getAnimation for its own soldiers.
    // Use the host interface shared by both mods and prefer the soldier's own attack flag.
    private static final ClassValue<Access> HOST = new ClassValue<>() {
        @Override protected Access computeValue(Class<?> type) {
            try {
                Method animation = type.getMethod("playerAnimator_getAnimation");
                try {
                    return new Access(animation, type.getMethod("hyw$hasActiveBetterCombatAttackAnimation"), true);
                } catch (NoSuchMethodException ordinary) {
                    return new Access(animation, type.getMethod("bettermobcombat$isCombatAnimationActive"), false);
                }
            } catch (NoSuchMethodException | LinkageError absent) {
                return null;
            }
        }
    };

    private static final Reader READER = load();
    private static Reader load() {
        try {
            return new Reader();
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    static final class Reader {
        private final Object position, rotation, zero, right, left;
        private final Method x, y, z, setDelta, active, transform, attributes, twoHanded;

        Reader() throws ReflectiveOperationException {
            Class<?> processor = Class.forName("dev.kosmx.playerAnim.core.impl.AnimationProcessor");
            Class<?> vec = Class.forName("dev.kosmx.playerAnim.core.util.Vec3f");
            Class<?> kind = Class.forName("dev.kosmx.playerAnim.api.TransformType");
            Constructor<?> vector = vec.getConstructor(float.class, float.class, float.class);
            x = vec.getMethod("getX");
            y = vec.getMethod("getY");
            z = vec.getMethod("getZ");
            zero = vec.getField("ZERO").get(null);
            right = vector.newInstance(-5f, 2f, 0f);
            left = vector.newInstance(5f, 2f, 0f);
            position = kind.getField("POSITION").get(null);
            rotation = kind.getField("ROTATION").get(null);
            setDelta = processor.getMethod("setTickDelta", float.class);
            active = processor.getMethod("isActive");
            transform = processor.getMethod("get3DTransform", String.class, kind, vec);
            attributes = Class.forName("net.bettercombat.logic.WeaponRegistry", false,
                    getClass().getClassLoader()).getMethod("getAttributes", ItemStack.class);
            twoHanded = attributes.getReturnType().getMethod("isTwoHanded");
        }

        private Vector3f read(Object player, String key, Object type, Object initial) throws ReflectiveOperationException {
            Object v = transform.invoke(player, key, type, initial);
            Vector3f result = new Vector3f(((Number) x.invoke(v)).floatValue(), ((Number) y.invoke(v)).floatValue(),
                    ((Number) z.invoke(v)).floatValue());
            if (!result.isFinite()) throw new IllegalArgumentException("Invalid animation track " + key);
            return result;
        }

        private Quaternionf rotation(Object player, String key) throws ReflectiveOperationException {
            Vector3f r = read(player, key, rotation, zero);
            return new Quaternionf().rotationZYX(r.z, r.y, r.x);
        }

        private AttackPose.Arm arm(Object player, String arm, String item, Object shoulder)
                throws ReflectiveOperationException {
            return new AttackPose.Arm(read(player, arm, position, shoulder), rotation(player, arm),
                    read(player, item, position, zero), rotation(player, item));
        }

        AttackPose.Frame frame(Object player, float delta, boolean both, boolean leftMain) throws ReflectiveOperationException {
            setDelta.invoke(player, delta);
            return new AttackPose.Frame(arm(player, "rightArm", "rightItem", right),
                    arm(player, "leftArm", "leftItem", left), rotation(player, "body"),
                    rotation(player, "torso"), both, leftMain);
        }
    }

    private static boolean warned;

    public static PoseSource sample(PoseSource pose, ClientBodies.Pose tracked, LivingEntity entity, float delta) {
        if (READER == null || !dev.ragdoll.forge.CompatOptions.betterCombatPoses()
                || !(entity instanceof Mob mob) || !mob.isAlive() || mob.hurtTime > 0
                || (tracked != null && !tracked.combatAllowed) || ClientBodies.severed(mob.getId()) != 0
                || mob.isUsingItem() || mob.getMainHandItem().isEmpty()) return null;
        Access host = HOST.get(mob.getClass());
        if (host == null || HundredYearsWar.holdingGun(mob)) return null;
        try {
            boolean active = Boolean.TRUE.equals(host.active.invoke(mob));
            if (!active && !host.soldier) return null;
            Object player = host.animation.invoke(mob);
            if (player == null || !Boolean.TRUE.equals(READER.active.invoke(player))) return null;
            Object weapon = READER.attributes.invoke(null, mob.getMainHandItem());
            if (!active && weapon == null) return null;
            boolean both = weapon != null && mob.getOffhandItem().isEmpty()
                    && Boolean.TRUE.equals(READER.twoHanded.invoke(weapon));
            Quaternionf chest = new Quaternionf();
            pose.lerpPart(Skeleton.BODY, delta, new double[3], chest);
            if (chest.transformPositiveY(new Vector3f()).y < .65f) return null;
            var frame = READER.frame(player, delta, both, mob.getMainArm() == HumanoidArm.LEFT);
            return new AttackPose(pose, delta, frame, active);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException problem) {
            if (!warned) RagdollForge.LOG.warn("Cannot sample optional combat animation, using rig motion", problem);
            warned = true;
            return null;
        }
    }
}
