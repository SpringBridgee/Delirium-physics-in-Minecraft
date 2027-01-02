package dev.ragdoll.forge.body;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LocalShapeCacheTest {
    @Test void evictedModelsCanBeMeasuredAgainAndDoNotSurviveLogout() {
        var parts = List.of(new ItemPhysics.Part(0, 0, 0, 1, 1, 1, .05f));
        ItemPhysics.clearProfiles();
        try {
            for (int i = 0; i <= 256; i++) {
                ItemPhysics.registerLocalProfile("model:" + i, .2f, .8f, .1f, parts);
            }
            assertFalse(ItemPhysics.hasLocalProfile("model:0"));
            assertTrue(ItemPhysics.hasLocalProfile("model:256"));
            ItemPhysics.registerLocalProfile("model:0", .2f, .8f, .1f, parts);
            assertTrue(ItemPhysics.hasLocalProfile("model:0"));
            assertFalse(ItemPhysics.hasLocalProfile("model:1"));
        } finally {
            ItemPhysics.clearProfiles();
        }
        assertFalse(ItemPhysics.hasLocalProfile("model:0"));
    }
}
