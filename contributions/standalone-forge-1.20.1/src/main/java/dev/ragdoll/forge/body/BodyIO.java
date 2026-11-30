package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class BodyIO {
   private static final Map<Entity,double[]> SENT=new WeakHashMap<>();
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
      if(PoseUpdates.identical(SENT.get(entity),state)) return;
      double[] snapshot=state.clone();
      Net.toTracking(entity, new Net.State(entity.getId(), snapshot));
      SENT.put(entity,snapshot);
   }

   public static void sendState(int entityId, double[] state, ServerPlayer player) {
      Net.toPlayer(player, new Net.State(entityId, (double[])state.clone()));
   }

   public static void sendDrop(Entity entity) {
      SENT.remove(entity);
      Net.toTracking(entity, new Net.Drop(entity.getId()));
   }

   public static AABB bounds(double[] state) {
      double minX=1e18,minY=1e18,minZ=1e18,maxX=-1e18,maxY=-1e18,maxZ=-1e18;
      for (int p = 0; p < 10; p++) {
         int o = p * 7;
         double qx=state[o+3],qy=state[o+4],qz=state[o+5],qw=state[o+6];
         for (int c = 0; c < 8; c++) {
            double[] v=Skeleton.BIND[p][c];
            double tx=(qy*v[2]-qz*v[1])*2,ty=(qz*v[0]-qx*v[2])*2,tz=(qx*v[1]-qy*v[0])*2;
            double x=state[o]+((v[0]+tx*qw)+(qy*tz-qz*ty));
            double y=state[o+1]+((v[1]+ty*qw)+(qz*tx-qx*tz));
            double z=state[o+2]+((v[2]+tz*qw)+(qx*ty-qy*tx));
            minX=Math.min(minX,x);minY=Math.min(minY,y);minZ=Math.min(minZ,z);
            maxX=Math.max(maxX,x);maxY=Math.max(maxY,y);maxZ=Math.max(maxZ,z);
         }
      }
      return new AABB(minX,minY,minZ,maxX,maxY,maxZ);
   }
}
