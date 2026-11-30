package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

public final class Wounds {
   public static final int MAX_ARROWS = 12;
   private static final Map<Entity, List<Wounds.Arrow>> ARROWS = new WeakHashMap<>();
   private static final DustParticleOptions MIST = new DustParticleOptions(new Vector3f(0.45F, 0.02F, 0.02F), 1.0F);

   private Wounds() {
   }

   public static Wounds.Entry entry(double[] state, double[] from, double[] dir, double maxLen) {
      if (state == null) {
         return null;
      } else {
         double[] d = M.norm(dir);
         Wounds.Entry best = null;
         double bestS = 1.0E9;

         for (int p = 0; p < 10; p++) {
            int o = p * 7;
            double[] qi = M.qConj(new double[]{state[o + 3], state[o + 4], state[o + 5], state[o + 6]});
            double[] lo = M.rot(qi, M.sub(from, new double[]{state[o], state[o + 1], state[o + 2]}));
            double[] ld = M.rot(qi, d);
            double s0 = 0.0;
            double s1 = maxLen;
            boolean miss = false;

            for (int a = 0; a < 3 && !miss; a++) {
               double mn = Skeleton.LMIN[p][a];
               double mx = Skeleton.LMAX[p][a];
               if (Math.abs(ld[a]) < 1.0E-9) {
                  if (lo[a] < mn || lo[a] > mx) {
                     miss = true;
                  }
               } else {
                  double ta = (mn - lo[a]) / ld[a];
                  double tb = (mx - lo[a]) / ld[a];
                  if (ta > tb) {
                     double t = ta;
                     ta = tb;
                     tb = t;
                  }

                  s0 = Math.max(s0, ta);
                  s1 = Math.min(s1, tb);
                  if (s0 > s1) {
                     miss = true;
                  }
               }
            }

            if (!miss && s0 < bestS) {
               bestS = s0;
               best = new Wounds.Entry(p, M.add(from, M.mul(d, s0)), M.add(lo, M.mul(ld, s0)), ld);
            }
         }

         return best;
      }
   }

   public static Wounds.Entry addArrow(Entity owner, double[] state, double[] fromMc, double[] dirMc) {
      Wounds.Entry e = entry(state, fromMc, dirMc, 12.0);
      if (e == null) {
         return null;
      } else {
         double[] l = M.add(e.local(), M.mul(e.localDir(), 0.09375));
         double[] ld = e.localDir();
         Wounds.Arrow arrow = new Wounds.Arrow(
            e.part(), (float)(-16.0 * l[0]), (float)(-16.0 * l[1]), (float)(16.0 * l[2]), (float)(-ld[0]), (float)(-ld[1]), (float)ld[2]
         );
         List<Wounds.Arrow> list = ARROWS.computeIfAbsent(owner, k -> new ArrayList<>());
         if (list.size() >= 12) {
            list.remove(0);
         }

         list.add(arrow);
         sendTracking(owner);
         return e;
      }
   }

   public static void bleedAt(ServerLevel level, double[] state, double[] fromMc, double[] dirMc, double[] fallback, double strength) {
      Wounds.Entry e = entry(state, fromMc, dirMc, 12.0);
      double[] at = e != null ? M.sub(e.world(), M.mul(M.norm(dirMc), 0.04)) : fallback;
      bleed(level, at, dirMc, strength);
   }

   public static void transfer(Entity from, Entity to) {
      List<Wounds.Arrow> list = ARROWS.remove(from);
      if (list != null) {
         ARROWS.put(to, list);
         sendTracking(from);
         sendTracking(to);
      }
   }

   private static Net.Wounds message(Entity e) {
      List<float[]> out = new ArrayList<>();

      for (Wounds.Arrow a : ARROWS.getOrDefault(e, List.of())) {
         out.add(new float[]{a.part(), a.px(), a.py(), a.pz(), a.dx(), a.dy(), a.dz()});
      }

      return new Net.Wounds(e.getId(), out);
   }

   public static void sendTracking(Entity e) {
      Net.toTracking(e, message(e));
   }

   public static void send(Entity e, ServerPlayer player) {
      Net.toPlayer(player, message(e));
   }

   public static boolean has(Entity e) {
      List<Wounds.Arrow> l = ARROWS.get(e);
      return l != null && !l.isEmpty();
   }

   public static void bleed(ServerLevel level, double[] at, double[] dirMc, double strength) {
      if (at != null) {
         BlockParticleOption chunk = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());
         BlockParticleOption dark = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState());
         double[] back = M.mul(M.norm(dirMc), -1.0);
         RandomSource rnd = level.getRandom();
         int n = (int)Math.round(10.0 * strength) + 2;

         for (int i = 0; i < n; i++) {
            double sx = back[0] * 0.25 + (rnd.nextDouble() - 0.5) * 0.25;
            double sy = back[1] * 0.25 + rnd.nextDouble() * 0.2;
            double sz = back[2] * 0.25 + (rnd.nextDouble() - 0.5) * 0.25;
            level.sendParticles(i % 3 == 0 ? dark : chunk, at[0], at[1], at[2], 0, sx, sy, sz, 1.0);
         }

         level.sendParticles(MIST, at[0], at[1], at[2], (int)Math.round(6.0 * strength) + 1, 0.08, 0.08, 0.08, 0.02);
      }
   }

   public record Arrow(int part, float px, float py, float pz, float dx, float dy, float dz) {
   }

   public record Entry(int part, double[] world, double[] local, double[] localDir) {
   }
}
