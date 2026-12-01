package dev.ragdoll.forge.client;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PixelBloodTest {
    @Test
    void woundsStartAtTheImpactAndSpreadToABoundedPatch() {
        for (String kind : List.of("arrow", "gun", "slash")) {
            var cells = PixelBlood.cells(kind);
            assertTrue(cells.stream().anyMatch(cell -> cell.u() == 0 && cell.v() == 0 && cell.core() && cell.delay() == 0));
            long initial = cells.stream().filter(cell -> cell.delay() == 0).count();
            long middle = cells.stream().filter(cell -> cell.delay() <= 20).count();
            long finished = cells.stream().filter(cell -> cell.delay() <= 70).count();
            assertTrue(initial < middle && middle < finished);
            assertEquals(3, cells.stream().mapToInt(PixelBlood.Cell::delay).filter(delay -> delay > 0).min().orElseThrow());
            assertEquals(cells.size(), finished);
            for (int rotation = 0; rotation < 4; rotation++) {
                var locations = new HashSet<String>();
                for (var cell : cells) {
                    int u = cell.u(rotation), v = cell.v(rotation);
                    assertTrue(Math.abs(u) <= 2 && Math.abs(v) <= 2);
                    assertTrue(locations.add(u + "," + v));
                }
            }
        }
    }

    @Test
    void splashDoesNotGrowAndStaysWithinTheGroundStamp() {
        assertEquals(PixelBlood.SPLASH, PixelBlood.cells("blood"));
        for (var cell : PixelBlood.SPLASH) {
            assertEquals(0, cell.delay());
            assertTrue(Math.abs(cell.u()) <= 1 && Math.abs(cell.v()) <= 1);
        }
    }

    @Test
    void texelAnchorsStayOnTheFaceAtItsEdges() {
        assertEquals(-2.5, PixelBlood.texel(-3, -2.5, 1.5));
        assertEquals(-1.5, PixelBlood.texel(-1.2, -2.5, 1.5));
        assertEquals(.5, PixelBlood.texel(1.5, -2.5, 1.5));
    }

    @Test
    void gravityUsesWorldHeightAndLeavesPaintedPixelsWhenTheBodyTurns() {
        var flow = new PixelBlood.Flow(3);
        var spread = PixelBlood.cells("gun");
        flow.advance(spread, 0, PixelBlood.FLOW_START - 1, (u, v) -> -.0625 * u);
        assertTrue(flow.trail.isEmpty());
        flow.advance(spread, 0, PixelBlood.FLOW_START, (u, v) -> -.0625 * u);
        assertEquals(1, flow.trail.size());
        var first = flow.trail.get(0);
        flow.advance(spread, 0, PixelBlood.FLOW_START + 100, (u, v) -> .0625 * v);
        assertEquals(3, flow.trail.size());
        assertEquals(first, flow.trail.get(0));
        assertTrue(flow.trail.get(1).v() < first.v());
    }

    @Test
    void horizontalFacesAndSomeWoundsLeaveNoTrail() {
        var flow = new PixelBlood.Flow(8);
        flow.advance(PixelBlood.cells("gun"), 0, 120, (u, v) -> 1);
        assertTrue(flow.trail.isEmpty());
        assertEquals(0, PixelBlood.flowLength(0));
        int dry = 0, shortTrail = 0;
        for (int seed = 0; seed < 100; seed++) {
            int length = PixelBlood.flowLength(seed);
            assertTrue(length <= 11);
            if (length == 0) dry++;
            if (length >= 2 && length <= 4) shortTrail++;
        }
        assertEquals(30, dry);
        assertEquals(58, shortTrail);
    }
}
