package dev.ragdoll.forge.client;

import dev.ragdoll.entity.PoseSource;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Quaternionf;

public final class ClientBodies {
   private static final int SPAWN_GRACE_TICKS = 10;
   private static final Map<Integer, ClientBodies.Pose> POSES = new HashMap<>();

   private ClientBodies() {
   }

   public static void receive(int entityId, double[] state) {
      ClientBodies.Pose p = POSES.get(entityId);
      if (p == null) {
         p = new ClientBodies.Pose();
         System.arraycopy(state, 0, p.cur, 0, state.length);
         System.arraycopy(state, 0, p.prev, 0, state.length);
         POSES.put(entityId, p);
      }

      System.arraycopy(state, 0, p.net, 0, state.length);
      p.missingTicks = 0;
   }

   public static ClientBodies.Pose get(int entityId) {
      return POSES.get(entityId);
   }

   public static void tick(ClientLevel level) {
      Iterator<Entry<Integer, ClientBodies.Pose>> it = POSES.entrySet().iterator();

      while (it.hasNext()) {
         Entry<Integer, ClientBodies.Pose> entry = it.next();
         ClientBodies.Pose p = entry.getValue();
         if (level.getEntity(entry.getKey()) == null) {
            if (++p.missingTicks > 10) {
               it.remove();
            }
         } else {
            p.missingTicks = 0;
            System.arraycopy(p.cur, 0, p.prev, 0, p.cur.length);
            System.arraycopy(p.net, 0, p.cur, 0, p.net.length);
            if(level.getEntity(entry.getKey()) instanceof net.minecraft.world.entity.LivingEntity living) RunPose.tick(living,p);
         }
      }
   }

   public static void remove(int entityId) {
      POSES.remove(entityId);
   }

   public static void clear() {
      POSES.clear();
      RunPose.clear();
   }

   public static final class Pose implements PoseSource {
      final double[] net = new double[70];
      final double[] cur = new double[70];
      final double[] prev = new double[70];
      int missingTicks;

      @Override
      public void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut) {
         int o = part * 7;

         for (int i = 0; i < 3; i++) {
            tOut[i] = this.prev[o + i] + (this.cur[o + i] - this.prev[o + i]) * tickDelta;
         }

         Quaternionf a = new Quaternionf((float)this.prev[o + 3], (float)this.prev[o + 4], (float)this.prev[o + 5], (float)this.prev[o + 6]);
         Quaternionf b = new Quaternionf((float)this.cur[o + 3], (float)this.cur[o + 4], (float)this.cur[o + 5], (float)this.cur[o + 6]);
         a.slerp(b, tickDelta, qOut);
      }
   }
}
