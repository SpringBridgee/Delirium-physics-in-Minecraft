package dev.ragdoll.forge.body;

import dev.ragdoll.forge.CorpseEquipmentOptions;
import dev.ragdoll.forge.net.Net;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Manual pickup uses the same inventory and NeoForge events as walking over an item. */
public final class ItemPickup {
    private ItemPickup() {}
    private record Request(ItemEntity item, Player player) {}
    private static final ThreadLocal<Request> MANUAL_PICKUP = new ThreadLocal<>();

    // Enabling physics does not guarantee a body exists. Keep vanilla pickup while
    // waiting for initialization, after a scope change, or if the solver is unavailable.
    static ItemPhysics.State pickupBody(ItemEntity item) {
        if (!ItemPhysics.enabled(item)) return null;
        ItemPhysics.State state = ItemPhysics.state(item);
        return state != null && state.active() && state.shape() != null ? state : null;
    }

    public static boolean blockAutomatic(ItemEntity item, Player player) {
        if (!CorpseEquipmentOptions.rightClickPickup() || !(player instanceof ServerPlayer server)
                || pickupBody(item) == null) return false;
        Request manual = MANUAL_PICKUP.get();
        if (manual != null && manual.item == item && manual.player == player) return false;
        return server.connection != null && server.connection.getConnection().channel() != null
                && server.connection.hasChannel(Net.PickUpItem.TYPE);
    }

    public static void pickUp(Player player) {
        if (player.level().isClientSide || !CorpseEquipmentOptions.rightClickPickup() || !player.isAlive() || player.isSpectator()) return;
        ItemEntity item = aimedAt(player);
        if (item == null || item.hasPickUpDelay()) return;
        MANUAL_PICKUP.set(new Request(item, player));
        try {
            item.playerTouch(player);
        } finally {
            MANUAL_PICKUP.remove();
        }
    }

    public static ItemEntity aimedAt(Player player) {
        double reach = player.entityInteractionRange();
        if (reach <= 0) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(reach));
        Vec3 target = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player)).getLocation();
        double closest = 1;
        ItemEntity selected = null;
        for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, new AABB(eye, target).inflate(.08),
                candidate -> candidate.isAlive() && !candidate.hasPickUpDelay())) {
            ItemPhysics.State physics = pickupBody(item);
            if (physics == null) continue;
            double time = physics.rayTime(item, eye, target);
            if (time < closest) {
                selected = item;
                closest = time;
            }
        }
        return selected;
    }
}
