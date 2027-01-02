package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HeadTrailTest {
    private static final PoseSource STANDING = (part, delta, p, q) -> q.identity();

    @BeforeEach void reset() { BodyBlood.clear(); }

    @Test void frontBackAndCheeksReachOnlyTheMatchingShirtFace() {
        for (var size : BipedSize.values()) for (int axis : new int[]{0, 2}) for (int sign : new int[]{-1, 1}) {
            BodyBlood.clear();
            var pose = PoseSource.sized(STANDING, size);
            var mark = wound(axis, sign, -5, 40);
            assertTrue(shirt(draw(pose, mark, 12, true, 0)).isEmpty());
            var deposits = shirt(draw(pose, mark, 80, true, 0));
            assertEquals(3, deposits.size(), size + " face " + axis + "/" + sign);
            double scale = size.body / 16;
            assertEquals(-.5 * scale, deposits.get(0).y, 1e-6);
            assertEquals(-1.5 * scale, deposits.get(1).y, 1e-6);
            assertEquals(-2.5 * scale, deposits.get(2).y, 1e-6);
            for (var deposit : deposits) {
                // The hidden torso side is only four pixels out. Side trails must clear the sleeve.
                assertTrue(axis == 0 ? -deposit.x * sign > 8 * scale : deposit.z * sign > 2 * scale);
            }
        }
    }

    @Test void cheekTrailsCrossTheSameShoulderAndStayOnItsSleeveAsTheArmMoves() {
        for (int sign : new int[]{-1, 1}) {
            BodyBlood.clear();
            int arm = sign > 0 ? Skeleton.L_UARM : Skeleton.R_UARM;
            var mark = wound(0, sign, -6, 40);
            var points = draw(STANDING, mark, 160, true, 0);
            assertTrue(points.stream().anyMatch(p -> Math.abs(p.x * 16 + sign * 6) < .001
                    && Math.abs(p.y * 16 - .018) < .001));
            var sleeve = shirt(points);
            assertEquals(3, sleeve.size());
            PoseSource moved = (part, delta, p, q) -> {
                if (part == arm) p[0] = -sign * .75;
            };
            var after = shirt(draw(moved, mark, 300, true, 1 << arm));
            assertEquals(sleeve.size(), after.size());
            for (int i = 0; i < sleeve.size(); i++)
                assertEquals(sleeve.get(i).x - sign * .75, after.get(i).x, 1e-6);
        }
    }

    @Test void absentRaisedOrSeparatedArmLeavesTheExposedShirtSideAsTheLanding() {
        for (int sign : new int[]{-1, 1}) {
            int arm = sign > 0 ? Skeleton.L_UARM : Skeleton.R_UARM;
            var mark = wound(0, sign, -4, 40);
            for (int example = 0; example < 3; example++) {
                BodyBlood.clear();
                int scenario = example;
                PoseSource pose = (part, delta, p, q) -> {
                    if (part != arm) return;
                    if (scenario == 1) q.rotationX((float) Math.PI / 2);
                    if (scenario == 2) p[0] = 2;
                };
                var streak = shirt(draw(pose, mark, 200, true, scenario == 0 ? 1 << arm : 0));
                assertEquals(3, streak.size());
                for (var deposit : streak) assertEquals(-sign * 4.288, deposit.x * 16, .001);
            }
        }
    }

    @Test void napeHitRunsFromTheChinOntoTheBackEvenAtTheTopRow() {
        var mark = wound(2, 1, -8, 40);
        assertTrue(shirt(draw(STANDING, mark, 24, true, 0)).isEmpty());
        var back = shirt(draw(STANDING, mark, 80, true, 0));
        assertEquals(3, back.size());
        assertTrue(back.stream().allMatch(p -> p.z * 16 > 2));
        assertEquals(back, shirt(draw(STANDING, mark, 480, true, 0)));
    }

    @Test void foreheadWoundsAlwaysReachTheShirtWithLimitedCoverage() {
        for (int seed = 0; seed < 100; seed++) {
            var deposits = shirt(draw(STANDING, wound(2, -1, -7, seed), 80, true, 0));
            assertTrue(deposits.size() >= 3 && deposits.size() <= 5, "seed " + seed);
        }
    }

    @Test void aStaggerDoesNotPermanentlyBlockTheCollar() {
        var mark = wound(2, -1, -5, 3);
        PoseSource tilted = (part, delta, p, q) -> q.rotationX((float) Math.PI / 2);
        for (int t = 15; t < 125; t += 5) draw(tilted, mark, t, true, 0);
        for (int t = 125; t < 195; t += 5) draw(STANDING, mark, t, true, 0);
        assertEquals(3, shirt(draw(STANDING, mark, 195, true, 0)).size());
    }

    @Test void allHeadFacesAndWeaponTypesCanReachClothing() {
        for (String kind : List.of("arrow", "gun", "stab", "slash")) {
            for (int axis = 0; axis < 3; axis++) for (int sign : new int[]{-1, 1}) {
                BodyBlood.clear();
                var mark = wound(axis, sign, -7, 1);
                mark.putString("Kind", kind);
                if (axis == 1) {
                    mark.putDouble("Y", sign == 1 ? 0 : -8);
                    mark.putDouble("Z", -1.5);
                }
                for (int tick = 1; tick < 80; tick += 4) draw(STANDING, mark, tick, true, 0);
                var deposits = shirt(draw(STANDING, mark, 80, true, 0));
                assertTrue(deposits.stream().anyMatch(p -> p.y < -.12), kind + " face " + axis + "/" + sign);
            }
        }
    }

    @Test void crossedStainsRemainOnTheShirtWhenTheHeadTurns() {
        var mark = wound(2, -1, -2, 98);
        PoseSource turned = (part, delta, p, q) -> {
            if (part == Skeleton.HEAD) q.rotationY((float) Math.PI / 2);
        };
        var deposits = shirt(draw(turned, mark, 480, true, 0));
        assertEquals(5, deposits.size());
        assertTrue(deposits.stream().allMatch(point -> point.x < -.25));
        assertEquals(deposits, shirt(draw(STANDING, mark, 500, true, 0)));
        assertEquals(deposits, shirt(draw(STANDING, mark, 510, true, 1 << Skeleton.HEAD)));
    }

    @Test void noNewTransferAcrossASeveredNeckAGapOrAHorizontallyLyingBody() {
        var mark = wound(2, -1, -3, 88);
        assertTrue(shirt(draw(STANDING, mark, 480, true, 1 << Skeleton.HEAD)).isEmpty());
        BodyBlood.clear();
        PoseSource separated = (part, delta, p, q) -> {
            if (part == Skeleton.HEAD) p[1] = 1;
        };
        assertTrue(shirt(draw(separated, mark, 480, true, 0)).isEmpty());
        for (float angle : new float[]{(float) Math.PI / 2, (float) Math.PI}) {
            BodyBlood.clear();
            PoseSource lying = (part, delta, p, q) -> q.rotationX(angle);
            var rendered = draw(lying, mark, 480, true, 0);
            // Bring the rendered vertices back into the prone model's coordinate system.
            for (var point : rendered) assertTrue(point.y * Math.cos(angle) + point.z * Math.sin(angle) >= -1e-5);
        }
    }

    @Test void detailedContinuousWoundsAlsoReachTheCollarWithoutExtraServerRecords() {
        for (String kind : List.of("gun", "slash", "arrow", "stab")) {
            BodyBlood.clear();
            var mark = wound(2, 1, -4, 88);
            mark.putString("Kind", kind);
            mark.putInt("BleedFor", 300);
            mark.putLong("WetUntil", 300);
            var saved = mark.copy();
            assertEquals(4, shirt(draw(STANDING, mark, 480, false, 0)).size(), kind);
            assertEquals(saved, mark);
        }
    }

    @Test void collarAndChinUseOnlyTheTwoRealModelCaps() {
        var mark = wound(2, -1, -5, 40);
        var points = draw(STANDING, mark, 480, true, 0);
        var chin = points.stream().filter(p -> Math.abs(p.y * 16 + .018) < .001).toList();
        var collar = points.stream().filter(p -> Math.abs(p.y * 16 - .018) < .001).toList();
        assertEquals(2, chin.size());
        assertEquals(1, collar.size());
        assertEquals(-3.5, chin.get(0).z * 16, 1e-6);
        assertEquals(-2.5, chin.get(1).z * 16, 1e-6);
        assertEquals(-1.5, collar.get(0).z * 16, 1e-6);
    }

    @Test void serverRunoffSuppressesOnlyTheMatchingDetailedTrail() {
        var wound = wound(2, -1, -5, 40);
        wound.putInt("BleedFor", 300);
        var marks = new ListTag();
        marks.add(wound);
        var runoff = new CompoundTag();
        runoff.putBoolean("Runoff", true);
        runoff.putLong("Source", 40);
        runoff.putInt("Part", Skeleton.HEAD);
        marks.add(runoff);
        var headOnly = draw(STANDING, wound, 480, false, 0, marks);
        assertEquals(3, shirt(headOnly).size());
        var torso = runoff.copy();
        torso.putInt("Part", Skeleton.BODY);
        marks.add(0, torso);
        var saved = marks.copy();
        assertTrue(shirt(draw(STANDING, wound, 480, false, 0, marks)).isEmpty());
        assertEquals(3, shirt(draw(STANDING, wound, 480, true, 0, marks)).size());
        assertEquals(saved, marks);
        torso.putLong("Source", 41);
        assertEquals(headOnly, draw(STANDING, wound, 480, false, 0, marks));
    }

    @Test void detailedUnderarmRunoffOnlyFillsAnUnpaintedSleeveOnTheSameSide() {
        for (int sign : new int[]{-1, 1}) {
            BodyBlood.clear();
            var wound = wound(0, sign, -5, 40);
            wound.putInt("BleedFor", 280);
            int arm = sign > 0 ? Skeleton.L_UARM : Skeleton.R_UARM;
            var marks = new ListTag();
            marks.add(wound);
            var mark = new CompoundTag();
            mark.putBoolean("Runoff", true);
            mark.putLong("Source", 40);
            mark.putInt("Part", Skeleton.BODY);
            mark.putInt("Face", 0);
            mark.putInt("Side", sign);
            marks.add(mark);
            var sleeve = shirt(draw(STANDING, wound, 200, false, 0, marks));
            assertEquals(3, sleeve.size());
            assertTrue(sleeve.stream().allMatch(p -> -p.x * sign > .5));
            mark.putInt("Side", -sign);
            assertTrue(shirt(draw(STANDING, wound, 200, false, 0, marks)).isEmpty());
            mark.putInt("Side", sign);
            BodyBlood.clear();
            assertTrue(shirt(draw(STANDING, wound, 200, false, 1 << arm, marks)).isEmpty());
            BodyBlood.clear();
            var inner = mark.copy();
            inner.putInt("Part", arm);
            inner.putInt("Side", -sign);
            marks.add(inner);
            assertEquals(sleeve, shirt(draw(STANDING, wound, 200, false, 0, marks)));
            inner.putInt("Side", sign);
            assertTrue(shirt(draw(STANDING, wound, 200, false, 0, marks)).isEmpty());
            assertEquals(3, shirt(draw(STANDING, wound, 200, true, 0, marks)).size());
        }
    }

    private static CompoundTag wound(int axis, int sign, int y, long seed) {
        var mark = new CompoundTag();
        mark.putString("Kind", "arrow");
        mark.putInt("Face", axis);
        mark.putInt("Side", sign);
        mark.putDouble(axis == 0 ? "X" : "Z", sign * 4);
        mark.putDouble("Y", y);
        mark.putLong("Seed", seed);
        mark.putFloat("Radius", 1.3f);
        return mark;
    }

    private static List<Vec3> shirt(List<Vec3> drawn) {
        return drawn.stream().filter(center -> center.y < -.004).toList();
    }

    /** Exercise the real clipping and model-to-world transform without a graphics context. */
    private static List<Vec3> draw(PoseSource pose, CompoundTag mark, int age, boolean pixel, int severed) {
        return draw(pose, mark, age, pixel, severed, new ListTag());
    }

    private static List<Vec3> draw(PoseSource pose, CompoundTag mark, int age, boolean pixel, int severed, ListTag marks) {
        var sampled = new LimbMesh.DecalPose(pose, 0);
        var appearance = new BodyBlood.Appearance(false, false, false, false, true, .75f);
        var surface = BodyBlood.Surface.at(sampled, Vec3.ZERO, new PoseStack().last(), 0, mark, Skeleton.HEAD, appearance);
        var points = new ArrayList<Vec3>();
        VertexConsumer sink = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("addVertex")) points.add(new Vec3((Float) args[1], (Float) args[2], (Float) args[3]));
                    return method.getReturnType() == void.class ? null : proxy;
                });
        BodyBlood.drawStain(surface, null, layer -> sink, mark, age, pixel, true, true,
                new BodyBlood.SkinMarks(marks).neck(mark, pixel, sampled, appearance, severed));
        assertFalse(points.isEmpty());
        assertEquals(0, points.size() % 4);
        var centers = new ArrayList<Vec3>();
        for (int i = 0; i < points.size(); i += 4) centers.add(points.get(i).add(points.get(i + 2)).scale(.5));
        return centers;
    }
}
