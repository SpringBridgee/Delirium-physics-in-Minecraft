package dev.ragdoll.forge.net;

import dev.ragdoll.forge.body.AnimationFrames;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SeveredStatePacketTest {
   @Test void animationGaitPreservesBothFramesAndYaw() {
      var gait = new AnimationFrames.Gait(12.5f, 13.25f, .75f, 179, -178);
      var message = new Net.AnimationGait(123, gait);
      var buffer = new FriendlyByteBuf(Unpooled.buffer());
      try {
         message.write(buffer);
         assertEquals(message, Net.AnimationGait.read(buffer));
         assertEquals(0, buffer.readableBytes());
      } finally {
         buffer.release();
      }
   }

   @Test void lateTrackingReceivesMaskAndFullDetachedPose() {
      double[] pose=new double[70];for(int i=0;i<70;i++)pose[i]=i%7<3?10000000+i*.125:(float)(i*.01);
      FriendlyByteBuf buffer=new FriendlyByteBuf(Unpooled.buffer());
      try {
         new Net.State(123,pose,true,7,0x30c).write(buffer);
         Net.State restored=Net.State.read(buffer);
         assertEquals(123,restored.id());assertEquals(0x30c,restored.severed());
         assertArrayEquals(pose,restored.state(),0);assertEquals(0,buffer.readableBytes());
      } finally {buffer.release();}
   }
}
