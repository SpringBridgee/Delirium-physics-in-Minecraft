package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.forge.client.BodyBlood.Appearance;
import dev.ragdoll.forge.client.BodyBlood.Stamp;
import dev.ragdoll.forge.client.BodyBlood.Surface;
import dev.ragdoll.physics.Skeleton;
import org.joml.Vector3f;

import java.util.List;

/** One narrow skin trail. Model Y is negative on the head and starts at zero on the shirt. */
final class HeadTrail extends PixelBlood.Flow {
    static final int START = 16;
    private static final List<PixelBlood.Cell> EDGE = List.of(new PixelBlood.Cell(0, 0, 0));
    record Neck(LimbMesh.DecalPose pose, Appearance appearance, int severed, boolean headAlreadyWet, int missingParts) {}

    // Retain model coordinates only. A turn after the first deposit must not drag the stain
    // around the shirt, or keep the old entity's render matrices alive in the trail cache.
    private record Landing(int part, int axis, int sign, double chin, double collar, int row, int first) {
        double shift() { return collar - chin; }
    }
    private Landing landed;
    private final int originalLength, shirtLength;

    HeadTrail(int length) {
        super(14, START); // Allow for a taller illager head and up to five pixels on the shirt.
        originalLength = length;
        shirtLength = length <= 4 ? 3 : length <= 7 ? 4 : 5;
    }

    void draw(Surface head, Neck neck, VertexConsumer vertices, List<PixelBlood.Cell> cells,
              Stamp stamp, long age, float red, boolean pixelStyle) {
        if (head.axis() == 1) {
            drawFromCap(head, neck, vertices, age, red, pixelStyle);
            return;
        }
        var route = new Route(head, neck, stamp);
        if (due(age)) {
            route.connected = route.connected();
            // Pixels clipped at the chin are neither sources nor already painted shirt cells.
            var visible = cells.stream().filter(cell -> head.hasTexel(stamp.u() + cell.u(stamp.rotation()),
                    stamp.v() + cell.v(stamp.rotation()))).toList();
            advance(visible, stamp.rotation(), age, route);
        }
        boolean showLanding = landed != null && (neck.missingParts & (1 << landed.part)) != 0;
        // On shaded sleeves and backs the translucent red otherwise mixes to grey over a
        // cyan shirt. Retain the texel count and the configured opacity.
        float clothRed = Math.min(1f, red * 1.5f);
        if (showLanding) route.drawCollar(vertices, clothRed, pixelStyle);
        for (var point : trail) {
            double u = stamp.u() + point.u(), v = stamp.v() + point.v();
            if (head.hasTexel(u, v)) {
                if (!neck.headAlreadyWet) head.pixel(vertices, u, v, red, .61f, pixelStyle);
            } else if (showLanding) {
                Surface shirt = route.shirt(landed.part, landed.axis, landed.sign);
                double x = route.column(u, v) + landed.shift(), y = route.row(u, v) + landed.row;
                shirt.pixel(vertices, shirt.u() == 1 ? y : x, shirt.u() == 1 ? x : y, clothRed, .68f, pixelStyle);
            }
        }
    }

    /** Route a crown or chin hit to the nearest rim, then use the same face-to-collar path. */
    private void drawFromCap(Surface cap, Neck neck, VertexConsumer vertices, long age, float red, boolean pixel) {
        double[] p = cap.point();
        int axis = Math.abs(p[0]) > Math.abs(p[2]) ? 0 : 2;
        int sign = p[axis] > 0 ? 1 : -1;
        int tangent = 2 - axis;
        double column = PixelBlood.texel(p[tangent], cap.min()[tangent], cap.max()[tangent]);
        double from = PixelBlood.texel(p[axis], cap.min()[axis], cap.max()[axis]);
        double edge = sign > 0 ? cap.max()[axis] - 1 : cap.min()[axis];
        double row = cap.sign() < 0 ? cap.min()[1] : -1;
        double inset = Math.abs(p[1] - (cap.sign() < 0 ? cap.min()[1] : cap.max()[1])) - .018;
        var face = Surface.onFace(neck.pose, cap.origin(), cap.matrices(), cap.light(), cap.part(),
                cap.min(), cap.max(), new double[3], axis, sign, inset, cap.opacity());
        var start = axis == 0 ? new Stamp(row, column, 0) : new Stamp(column, row, 0);
        if (!neck.headAlreadyWet) {
            for (double i = from; sign * (edge - i) >= 0; i += sign)
                cap.pixel(vertices, axis == 2 ? i : column, axis == 2 ? column : i, red, .61f, pixel);
            face.pixel(vertices, start.u(), start.v(), red, .61f, pixel);
        }
        draw(face, neck, vertices, EDGE, start, age, red, pixel);
    }

