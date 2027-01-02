package dev.ragdoll.forge.client;

import dev.ragdoll.forge.body.ImpactMaterial;
import dev.ragdoll.forge.net.Net;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SlashMistTest {
    private static Net.Blood hit(Net.Burst burst, int drops, ImpactMaterial material) {
        return new Net.Blood(ResourceLocation.parse("overworld"), 0, 1, 0, 0, .04f, -.14f, drops, 42, burst, material);
    }

    @Test
    void bladeMistIsIndependentOfDropletsAndDoesNotAffectOtherImpacts() {
        var slash = hit(Net.Burst.melee("slash"), 6, ImpactMaterial.BLOOD);
        assertEquals(18, ClientBlood.mistCount(slash, false));
        assertEquals(6, ClientBlood.mistCount(slash, true));
        assertEquals(6, slash.count());
        assertEquals(3, ClientBlood.mistCount(hit(Net.Burst.melee("blood"), 6, ImpactMaterial.BLOOD), false));
        assertEquals(7, ClientBlood.mistCount(hit(Net.Burst.IMPACT, 12, ImpactMaterial.BLOOD), false));
        assertEquals(4, ClientBlood.mistCount(hit(Net.Burst.IMPACT, 12, ImpactMaterial.BLOOD), true));
        assertEquals(3, ClientBlood.mistCount(hit(Net.Burst.SLASH, 6, ImpactMaterial.BONE), false));
        assertEquals(0, ClientBlood.mistCount(hit(Net.Burst.RUNOFF, 2, ImpactMaterial.BLOOD), false));
        assertEquals(0, ClientBlood.mistCount(hit(Net.Burst.IMPACT, 1, ImpactMaterial.BLOOD), false));
    }
}
