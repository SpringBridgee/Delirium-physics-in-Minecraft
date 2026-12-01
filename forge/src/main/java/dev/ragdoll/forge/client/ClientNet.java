package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import java.util.List;

/** Client side of the three messages (run on the client thread). */
public final class ClientNet {
    private ClientNet() {}

    public static void state(int id, double[] state, boolean combatAllowed, int shotAge, int severed) {
        ClientBodies.setSevered(id,severed);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity e = mc.level.getEntity(id);
        if (e instanceof RagdollEntity r) r.receiveState(state);   // corpse
        else ClientBodies.receive(id, state, combatAllowed, shotAge);  // living body, possibly before spawn
    }

    public static void drop(int id) {
        ClientBodies.remove(id);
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