    private final class Route implements PixelBlood.Height {
        final Surface head;
        final Neck neck;
        final Stamp stamp;
        private Surface garment;
        private boolean connected;

        Route(Surface head, Neck neck, Stamp stamp) {
            this.head = head;
            this.neck = neck;
            this.stamp = stamp;
        }

        double column(double u, double v) { return head.u() == 1 ? v : u; }
        double row(double u, double v) { return head.u() == 1 ? u : v; }

        void drawCollar(VertexConsumer vertices, float red, boolean pixel) {
            // Paint the actual bottom of the head and the top of the shirt independently.
            // The marks must still hug their own skin when the neck bends or breaks.
            Surface shirt = shirt(landed.part, landed.axis, landed.sign);
            if (landed.part != Skeleton.BODY) {
                // One thin strip across the top of the sleeve. Its vertices must follow the
                // upper arm, never stretch across open air when it swings or is severed.
                edge(head, 1, landed.chin, 1, vertices, red, pixel);
                Surface cap = Surface.onFace(neck.pose, shirt.origin(), shirt.matrices(), shirt.light(),
                        shirt.part(), shirt.min(), shirt.max(), new double[3], 1, -1, 0, shirt.opacity());
                cap.quad(vertices, landed.collar, shirt.min()[0], landed.collar + 1, shirt.max()[0],
                        0, red, .025f, .022f, .38f);
                return;
            }
            double inset = Math.abs(shirt.max()[shirt.axis()]) * shirt.scale() / head.scale();
            int depth = Math.max(1, Math.min(3, (int) Math.ceil(4 - inset)));
            edge(head, 1, landed.chin, depth, vertices, red, pixel);
            edge(shirt, -1, landed.collar, 1, vertices, red, pixel);
        }

        private void edge(Surface side, int vertical, double column, int depth,
                          VertexConsumer vertices, float red, boolean pixel) {
            Surface cap = Surface.onFace(neck.pose, side.origin(), side.matrices(), side.light(), side.part(),
                    side.min(), side.max(), new double[3], 1, vertical, 0, side.opacity());
            double edge = side.sign() < 0 ? side.min()[side.axis()] : side.max()[side.axis()] - 1;
            for (int i = 0; i < depth; ++i) {
                double x = edge - i * side.sign();
                cap.pixel(vertices, side.axis() == 2 ? x : column, side.axis() == 2 ? column : x, red, .55f, pixel);
            }
        }

        Surface shirt(int part, int axis, int sign) {
            if (garment == null || garment.part() != part || garment.axis() != axis || garment.sign() != sign) {
                var appearance = neck.appearance;
                double[] min = Skeleton.BOX_MIN[part], max = Skeleton.BOX_MAX[part];
                if (appearance.illager() && part == Skeleton.BODY) {
                    min = min.clone();
                    max = max.clone();
                    min[2]--;
                    max[2]++;
                }
                double pad = appearance.illager() ? (part == Skeleton.BODY ? .52 : .02) : appearance.skeleton() ? 0 : .27;
                garment = Surface.onFace(neck.pose, head.origin(), head.matrices(), head.light(), part,
                        min, max, new double[3], axis, sign, pad, head.opacity());
            }
            return garment;
        }

        private boolean connected() {
            if ((neck.severed & ((1 << Skeleton.HEAD) | (1 << Skeleton.BODY))) != 0) return false;
            var body = neck.pose.part(Skeleton.BODY);
            // The head and shirt use the same neck pivot, including the larger baby head.
            double dx = head.position()[0] - body.position()[0], dy = head.position()[1] - body.position()[1];
            double dz = head.position()[2] - body.position()[2];
            double gap = 2.5 * head.scale();
            return dx * dx + dy * dy + dz * dz < gap * gap
                    && new Vector3f(0, 1, 0).rotate(head.rotation()).y > .3f
                    && new Vector3f(0, 1, 0).rotate(body.rotation()).y > .3f;
        }

