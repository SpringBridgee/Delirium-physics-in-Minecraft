package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ImpactReactionsTest {
    @Test
    void aStumbleReleasesUpperBodyGuidanceAndAllowsItToResume() {
        var body = NmBodyTest.stand(0);
        try {
            NmBodyTest.run(body, 15, 0);
            body.requestPartial(null);
            body.tick(false);
            assertTrue(body.partialActive(), "missing physical walking pose");
            var reaction = ImpactReactions.stumble(body);
            assertFalse(body.partialActive(), "arms stayed pinned during stumble");
            body.tick(false);
            reaction.stop(body);
            body.requestPartial(null);
            body.tick(false);
            assertTrue(body.partialActive(), "physical walking pose could not resume");
        } finally {
            body.destroy();
        }
    }

    @Test
    void aStumbleDoesNotPushTwiceOrForceAnOtherwiseStableBodyDown() {
        var body = NmBodyTest.stand(0);
        try {
            NmBodyTest.run(body, 15, 0);
            body.shove(null, new double[]{18, 0, 0}, null);
            var before = body.motionMc();
            var reaction = ImpactReactions.stumble(body);
            assertArrayEquals(before, body.motionMc(), 1e-6);
            NmBodyTest.run(body, reaction.ticks, 0);
            reaction.stop(body);
            NmBodyTest.run(body, 28, 0);
            assertTrue(body.balancing() && !body.fallen(), "stumble left a forced fall behind");
        } finally {
            body.destroy();
        }
    }

    @Test
    void aSolidWallAndAnExposedEdgeReactToTheActualTerrainContact() {
        assumeTrue(NmBodyTest.nm().staticImpactsSupported, "SDK does not expose terrain contacts");
        for (int height : new int[]{1, 3}) {
            var terrain = NmBodyTest.floor();
            for (int y = 64; y < 64 + height; y++) {
                for (int z = -2; z <= 2; z++) terrain.add(new double[]{2, y, z, 3, y + 1, z + 1});
            }
            var body = NmBody.takeOver(NmBodyTest.nm(), new double[]{.5, 64, .5}, -90, 0, 0, 0,
                    new double[3], terrain);
            try {
                body.startWalking();
                body.kick(new double[]{18, 0, 0});
                NmBody.StaticImpact hit = null;
                for (int i = 0; i < 5; i++) {
                    body.tick(false);
                    hit = body.takeStaticImpact();
                    if (hit != null && hit.normal()[0] < -.9) break;
                }
                assertNotNull(hit, "missing wall contact");
                assertTrue(hit.normal()[0] < -.9 && hit.approachSpeed() >= 4.5);
                var before = body.motionMc();
                var reaction = ImpactReactions.wall(body, hit, 64 + height);
                assertEquals(height == 1 ? ImpactReactions.LOW_WALL : ImpactReactions.WALL, reaction);
                assertArrayEquals(before, body.motionMc(), 1e-6);
                NmBodyTest.run(body, 2, 0);
                reaction.stop(body);
                NmBodyTest.run(body, 10, 0);
                assertTrue(body.finite(), "non-finite reaction");
                if (height == 3) assertTrue(body.hipsMc()[0] < 3.1, "body was pushed through solid terrain");
            } finally {
                body.destroy();
            }
        }
    }
}
