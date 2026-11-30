package dev.ragdoll.forge.net;

import dev.ragdoll.forge.client.ClientNet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Net {
   private static final String VERSION = "2";
   public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
      new ResourceLocation("activeragdoll", "main"),
      () -> VERSION,
      v -> v.equals(VERSION) || v.equals(NetworkRegistry.ABSENT.version()) || v.equals(NetworkRegistry.ACCEPTVANILLA),
      v -> v.equals(VERSION) || v.equals(NetworkRegistry.ABSENT.version()) || v.equals(NetworkRegistry.ACCEPTVANILLA)
   );
   private static boolean registered;

   private Net() {
   }

   public static void register() {
      if (!registered) {
         registered = true;
         int id = 0;
         CHANNEL.registerMessage(id++, Net.State.class, Net.State::write, Net.State::read, Net.State::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
         CHANNEL.registerMessage(id++, Net.Drop.class, Net.Drop::write, Net.Drop::read, Net.Drop::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
         CHANNEL.registerMessage(id++, Net.Wounds.class, Net.Wounds::write, Net.Wounds::read, Net.Wounds::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
         CHANNEL.registerMessage(id++, Net.Shot.class, Net.Shot::write, Net.Shot::read, Net.Shot::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
      }
   }

   public static void toTracking(Entity e, Object msg) {
      CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), msg);
   }

   public static void toPlayer(ServerPlayer p, Object msg) {
      CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
   }

   /** Actual server projectile spawn, rather than guessing from cancelled item use. */
   public record Shot(int id) {
      void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }
      static Shot read(FriendlyByteBuf buf) { return new Shot(buf.readVarInt()); }
      static void handle(Shot msg, Supplier<Context> ctx) {
         ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientNet.shot(msg.id)));
         ctx.get().setPacketHandled(true);
      }
   }

   public record Drop(int id) {
      void write(FriendlyByteBuf buf) {
         buf.writeVarInt(this.id);
      }

      static Net.Drop read(FriendlyByteBuf buf) {
         return new Net.Drop(buf.readVarInt());
      }

      static void handle(Net.Drop msg, Supplier<Context> ctx) {
         ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientNet.drop(msg.id)));
         ctx.get().setPacketHandled(true);
      }
   }

   public record State(int id, double[] state) {
      void write(FriendlyByteBuf buf) {
         buf.writeVarInt(this.id);

         for (int i = 0; i < 70; i++) {
            if (i % 7 < 3) {
               buf.writeDouble(this.state[i]);
            } else {
               buf.writeFloat((float)this.state[i]);
            }
         }
      }

      static Net.State read(FriendlyByteBuf buf) {
         int id = buf.readVarInt();
         double[] s = new double[70];

         for (int i = 0; i < s.length; i++) {
            s[i] = i % 7 < 3 ? buf.readDouble() : buf.readFloat();
         }

         return new Net.State(id, s);
      }

      static void handle(Net.State msg, Supplier<Context> ctx) {
         ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientNet.state(msg.id, msg.state)));
         ctx.get().setPacketHandled(true);
      }
   }

   public record Wounds(int id, List<float[]> arrows) {
      void write(FriendlyByteBuf buf) {
         buf.writeVarInt(this.id);
         buf.writeVarInt(this.arrows.size());

         for (float[] a : this.arrows) {
            buf.writeByte((int)a[0]);

            for (int k = 1; k < 7; k++) {
               buf.writeFloat(a[k]);
            }
         }
      }

      static Net.Wounds read(FriendlyByteBuf buf) {
         int id = buf.readVarInt();
         int n = buf.readVarInt();
         List<float[]> arrows = new ArrayList<>();

         for (int i = 0; i < n; i++) {
            float[] a = new float[7];
            a[0] = buf.readByte();

            for (int k = 1; k < 7; k++) {
               a[k] = buf.readFloat();
            }

            arrows.add(a);
         }

         return new Net.Wounds(id, arrows);
      }

      static void handle(Net.Wounds msg, Supplier<Context> ctx) {
         ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientNet.wounds(msg.id, msg.arrows)));
         ctx.get().setPacketHandled(true);
      }
   }
}
