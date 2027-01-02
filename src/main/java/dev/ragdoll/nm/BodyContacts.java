package dev.ragdoll.nm;

import dev.ragdoll.pose.Bounds;
import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Resolve body pairs from one snapshot, before stepping the bodies in their local terrain worlds. */
public final class BodyContacts {
    private static final double SLOP = 0.012;
    static final double LOCAL_IMPULSE_SHARE = 0.72;
    private static final double MAX_PART_SPEED_CHANGE = 5.0;
    // Only a whole-body collision at this closing speed briefly takes priority over navigation.
    private static final double BODY_IMPACT_SPEED = 2.0;
    private static final int MAX_CONTACTS_PER_PAIR = 6;
    private static final Comparator<Snapshot> BY_LEFT_EDGE = Comparator.comparingDouble(s -> s.bounds.minX);
    private static final Comparator<Contact> STRONGEST_FIRST =
            Comparator.comparingDouble((Contact c) -> c.impulse.lengthSquared()).reversed();

    private BodyContacts() {}

    public static void resolve(List<NmBody> bodies) {
        resolve(bodies, false, false);
    }

    public static void resolve(List<NmBody> bodies, boolean cullSeparatedParts) {
        resolve(bodies, cullSeparatedParts, false);
    }

    public static void resolve(List<NmBody> bodies, boolean cullSeparatedParts, boolean ignoreLivingCorpseContacts) {
        if (bodies.size() < 2) return;
        List<Snapshot> snapshots = new ArrayList<>(bodies.size());
        for (NmBody body : bodies) {
            if (body.acceptsBodyContacts()) snapshots.add(new Snapshot(body));
        }
        snapshots.sort(BY_LEFT_EDGE);
        for (int i = 0; i < snapshots.size(); i++) {
            Snapshot a = snapshots.get(i);
            for (int j = i + 1; j < snapshots.size(); j++) {
                Snapshot b = snapshots.get(j);
                if (b.bounds.minX > a.bounds.maxX) break;
                // The step planner already guides the legs over this specific resting
                // corpse. Feeding the keyed foot's speed back as an impact can launch the walker.
                if (shouldCollide(a.sleeping, a.corpse, b.sleeping, b.corpse, ignoreLivingCorpseContacts)
                        && a.bounds.intersects(b.bounds)
                        && !a.body.steppingOver(b.body) && !b.body.steppingOver(a.body)) {
                    resolvePair(a, b, cullSeparatedParts);
                }
            }
        }
    }

    public static boolean shouldCollide(boolean sleepingA, boolean corpseA, boolean sleepingB, boolean corpseB,
                                        boolean ignoreLivingCorpseContacts) {
        if (sleepingA && sleepingB) return false;
        return !ignoreLivingCorpseContacts || corpseA == corpseB;
    }

    private static final class Snapshot {
        final NmBody body;
        final boolean sleeping;
        final boolean corpse;
        final V3 hips;
        final V3 velocity;
        final Bounds bounds;
        private Part[] parts;
        private Bounds partBounds;

        Snapshot(NmBody body) {
            this.body = body;
            hips = vector(body.hipsMc());
            sleeping = body.corpseSleeping();
            corpse = body.phase == NmBody.Phase.DEAD;
            velocity = sleeping ? new V3(0, 0, 0) : vector(body.motionMc());
            bounds = new Bounds(hips, hips).expand(1.35).stretch(velocity.multiply(NmBody.DT));
        }

        Part[] parts() {
            if (parts == null) parts = body.contactParts();
            return parts;
        }

