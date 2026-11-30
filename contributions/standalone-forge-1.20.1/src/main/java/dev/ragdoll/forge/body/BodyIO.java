package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class BodyIO {
   private BodyIO() {
   }

   public static List<double[]> collectTerrain(Level level, double[] center) {
      return collectTerrain(level, terrainAround(center));
   }

   public static void refreshTerrain(Level level, NmBody body, boolean refreshMesh) {
      double[] motion = body.motionMc();
      boolean falling = body.needsFallTerrain(motion[1]);
      if (refreshMesh || falling) {
         AABB query = terrainAround(body.hipsMc());
         if (falling) {
            query = query.expandTowards(
               Mth.clamp(motion[0] * 0.05F, -6.0, 6.0), Mth.clamp(motion[1] * 0.05F, -12.0, 0.0), Mth.clamp(motion[2] * 0.05F, -6.0, 6.0)
            );
         }

         List<double[]> terrain = collectTerrain(level, query);
         body.setTerrain(terrain);
         body.setFallTerrain(terrain, motion);
      }
   }

   private static AABB terrainAround(double[] center) {
      return new AABB(center[0] - 3.0, center[1] - 2.5, center[2] - 3.0, center[0] + 3.0, center[1] + 3.0, center[2] + 3.0);
   }

   private static List<double[]> collectTerrain(Level level, AABB query) {
      List<double[]> out = new ArrayList<>();

      for (VoxelShape shape : level.getBlockCollisions(null, query)) {
         for (AABB b : shape.toAabbs()) {
            out.add(new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
         }
      }

      return out;
   }

   public static void sendState(Entity entity, double[] state) {
      Net.toTracking(entity, new Net.State(entity.getId(), (double[])state.clone()));
   }

   public static void sendState(int entityId, double[] state, ServerPlayer player) {
      Net.toPlayer(player, new Net.State(entityId, (double[])state.clone()));
   }

   public static void sendDrop(Entity entity) {
      Net.toTracking(entity, new Net.Drop(entity.getId()));
   }

   public static AABB bounds(double[] state) {
      double[] mn = new double[]{1.0E18, 1.0E18, 1.0E18};
      double[] mx = new double[]{-1.0E18, -1.0E18, -1.0E18};

      for (int p = 0; p < 10; p++) {
         int o = p * 7;
         double[] q = new double[]{state[o + 3], state[o + 4], state[o + 5], state[o + 6]};

         for (int c = 0; c < 8; c++) {
            double[] w = M.add(new double[]{state[o], state[o + 1], state[o + 2]}, M.rot(q, Skeleton.BIND[p][c]));

            for (int i = 0; i < 3; i++) {
               mn[i] = Math.min(mn[i], w[i]);
               mx[i] = Math.max(mx[i], w[i]);
            }
         }
      }

      return new AABB(mn[0], mn[1], mn[2], mx[0], mx[1], mx[2]);
   }
}
