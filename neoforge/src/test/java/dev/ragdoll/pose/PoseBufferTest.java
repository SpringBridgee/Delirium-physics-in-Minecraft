package dev.ragdoll.pose;

import dev.ragdoll.physics.Skeleton;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PoseBufferTest {
    @Test void firstPacketIsVisibleAndLaterPacketsCoalesce() {
        double[] packet = pose(1);
        PoseBuffer buffer = new PoseBuffer(packet);
        packet[0] = 2;
        assertEquals(1, buffer.current()[0]);
        buffer.receive(packet);
        packet[0] = 3;
        buffer.receive(packet);
        packet[0] = 4;
        assertEquals(3, buffer.latest()[0]);
        assertEquals(1, sample(buffer, .5f));
        buffer.advance();
        assertEquals(2, sample(buffer, .5f));
        assertEquals(3, buffer.current()[0]);
        buffer.advance();
        assertEquals(3, sample(buffer, 0));
        buffer.receive(packet);
        buffer.advance();
        assertEquals(3.75, sample(buffer, .75f));
    }

    @Test void packedInterpolationMatchesPositionAndShortestArcAcrossRotations() {
        var random = new Random(427);
        var previous = pose(0);
        var buffer = new PoseBuffer(previous);
        var p = new double[3];
        var q = new Quaternionf();
        for (int tick = 0; tick < 50; tick++) {
            double[] current = pose(tick + 1);
            for (int i = 0; i < current.length; i += 7) {
                current[i] = 25_000_000 + random.nextDouble();
                current[i + 1] = random.nextDouble();
                current[i + 2] = -random.nextDouble();
                var next = new Quaternionf().rotationXYZ(random.nextFloat() * 6, random.nextFloat() * 6, random.nextFloat() * 6);
                current[i + 3] = next.x;
                current[i + 4] = next.y;
                current[i + 5] = next.z;
                current[i + 6] = next.w;
            }
            buffer.receive(current);
            buffer.advance();
            float f = random.nextFloat();
            for (int part = 0; part < Skeleton.PARTS; part++) {
                int i = part * 7;
                buffer.lerpPart(part, f, p, q);
                for (int a = 0; a < 3; a++)
                    assertEquals(previous[i+a] + (current[i+a] - previous[i+a]) * f, p[a]);
                assertEquals(rotation(previous, i).slerp(rotation(current, i), f), q);
            }
            previous = current;
        }
    }

    @Test void malformedPacketCannotPartiallyReplaceAnAcceptedPose() {
        var buffer = new PoseBuffer(pose(42));
        buffer.receive(pose(43));
        assertThrows(IllegalArgumentException.class, () -> buffer.receive(new double[3]));
        buffer.advance();
        assertEquals(43, buffer.current()[0]);
    }

    private static Quaternionf rotation(double[] s, int i) {
        return new Quaternionf((float)s[i+3], (float)s[i+4], (float)s[i+5], (float)s[i+6]);
    }

    private static double[] pose(double x) {
        double[] state = new double[PoseBuffer.LENGTH];
        state[0] = x;
        for (int i = 6; i < state.length; i += 7) state[i] = 1;
        return state;
    }

    private static double sample(PoseBuffer buffer, float fraction) {
        var p = new double[3];
        buffer.lerpPart(0, fraction, p, new Quaternionf());
        return p[0];
    }
}
