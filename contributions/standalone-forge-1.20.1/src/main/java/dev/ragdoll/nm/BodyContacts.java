package dev.ragdoll.nm;

import dev.ragdoll.pose.Bounds;
import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class BodyContacts {
   private static final double SLOP = 0.012;
   static final double LOCAL_IMPULSE_SHARE = 0.72;
   private static final double MAX_PART_SPEED_CHANGE = 5.0;
   private static final int MAX_CONTACTS_PER_PAIR = 6;

   private BodyContacts() {
   }

   static Bounds sweptBounds(Part[] parts) {
      double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX;
      double maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
      for(Part part:parts) {
         Bounds b=part.bounds;
         minX=Math.min(minX,b.minX);minY=Math.min(minY,b.minY);minZ=Math.min(minZ,b.minZ);
         maxX=Math.max(maxX,b.maxX);maxY=Math.max(maxY,b.maxY);maxZ=Math.max(maxZ,b.maxZ);
      }
      return new Bounds(minX,minY,minZ,maxX,maxY,maxZ);
   }

   public static void resolve(List<NmBody> bodies) {
      if (bodies.size() >= 2) {
         List<BodyContacts.Snapshot> snapshots = new ArrayList<>(bodies.size());

         for (NmBody body : bodies) {
            if (body.acceptsBodyContacts()) {
               snapshots.add(new BodyContacts.Snapshot(body));
            }
         }

         snapshots.sort(Comparator.comparingDouble(s -> s.bounds.minX));

         for (int i = 0; i < snapshots.size(); i++) {
            BodyContacts.Snapshot a = snapshots.get(i);

            for (int j = i + 1; j < snapshots.size(); j++) {
               BodyContacts.Snapshot b = snapshots.get(j);
               if (b.bounds.minX > a.bounds.maxX) {
                  break;
               }

               if (a.bounds.intersects(b.bounds)) {
                  resolvePair(a, b);
               }
            }
         }
      }
   }

   private static void resolvePair(BodyContacts.Snapshot a, BodyContacts.Snapshot b) {
      BodyContacts.Part[] partsA = a.parts();
      BodyContacts.Part[] partsB = b.parts();
      // The hip box is intentionally generous. Reject gaps between the actual
      // swept limb bounds before effective-mass queries and all limb pair tests.
      if (!a.partBounds.intersects(b.partBounds)) return;
      V3 separation = a.hips.subtract(b.hips);
      double inverseMassA = a.body.inverseContactMass();
      double inverseMassB = b.body.inverseContactMass();
      List<BodyContacts.Contact> contacts = new ArrayList<>();

      for (BodyContacts.Part left : partsA) {
         for (BodyContacts.Part right : partsB) {
            if (left.bounds.intersects(right.bounds)) {
               BodyContacts.Contact contact = contact(left, right, separation, inverseMassA, inverseMassB);
               if (contact != null) {
                  contacts.add(contact);
               }
            }
         }
      }

      contacts.sort(Comparator.<BodyContacts.Contact>comparingDouble(c -> c.impulse.lengthSquared()).reversed());
      if (!contacts.isEmpty()) {
         boolean[] usedA = new boolean[partsA.length];
         boolean[] usedB = new boolean[partsB.length];
         int count = 0;

         for (BodyContacts.Contact c : contacts) {
            if (!usedA[c.a.index] && !usedB[c.b.index]) {
               usedA[c.a.index] = usedB[c.b.index] = true;
               a.body.applyBodyContact(c.a.index, c.pointA, c.impulse);
               b.body.applyBodyContact(c.b.index, c.pointB, c.impulse.negate());
               if (++count == 6) {
                  break;
               }
            }
         }
      }
   }

   private static BodyContacts.Contact contact(BodyContacts.Part a, BodyContacts.Part b, V3 separation, double inverseMassA, double inverseMassB) {
      BodyContacts.Closest closest = closestSegments(a.center.subtract(a.axis), a.axis.multiply(2.0), b.center.subtract(b.axis), b.axis.multiply(2.0));
      V3 difference = closest.a.subtract(closest.b);
      double distance = difference.length();
      V3 normal = distance > 1.0E-6 ? difference.multiply(1.0 / distance) : a.center.subtract(b.center).normalize();
      if (normal.lengthSquared() < 1.0E-6) {
         normal = separation.normalize();
      }

      if (normal.lengthSquared() < 1.0E-6) {
         normal = new V3(1.0, 0.0, 0.0);
      }

      V3 pointA = closest.a.subtract(normal.multiply(a.shape.radius()));
      V3 pointB = closest.b.add(normal.multiply(b.shape.radius()));
      V3 relative = a.velocityAt(pointA).subtract(b.velocityAt(pointB));
      double approach = relative.dotProduct(normal);
      double depth = a.shape.radius() + b.shape.radius() - distance;
      double targetSpeed = depth < 0.0 ? depth / 0.05F : M.clamp((depth - 0.012) * 0.32 / 0.05F, 0.0, 1.5);
      double correction = targetSpeed - approach;
      if (correction <= 0.04) {
         return null;
      } else {
         double effectiveMass = a.inverseEffectiveMass(pointA, normal, inverseMassA) + b.inverseEffectiveMass(pointB, normal, inverseMassB);
         double limit = 5.0 / (0.72 * Math.max(a.shape.inverseMass(), b.shape.inverseMass()));
         double magnitude = Math.min(limit, correction / effectiveMass);
         V3 impulse = normal.multiply(magnitude);
         V3 tangent = relative.subtract(normal.multiply(approach));
         double slip = tangent.length();
         if (slip > 0.04) {
            tangent = tangent.multiply(1.0 / slip);
            double tangentMass = a.inverseEffectiveMass(pointA, tangent, inverseMassA) + b.inverseEffectiveMass(pointB, tangent, inverseMassB);
            impulse = impulse.subtract(tangent.multiply(Math.min(0.22 * magnitude, slip / tangentMass)));
         }

         return new BodyContacts.Contact(a, b, pointA, pointB, impulse);
      }
   }

   private static BodyContacts.Closest closestSegments(V3 startA, V3 deltaA, V3 startB, V3 deltaB) {
      double lengthA = deltaA.lengthSquared();
      double lengthB = deltaB.lengthSquared();
      V3 diff = startA.subtract(startB);
      double offsetB = deltaB.dotProduct(diff);
      double s = 0.0;
      double t = 0.0;
      if (lengthA > 1.0E-10) {
         double offsetA = deltaA.dotProduct(diff);
         if (lengthB > 1.0E-10) {
            double cross = deltaA.dotProduct(deltaB);
            double denominator = lengthA * lengthB - cross * cross;
            if (denominator > 1.0E-10) {
               s = M.clamp((cross * offsetB - offsetA * lengthB) / denominator, 0.0, 1.0);
            }

            t = (cross * s + offsetB) / lengthB;
            if (t < 0.0 || t > 1.0) {
               t = M.clamp(t, 0.0, 1.0);
               s = M.clamp((cross * t - offsetA) / lengthA, 0.0, 1.0);
            }
         } else {
            s = M.clamp(-offsetA / lengthA, 0.0, 1.0);
         }
      } else if (lengthB > 1.0E-10) {
         t = M.clamp(offsetB / lengthB, 0.0, 1.0);
      }

      return new BodyContacts.Closest(startA.add(deltaA.multiply(s)), startB.add(deltaB.multiply(t)));
   }

   private static V3 vector(double[] v) {
      return new V3(v[0], v[1], v[2]);
   }

   private record Closest(V3 a, V3 b) {
   }

   private record Contact(BodyContacts.Part a, BodyContacts.Part b, V3 pointA, V3 pointB, V3 impulse) {
   }

   static final class Part {
      final int index;
      final V3 center;
      final V3 axis;
      final V3 linear;
      final V3 angular;
      final NmSystem.PartShape shape;
      final Bounds bounds;

      Part(int index, V3 center, V3 axis, V3 linear, V3 angular, NmSystem.PartShape shape) {
         this.index = index;
         this.center = center;
         this.axis = axis;
         this.shape = shape;
         this.linear = linear;
         this.angular = angular;
         double reach = Math.min(0.2, axis.length() * angular.length() * 0.05F);
         this.bounds = new Bounds(center.subtract(axis), center.add(axis)).expand(shape.radius() + 0.012 + reach).stretch(linear.multiply(0.05F));
      }

      V3 velocityAt(V3 point) {
         return this.linear.add(this.angular.crossProduct(point.subtract(this.center)));
      }

      double inverseEffectiveMass(V3 point, V3 direction, double inverseBodyMass) {
         double torque = point.subtract(this.center).crossProduct(direction).lengthSquared();
         double local = this.shape.inverseMass() + torque * this.shape.inverseInertia();
         return M.lerp(inverseBodyMass, local, 0.72);
      }
   }

   private static final class Snapshot {
      final NmBody body;
      final V3 hips;
      final Bounds bounds;
      private BodyContacts.Part[] parts;
      private Bounds partBounds;

      Snapshot(NmBody body) {
         this.body = body;
         this.hips = BodyContacts.vector(body.hipsMc());
         V3 travel = BodyContacts.vector(body.motionMc()).multiply(0.05F);
         this.bounds = new Bounds(this.hips, this.hips).expand(1.35).stretch(travel);
      }

      BodyContacts.Part[] parts() {
         if (this.parts == null) {
            this.parts = this.body.contactParts();
            this.partBounds=this.parts.length==0?this.bounds:sweptBounds(this.parts);
         }

         return this.parts;
      }
   }
}
