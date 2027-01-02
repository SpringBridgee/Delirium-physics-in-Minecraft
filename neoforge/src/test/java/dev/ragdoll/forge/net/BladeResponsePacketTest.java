package dev.ragdoll.forge.net;

import dev.ragdoll.forge.body.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BladeResponsePacketTest {
    @Test void recipientsSeeTheSameRecoilAndBalanceLoad() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var blade=new Net.Blade(3,42,new DuelPose.Path(BladeMotion.PARRY,.1f,.2f,.92f,true,false,1.3f));
            var hit=new Net.Impact(3,4,43,new BladeHit(3,new Vec3(.25,.5,.125),
                    new Vec3(.125,0,0),new Vec3(1,-.5,0),8.6f,.75f,BladeMotion.CHOP,1.4f));
            blade.write(buf);
            hit.write(buf);
            assertEquals(blade,Net.Blade.read(buf));
            assertEquals(hit,Net.Impact.read(buf));
            assertEquals(0,buf.readableBytes());
        } finally { buf.release(); }
    }
}