        Bounds partBounds() {
            if (partBounds != null) return partBounds;
            // Keep the six extrema in registers instead of allocating a union box per joint.
            Bounds first = parts()[0].bounds;
            double x0 = first.minX, y0 = first.minY, z0 = first.minZ;
            double x1 = first.maxX, y1 = first.maxY, z1 = first.maxZ;
            for (int i = 1; i < parts.length; i++) {
                Bounds b = parts[i].bounds;
                x0 = Math.min(x0, b.minX);
                y0 = Math.min(y0, b.minY);
                z0 = Math.min(z0, b.minZ);
                x1 = Math.max(x1, b.maxX);
                y1 = Math.max(y1, b.maxY);
                z1 = Math.max(z1, b.maxZ);
            }
            partBounds = new Bounds(x0, y0, z0, x1, y1, z1);
            return partBounds;
        }
    }

    static final class Part {
        final int index;
        final V3 center, axis, linear, angular;
        final NmSystem.PartShape shape;
        final Bounds bounds;

        Part(int index, V3 center, V3 axis, V3 linear, V3 angular, NmSystem.PartShape shape) {
            this.index = index;
            this.center = center;
            this.axis = axis;
            this.shape = shape;
            this.linear = linear;
            this.angular = angular;
            double reach = Math.min(0.2, axis.length() * angular.length() * NmBody.DT);
            bounds = new Bounds(center.subtract(axis), center.add(axis)).expand(shape.radius() + SLOP + reach)
                    .stretch(linear.multiply(NmBody.DT));
        }

        V3 velocityAt(V3 point) {
            return linear.add(angular.crossProduct(point.subtract(center)));
        }

        double inverseEffectiveMass(V3 point, V3 direction, double inverseBodyMass) {
            double torque = point.subtract(center).crossProduct(direction).lengthSquared();
            double local = shape.inverseMass() + torque * shape.inverseInertia();
            return M.lerp(inverseBodyMass, local, LOCAL_IMPULSE_SHARE);
        }
    }

    private record Contact(Part a, Part b, V3 pointA, V3 pointB, V3 impulse, double closingSpeed) {}

    private static void resolvePair(Snapshot a, Snapshot b, boolean cullSeparatedParts) {
        Part[] partsA = a.parts(), partsB = b.parts();
        Bounds rightBounds = cullSeparatedParts ? b.partBounds() : null;
        if (rightBounds != null && !a.partBounds().intersects(rightBounds)) return;
        V3 separation = a.hips.subtract(b.hips);
        V3 relativeVelocity = a.velocity.subtract(b.velocity);
        double inverseMassA = a.body.inverseContactMass(), inverseMassB = b.body.inverseContactMass();
        List<Contact> contacts = null;
        for (Part left : partsA) {
            if (rightBounds != null && !left.bounds.intersects(rightBounds)) continue;
            for (Part right : partsB) {
                if (!left.bounds.intersects(right.bounds)) continue;
                Contact contact = contact(left, right, separation, relativeVelocity, inverseMassA, inverseMassB);
                if (contact == null) continue;
                if (contacts == null) contacts = new ArrayList<>();
                contacts.add(contact);
            }
        }
        // Many overlapping capsules can describe the same hit. Limit the manifold and give
        // each part at most one impulse per pair so piled bodies do not amplify that hit.
        if (contacts == null) return;
        contacts.sort(STRONGEST_FIRST);
        boolean[] usedA = new boolean[partsA.length], usedB = new boolean[partsB.length];
        int count = 0;
        for (Contact c : contacts) {
            if (usedA[c.a.index] || usedB[c.b.index]) continue;
            usedA[c.a.index] = usedB[c.b.index] = true;
            a.body.applyBodyContact(c.a.index, c.pointA, c.impulse, c.closingSpeed > BODY_IMPACT_SPEED, c.closingSpeed);
            b.body.applyBodyContact(c.b.index, c.pointB, c.impulse.negate(), c.closingSpeed > BODY_IMPACT_SPEED, c.closingSpeed);
            if (++count == MAX_CONTACTS_PER_PAIR) break;
        }
    }

