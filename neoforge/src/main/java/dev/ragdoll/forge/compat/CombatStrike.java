package dev.ragdoll.forge.compat;

import java.lang.reflect.Method;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Read the selected server-side attack before the combat mod advances its combo. */
public enum CombatStrike {
    NONE, SWING, SPEAR_THRUST;

    static CombatStrike classify(String category, String shape, String animation) {
        if (("spear".equals(category) || "pike".equals(category)) && "FORWARD_BOX".equals(shape)
                && animation != null && (animation.contains("stab") || animation.contains("thrust"))) {
            return SPEAR_THRUST;
        }
        return SWING;
    }

    public record Selection(CombatStrike strike, String category, String animation, String shape, boolean mirrored, ItemStack weapon) {
        public Selection {
            if (category == null) category = "";
            if (animation == null) animation = "";
        }

        public boolean blunt() {
            // Some mods inherit SwordItem for hammers. BC's "battlestaff" category is also
            // used by twinblades, so leave that ambiguous category to the item and animation.
            return switch (category) {
                case "mace", "hammer", "greathammer", "great_hammer", "warhammer", "war_hammer",
                     "club", "greatclub", "great_club", "maul", "fist", "staff" -> true;
                default -> false;
            };
        }

        public boolean stab() {
            return animation.contains("stab") || animation.contains("thrust");
        }

        /** BC names the starting side. Its client mirrors the clip for offhand XOR left-handed. */
        public Vec3 sweep(float yaw) {
            if (stab()) return Vec3.ZERO;
            boolean up = animation.contains("uppercut") || animation.contains("upward");
            boolean down = animation.contains("slam") || animation.contains("downward");
            boolean slash = animation.contains("slash") || animation.contains("swipe");
            if (!slash && !up && !down) return Vec3.ZERO;
            int side = animation.endsWith("_right") ? -1 : animation.endsWith("_left") ? 1 : 0;
            if (mirrored) side = -side;
            boolean descending = down || animation.contains("vertical") || "VERTICAL_PLANE".equals(shape);
            int rise = up ? 1 : descending ? -1 : 0;
            if (side == 0 && rise == 0) return Vec3.ZERO;
            // At yaw zero MC looks south (+Z), so the wielder's right points west (-X).
            double radians = Math.toRadians(yaw);
            return new Vec3(-Math.cos(radians) * side, rise, -Math.sin(radians) * side).normalize();
        }
    }

    private static final Selection EMPTY = new Selection(NONE, "", "", "", false, null);

    @FunctionalInterface
    private interface Reader {
        Selection read(LivingEntity attacker) throws ReflectiveOperationException;
    }

    private static final Reader UNAVAILABLE = attacker -> EMPTY;
    private static final ClassValue<Reader> READERS = new ClassValue<>() {
        @Override protected Reader computeValue(Class<?> type) {
            try {
                ClassLoader loader = type.getClassLoader();
                Method combo = type.getMethod("getComboCount");
                Method select;
                Method enabled = null, config = null, blacklist = null;
                if (Player.class.isAssignableFrom(type)) {
                    select = Class.forName("net.bettercombat.logic.PlayerAttackHelper", false, loader)
                            .getMethod("getCurrentAttack", Player.class, int.class);
                } else if (isSoldier(type)) {
                    // These units have their own selector and are normally blacklisted by Better Mob Combat.
                    enabled = type.getMethod("usingBetterCombat");
                    select = Class.forName("ydmsama.hundred_years_war.main.utils.BetterCombatCompatBridge", false, loader)
                            .getDeclaredMethod("getCurrentAttack", LivingEntity.class, int.class);
                    if (!select.trySetAccessible()) return UNAVAILABLE;
                } else if (Mob.class.isAssignableFrom(type)) {
                    String root = "me.Thelnfamous1.bettermobcombat.";
                    config = Class.forName(root + "BetterMobCombat", false, loader).getMethod("getServerConfigHelper");
                    blacklist = config.getReturnType().getMethod("isBlacklistedForBetterCombat", Entity.class);
                    select = Class.forName(root + "logic.MobAttackHelper", false, loader)
                            .getMethod("getCurrentAttack", LivingEntity.class, int.class);
                } else return UNAVAILABLE;
                Method attributes = select.getReturnType().getMethod("attributes");
                Method category = attributes.getReturnType().getMethod("category");
                Method attack = select.getReturnType().getMethod("attack");
                Method shape = attack.getReturnType().getMethod("hitbox");
                Method animation = attack.getReturnType().getMethod("animation");
                Method offHand = select.getReturnType().getMethod("isOffHand");
                Method stack = select.getReturnType().getMethod("itemStack");
                Method active = enabled, server = config, excluded = blacklist;
                return attacker -> {
                    if (active != null && !Boolean.TRUE.equals(active.invoke(attacker))) return EMPTY;
                    if (excluded != null && Boolean.TRUE.equals(excluded.invoke(server.invoke(null), attacker))) return EMPTY;
                    int index = (int) combo.invoke(attacker);
                    if (index < 0) return EMPTY;
                    Object hand = select.invoke(null, attacker, index);
                    if (hand == null) return EMPTY;
                    Object action = attack.invoke(hand), weapon = attributes.invoke(hand);
                    if (action == null || weapon == null) return EMPTY;
                    String box = String.valueOf(shape.invoke(action));
                    String clip = String.valueOf(animation.invoke(action));
                    boolean mirror = (boolean) offHand.invoke(hand) ^ (attacker.getMainArm() == HumanoidArm.LEFT);
                    String typeName = (String) category.invoke(weapon);
                    return new Selection(classify(typeName, box, clip), typeName, clip, box,
                            mirror, (ItemStack) stack.invoke(hand));
                };
            } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
                return UNAVAILABLE;
            }
        }
    };

    private static boolean isSoldier(Class<?> type) {
        for (; type != null; type = type.getSuperclass()) {
            if (type.getName().equals("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity")) return true;
        }
        return false;
    }

    public static CombatStrike current(Entity attacker) {
        return select(attacker).strike();
    }

    public static Selection select(Entity attacker) {
        if (!(attacker instanceof LivingEntity living)) return EMPTY;
        try {
            return READERS.get(attacker.getClass()).read(living);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return EMPTY;
        }
    }
}
