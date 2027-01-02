package dev.ragdoll.forge.client;

import dev.ragdoll.forge.CompatOptions.Feature;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static dev.ragdoll.forge.CompatOptions.Feature.*;
import static dev.ragdoll.forge.client.CompatGroup.*;
import static org.junit.jupiter.api.Assertions.*;

class CompatGroupTest {
    private static final List<CompatGroup> ORDER = List.of(COMBAT, SOLDIERS, GUNS, GENERAL);
    private static final int MIN_AVAILABLE = 240 - 33 - 49 - 23;

    @Test
    void eachFeatureAppearsOnceUnderItsOwnHeading() {
        assertEquals(List.of(BETTER_COMBAT_POSES, DIRECTIONAL_CUTS, SPEAR_PUSH), COMBAT.features);
        assertEquals(List.of(SOLDIER_GAZE), SOLDIERS.features);
        assertEquals(List.of(GUN_POSES, GUN_PROFILES), GUNS.features);
        assertEquals(List.of(SMOOTH_TRANSITIONS), GENERAL.features);
        var seen = EnumSet.noneOf(Feature.class);
        for (var group : CompatGroup.values()) {
            for (var feature : group.features) assertTrue(seen.add(feature), feature.name());
        }
        assertEquals(EnumSet.allOf(Feature.class), seen);
    }

    @Test
    void wholeGroupsFitInOrderWithRoomForThePagerOnlyWhenNeeded() {
        assertEquals(23, ROW);
        for (boolean stacked : new boolean[]{false, true}) {
            assertEquals(List.of(List.of(COMBAT), List.of(SOLDIERS, GUNS), List.of(GENERAL)),
                    pages(MIN_AVAILABLE, stacked));
            int singlePageHeight = stacked ? 245 : 233;
            for (int available = MIN_AVAILABLE; available <= singlePageHeight + ROW; available++) {
                String context = "available=" + available + ", stacked=" + stacked;
                var layout = pages(available, stacked);
                assertEquals(available >= singlePageHeight, layout.size() == 1, context);
                assertEquals(ORDER, layout.stream().flatMap(List::stream).toList(), context);
                int budget = available - (layout.size() > 1 ? ROW : 0);
                for (var page : layout) {
                    assertFalse(page.isEmpty(), context);
                    assertTrue(page.stream().mapToInt(group -> group.height(stacked)).sum() <= budget, context);
                }
            }
        }
    }
}
