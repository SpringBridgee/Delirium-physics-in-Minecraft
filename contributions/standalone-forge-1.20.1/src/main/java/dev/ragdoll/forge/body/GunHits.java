package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.Tacz;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

final class GunHits {
   private static final Map<Entity, GunHits.Batch> PENDING = new IdentityHashMap<>();

   private GunHits() {
   }

   static boolean has(Entity target, Entity bullet) {
      GunHits.Batch b = PENDING.get(target);
      return b != null && b.bullets.contains(bullet.getId());
   }

   static void add(Entity target, Entity bullet, float damage, Vec3 fallbackFrom) {
      GunHits.Batch batch = PENDING.computeIfAbsent(target, t -> new GunHits.Batch(Tacz.profile(bullet)));
      if (!batch.bullets.add(bullet.getId())) {
         int i = batch.pellets.size() - 1;
         if (i >= 0) {
            GunHits.Pellet p = batch.pellets.get(i);
            batch.pellets.set(i, new GunHits.Pellet(p.from, p.dir, p.damage + damage, p.headshot));
         }
      } else {
         Vec3 v = bullet.getDeltaMovement();
         if (v.lengthSqr() < 1.0E-6) {
            Vec3 at = target.getBoundingBox().getCenter();
            v = at.subtract(fallbackFrom != null ? fallbackFrom : bullet.position());
            if (v.lengthSqr() < 1.0E-6) {
               v = new Vec3(0.0, 0.0, 1.0);
            }
         }

         Vec3 dir = v.normalize();
         Vec3 from = bullet.position().subtract(dir.scale(1.5));
         batch.pellets
            .add(
               new GunHits.Pellet(
                  new double[]{from.x, from.y, from.z},
                  new double[]{dir.x, dir.y, dir.z},
                  damage,
                  Tacz.headshot(bullet)
               )
            );
      }
   }

   static void transfer(Entity from, Entity to) {
      GunHits.Batch b = PENDING.remove(from);
      if (b != null) {
         GunHits.Batch into = PENDING.get(to);
         if (into == null) {
            PENDING.put(to, b);
         } else {
            into.pellets.addAll(b.pellets);
            into.bullets.addAll(b.bullets);
         }
      }
   }

   static Map<Entity, GunHits.Batch> drain() {
      if (PENDING.isEmpty()) {
         return Map.of();
      } else {
         Map<Entity, GunHits.Batch> out = new IdentityHashMap<>(PENDING);
         PENDING.clear();
         return out;
      }
   }

   static final class Batch {
      final Tacz.Profile profile;
      final List<GunHits.Pellet> pellets = new ArrayList<>();
      final Set<Integer> bullets = new HashSet<>();

      Batch(Tacz.Profile profile) {
         this.profile = profile;
      }

      float damage() {
         float d = 0.0F;

         for (GunHits.Pellet p : this.pellets) {
            d += p.damage;
         }

         return d;
      }
   }

   record Pellet(double[] from, double[] dir, float damage, boolean headshot) {
   }
}
