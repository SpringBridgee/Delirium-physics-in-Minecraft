package dev.ragdoll.forge.net;

import dev.ragdoll.forge.body.GravityGun;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PayloadCodecTest {
    private static <P extends CustomPacketPayload> P roundTrip(P payload, StreamCodec<FriendlyByteBuf, P> codec) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, payload);
            P copy = codec.decode(buf);
            assertSame(payload.type(), copy.type());
            assertEquals("activeragdoll", copy.type().id().getNamespace());
            assertEquals(0, buf.readableBytes());
            return copy;
        } finally {
            buf.release();
        }
    }

    @Test void actionsAndPickupUseTheServerboundCodecs() {
        for (var action : GravityGun.Action.values()) {
            var msg = new Net.GravityAction(action);
            assertEquals(msg, roundTrip(msg, Net.GravityAction.CODEC));
        }
        assertEquals(new Net.PickUpItem(), roundTrip(new Net.PickUpItem(), Net.PickUpItem.CODEC));
    }

    @Test void droppedItemPreservesFarCoordinatesAndRotation() {
        var msg = new Net.ItemPose(4097, new Vec3(-14000000.25, -54.007, 8210830.125),
                new Quaternionf().rotationX(.9f), new Vec3(.125, -.25, 0), new Vector3f(3, 4, 5), false);
        assertEquals(msg, roundTrip(msg, Net.ItemPose.CODEC));
    }

    @Test void lifecyclePacketsKeepTheEntityId() {
        int id = 0x10001;
        assertEquals(new Net.Shot(id), roundTrip(new Net.Shot(id), Net.Shot.CODEC));
        assertEquals(new Net.Drop(id), roundTrip(new Net.Drop(id), Net.Drop.CODEC));
        assertEquals(new Net.CorpseCreated(id), roundTrip(new Net.CorpseCreated(id), Net.CorpseCreated.CODEC));
    }

    @Test void woundDataSurvivesASerializingConnection() {
        var mark = new CompoundTag();
        mark.putString("Source", "arrow");
        var msg = new Net.Marks(17, mark);
        var copy = roundTrip(msg, Net.Marks.CODEC);
        assertEquals(msg, copy);
        assertNotSame(mark, copy.data());
        float[] a = {4, .25f, .75f, -.1f, 1, 0, 0};
        var wounds = roundTrip(new Net.Wounds(17, List.of(a)), Net.Wounds.CODEC);
        assertEquals(17, wounds.id());
        assertArrayEquals(a, wounds.arrows().getFirst());
    }
}