        private Landing project(double column) {
            if (!connected) return null;
            var body = neck.pose.part(Skeleton.BODY);
            var normal = body.rotation().transformInverse(new Vector3f(head.normal()));
            int axis = Math.abs(normal.x) > Math.abs(normal.z) ? 0 : 2;
            int sign = (axis == 0 ? -normal.x : normal.z) < 0 ? -1 : 1;
            var at = head.texelCenter(head.u() == 1 ? -1 : column, head.u() == 1 ? column : -1);
            // The X faces of the torso are buried in the upper arms. Use the exposed sleeve
            // when the shoulder is in contact, or the uncovered side if the arm is absent.
            int arm = sign > 0 ? Skeleton.L_UARM : Skeleton.R_UARM;
            if (axis == 0 && !neck.appearance.skeleton() && (neck.severed & (1 << arm)) == 0) {
                Surface sleeve = shirt(arm, axis, sign);
                if (new Vector3f(0, 1, 0).rotate(sleeve.rotation()).y > .45f) {
                    Landing landing = projectTo(sleeve, at, column);
                    if (landing != null) return landing;
                }
            }
            return projectTo(shirt(Skeleton.BODY, axis, sign), at, column);
        }

        private Landing projectTo(Surface shirt, double[] at, double column) {
            var local = new Vector3f((float) (at[0] - shirt.position()[0]), (float) (at[1] - shirt.position()[1]),
                    (float) (at[2] - shirt.position()[2]));
            shirt.rotation().transformInverse(local).div(shirt.scale());
            int axis = shirt.axis();
            int tangent = axis == 0 ? 2 : 0;
            double x = PixelBlood.texel(axis == 0 ? local.z : -local.x, shirt.min()[tangent], shirt.max()[tangent]);
            if (shirt.part() != Skeleton.BODY) {
                double dx = -local.x - Math.max(shirt.min()[0], Math.min(shirt.max()[0], -local.x));
                double dz = local.z - (x + .5);
                if (dx * dx + local.y * local.y + dz * dz > 3.5 * 3.5) return null;
            }
            // A pitched chin may already be slightly below the collar. Never route uphill.
            for (int row = 0; row <= 4; row++) {
                if (height(shirt, x, row) < at[1] - .008)
                    return new Landing(shirt.part(), axis, shirt.sign(), column, x, row, trail.size());
            }
            return null;
        }

        private double height(Surface shirt, double column, double row) {
            double u = shirt.u() == 1 ? row : column, v = shirt.u() == 1 ? column : row;
            return shirt.hasTexel(u, v) ? shirt.texelWorldY(u, v) : Double.POSITIVE_INFINITY;
        }

        @Override public double worldY(int du, int dv) {
            double u = stamp.u() + du, v = stamp.v() + dv;
            if (head.hasTexel(u, v)) return head.texelWorldY(u, v);
            double y = row(u, v), x = column(u, v);
            if (y < 0 || landed == null && y != 0) return Double.POSITIVE_INFINITY;
            Landing target = landed != null ? landed : project(x);
            return target == null ? Double.POSITIVE_INFINITY
                    : height(shirt(target.part, target.axis, target.sign), x + target.shift(), y + target.row);
        }

        @Override public int stepTicks(int count) {
            return landed == null ? 5 : 9;
        }

        @Override public int retryUntil() {
            // The neck can tilt or lose contact during a stagger. Retry while the wound is wet.
            return landed == null ? 240 : 0;
        }

        @Override public boolean connects(PixelBlood.Point from, PixelBlood.Point to) {
            // Keep walking sway from diverting the whole trail along the jaw or collar.
            if ((connected || landed != null) && row(to.u(), to.v()) <= row(from.u(), from.v())) return false;
            if (landed != null) return trail.size() - landed.first + 1 < shirtLength
                    && row(stamp.u() + to.u(), stamp.v() + to.v()) >= 0;
            return trail.size() < originalLength || connected;
        }

        @Override public void deposited(PixelBlood.Point point) {
            double u = stamp.u() + point.u(), v = stamp.v() + point.v();
            if (landed == null && row(u, v) == 0) landed = project(column(u, v));
        }
    }
}
