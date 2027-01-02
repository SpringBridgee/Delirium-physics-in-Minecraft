package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BodyContactSnapshotTest {
    @Test void rejectingDistantPartsPreservesTheExactImpulses() {
        List<NmBody> reference = new ArrayList<>(), filtered = new ArrayList<>();
        try {
            for (int i = 0; i < 8; i++) {
                reference.add(actor(i));
                filtered.add(actor(i));
            }
            BodyContacts.resolve(reference, false);
            BodyContacts.resolve(filtered, true);
            assertTrue(reference.stream().anyMatch(NmBody::hasPendingBodyContact));
            for (int i = 0; i < reference.size(); ++i) {
                assertArrayEquals(reference.get(i).saveBodyState(), filtered.get(i).saveBodyState(),
                        "different transform or velocity for actor " + i);
            }
        } finally {
            reference.forEach(NmBody::destroy);
            filtered.forEach(NmBody::destroy);
        }
    }

    @Test void laterReadsDoNotMutatePublishedSnapshots() {
        NmBody body = actor(0);
        try {
            double[] saved = body.saveBodyState();
            double[] expected = saved.clone();
            body.kick(new double[]{.4, .05, .1});
            body.tick();
            body.contactParts();
            assertFalse(java.util.Arrays.equals(saved, body.saveBodyState()));
            assertArrayEquals(expected, saved);
        } finally {
            body.destroy();
        }
    }

    private static NmBody actor(int i) {
        double[] feet = {.5 + (i % 4) * .46, 64, .5 + (i / 4) * .46};
        return NmBody.takeOver(NmBodyTest.nm(), feet, i * 45, 0, 0, 0,
                new double[]{0, 0, i < 4 ? 2.8 : -2.8}, NmBodyTest.floor());
    }
}