    private static Contact contact(Part a, Part b, V3 separation, V3 relativeVelocity,
                                   double inverseMassA, double inverseMassB) {
        Closest closest = closestSegments(a.center.subtract(a.axis), a.axis.multiply(2),
                b.center.subtract(b.axis), b.axis.multiply(2));
        V3 difference = closest.a.subtract(closest.b);
        double distance = difference.length();
        V3 normal = distance > 1e-6 ? difference.multiply(1 / distance) : a.center.subtract(b.center).normalize();
        if (normal.lengthSquared() < 1e-6) normal = separation.normalize();
        if (normal.lengthSquared() < 1e-6) normal = new V3(1, 0, 0);

        V3 pointA = closest.a.subtract(normal.multiply(a.shape.radius()));
        V3 pointB = closest.b.add(normal.multiply(b.shape.radius()));
        V3 relative = a.velocityAt(pointA).subtract(b.velocityAt(pointB));
        double approach = relative.dotProduct(normal);
        double depth = a.shape.radius() + b.shape.radius() - distance;
        // A separated pair can close its gap during this tick. Correct the predicted overlap,
        // or let an already overlapping pair separate with a small, capped bias.
        double targetSpeed = depth < 0 ? depth / NmBody.DT
                : M.clamp((depth - SLOP) * 0.32 / NmBody.DT, 0, 1.5);
        double correction = targetSpeed - approach;
        if (correction <= 0.04) return null;
        double effectiveMass = a.inverseEffectiveMass(pointA, normal, inverseMassA)
                + b.inverseEffectiveMass(pointB, normal, inverseMassB);
        double limit = MAX_PART_SPEED_CHANGE / (LOCAL_IMPULSE_SHARE * Math.max(a.shape.inverseMass(), b.shape.inverseMass()));
        double magnitude = Math.min(limit, correction / effectiveMass);
        V3 impulse = normal.multiply(magnitude);

        V3 tangent = relative.subtract(normal.multiply(approach));
        double slip = tangent.length();
        if (slip > 0.04) {
            tangent = tangent.multiply(1 / slip);
            double tangentMass = a.inverseEffectiveMass(pointA, tangent, inverseMassA)
                    + b.inverseEffectiveMass(pointB, tangent, inverseMassB);
            impulse = impulse.subtract(tangent.multiply(Math.min(0.22 * magnitude, slip / tangentMass)));
        }
        return new Contact(a, b, pointA, pointB, impulse, -relativeVelocity.dotProduct(normal));
    }

    private record Closest(V3 a, V3 b) {}

    /** Closest points on two finite segments, including zero-length capsules such as the feet. */
    private static Closest closestSegments(V3 startA, V3 deltaA, V3 startB, V3 deltaB) {
        double lengthA = deltaA.lengthSquared(), lengthB = deltaB.lengthSquared();
        V3 diff = startA.subtract(startB);
        double offsetB = deltaB.dotProduct(diff);
        double s = 0, t = 0;
        if (lengthA > 1e-10) {
            double offsetA = deltaA.dotProduct(diff);
            if (lengthB > 1e-10) {
                double cross = deltaA.dotProduct(deltaB);
                double denominator = lengthA * lengthB - cross * cross;
                if (denominator > 1e-10) s = M.clamp((cross * offsetB - offsetA * lengthB) / denominator, 0, 1);
                t = (cross * s + offsetB) / lengthB;
                if (t < 0 || t > 1) {
                    t = M.clamp(t, 0, 1);
                    s = M.clamp((cross * t - offsetA) / lengthA, 0, 1);
                }
            } else {
                s = M.clamp(-offsetA / lengthA, 0, 1);
            }
        } else if (lengthB > 1e-10) {
            t = M.clamp(offsetB / lengthB, 0, 1);
        }
        return new Closest(startA.add(deltaA.multiply(s)), startB.add(deltaB.multiply(t)));
    }

    private static V3 vector(double[] v) { return new V3(v[0], v[1], v[2]); }
}

