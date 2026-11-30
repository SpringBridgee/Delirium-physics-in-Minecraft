package dev.ragdoll.forge.client;

import dev.ragdoll.forge.entity.RagdollEntity;
import java.util.List;
import net.minecraft.client.Minecraft;

public final class ClientNet {
   private ClientNet() {
   }

   public static void state(int id, double[] state) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null) {
         if (mc.level.getEntity(id) instanceof RagdollEntity r) {
            r.receiveState(state);
         } else {
            ClientBodies.receive(id, state);
         }
      }
   }

   public static void shot(int id) {
      Minecraft mc=Minecraft.getInstance();
      if(mc.level!=null && mc.level.getEntity(id) instanceof net.minecraft.world.entity.LivingEntity living) CombatPose.shot(living);
   }

   public static void drop(int id) {
      ClientBodies.remove(id);
   }

   public static void wounds(int id, List<float[]> arrows) {
      ClientWounds.set(id, arrows);
   }
}
