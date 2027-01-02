package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.forge.body.ItemPhysics;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.forge.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Client side of network messages (run on the client thread). */
public final class ClientNet {
    private ClientNet() {}

    private static final int ITEM_GRACE_TICKS = 10;

    private static final class PendingItem {
        final Net.ItemPose pose;
        int age;

        PendingItem(Net.ItemPose pose) {
            this.pose = pose;
        }
    }

    private static final Map<Integer, PendingItem> PENDING_ITEMS = new HashMap<>();

    public static void itemPose(Net.ItemPose message) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(message.id()) instanceof ItemEntity item) {
            var state = ItemPhysics.state(item);
            if (state != null) {
                state.receiveSnapshot(item, message.center(), message.orientation(),
                        message.velocity(), message.angular(), message.sleeping());
                return;
            }
        }
        PENDING_ITEMS.put(message.id(), new PendingItem(message));
    }

    public static Net.ItemPose consumePendingItemPose(int entityId) {
        PendingItem entry = PENDING_ITEMS.remove(entityId);
        return entry == null ? null : entry.pose;
    }

    public static void tickItems() {
        if (PENDING_ITEMS.isEmpty()) return;
        Iterator<Map.Entry<Integer, PendingItem>> it = PENDING_ITEMS.entrySet().iterator();
        while (it.hasNext()) {
            PendingItem entry = it.next().getValue();
            if (++entry.age > ITEM_GRACE_TICKS) it.remove();
        }
    }

    public static void removeItem(int entityId) {
        PENDING_ITEMS.remove(entityId);
    }

    public static void clearItems() {
        PENDING_ITEMS.clear();
    }

    public static void state(int id, double[] state, boolean combatAllowed, int shotAge, int severed) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        ClientBodies.setSevered(id, severed);
        Entity e = mc.level.getEntity(id);
        if (e instanceof RagdollEntity r) r.receiveState(state, severed);   // corpse
        else ClientBodies.receive(id, state, combatAllowed, shotAge);  // living body, possibly before spawn
    }

    public static void corpseCreated(int id) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity host) {
            host.getPersistentData().putBoolean("RagdollCorpseCreated", true);
            ClientBodies.remove(id);
        }
    }

    public static void drop(int id) {
        ClientBodies.remove(id);
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(id) instanceof RagdollEntity ragdoll) ragdoll.clearClientState();
    }

    public static void gait(int id, AnimationFrames.Gait gait) {
        if (Minecraft.getInstance().level != null) ClientBodies.receiveGait(id, gait);
    }

    public static void wounds(int id, List<float[]> arrows) {
        ClientWounds.set(id, arrows);
    }

    public static void shot(int id) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null
                && minecraft.level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity living) {
            dev.ragdoll.forge.body.AnimationCombat.shot(living);
        }
    }
}
