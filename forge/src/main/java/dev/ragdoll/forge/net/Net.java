package dev.ragdoll.forge.net;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** The three server-to-client messages: a body's pose, "draw it with vanilla again", stuck arrows. */
public final class Net {
    private Net() {}

    private static final String VERSION = "6";
    // Optional on both sides: a vanilla client can join, it just sees vanilla mobs.
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RagdollForge.MOD_ID, "main"), () -> VERSION,
            v -> v.equals(VERSION) || v.equals(NetworkRegistry.ABSENT.version()) || v.equals(NetworkRegistry.ACCEPTVANILLA),
            v -> v.equals(VERSION) || v.equals(NetworkRegistry.ABSENT.version()) || v.equals(NetworkRegistry.ACCEPTVANILLA));

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        int id = 0;
        CHANNEL.registerMessage(id++, State.class, State::write, State::read, State::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Drop.class, Drop::write, Drop::read, Drop::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Wounds.class, Wounds::write, Wounds::read, Wounds::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Marks.class, Marks::write, Marks::read, Marks::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Blood.class, Blood::write, Blood::read, Blood::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Shot.class, Shot::write, Shot::read, Shot::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, AnimationGait.class, AnimationGait::write, AnimationGait::read,
                AnimationGait::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void toTracking(Entity e, Object msg) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), msg);
    }

    public static void toPlayer(ServerPlayer p, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
    }

    /** Remote entities do not accumulate the authoritative walkDist while interpolating network positions. */
    public record AnimationGait(int id, AnimationFrames.Gait gait) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeFloat(gait.previousPhase());
            buf.writeFloat(gait.phase());
            buf.writeFloat(gait.amount());
            buf.writeFloat(gait.previousYaw());
            buf.writeFloat(gait.yaw());
        }

        static AnimationGait read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            return new AnimationGait(id, new AnimationFrames.Gait(buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat()));
        }

        static void handle(AnimationGait msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.gait(msg.id, msg.gait)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Render state: 7 numbers per drawn box (position as doubles, rotation as floats). */
    public record State(int id, double[] state, boolean combatAllowed, int shotAge, int severed) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeVarInt(severed);
            buf.writeBoolean(combatAllowed);
            buf.writeByte(shotAge);
            for (int i = 0; i < Skeleton.PARTS * 7; i++) {
                if (i % 7 < 3) buf.writeDouble(state[i]);
                else buf.writeFloat((float) state[i]);
            }
        }

        static State read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            int severed = buf.readVarInt();
            boolean combatAllowed = buf.readBoolean();
            int shotAge = buf.readByte();
            double[] s = new double[Skeleton.PARTS * 7];
            for (int i = 0; i < s.length; i++) s[i] = i % 7 < 3 ? buf.readDouble() : buf.readFloat();
            return new State(id, s, combatAllowed, shotAge, severed);
        }

        static void handle(State msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.state(msg.id, msg.state, msg.combatAllowed, msg.shotAge, msg.severed)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Shot(int id) {
        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }
        static Shot read(FriendlyByteBuf buf) { return new Shot(buf.readVarInt()); }

        static void handle(Shot msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.shot(msg.id)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Drop(int id) {
        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }

        static Drop read(FriendlyByteBuf buf) { return new Drop(buf.readVarInt()); }

        static void handle(Drop msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.drop(msg.id)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Arrows stuck in an entity: part, point (model px), direction (model space). */
    public record Wounds(int id, List<float[]> arrows) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeVarInt(arrows.size());
            for (float[] a : arrows) {
                buf.writeByte((int) a[0]);
                for (int k = 1; k < 7; k++) buf.writeFloat(a[k]);
            }
        }

        static Wounds read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            int n = buf.readVarInt();
            List<float[]> arrows = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                float[] a = new float[7];
                a[0] = buf.readByte();
                for (int k = 1; k < 7; k++) a[k] = buf.readFloat();
                arrows.add(a);
            }
            return new Wounds(id, arrows);
        }

        static void handle(Wounds msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.wounds(msg.id, msg.arrows)));
            ctx.get().setPacketHandled(true);
        }
    }
   public static void blood(net.minecraft.server.level.ServerLevel level,double[] at,double[] velocity,int count) {
      if(at==null || !Double.isFinite(at[0]+at[1]+at[2]+velocity[0]+velocity[1]+velocity[2])) return;
      long seed=level.random.nextLong();
      dev.ragdoll.forge.body.BloodSplashes.burst(level,at,velocity,count,seed);

      CHANNEL.send(PacketDistributor.NEAR.with(()->new PacketDistributor.TargetPoint(at[0],at[1],at[2],48,level.dimension())),
         new Blood(level.dimension().location(),at[0],at[1],at[2],(float)velocity[0],(float)velocity[1],(float)velocity[2],Math.max(1,Math.min(32,count)),seed));
   }
   public record Blood(ResourceLocation dimension,double x,double y,double z,float vx,float vy,float vz,int count,long seed) {
      void write(FriendlyByteBuf b) {b.writeResourceLocation(dimension);b.writeDouble(x);b.writeDouble(y);b.writeDouble(z);b.writeFloat(vx);b.writeFloat(vy);b.writeFloat(vz);b.writeByte(count);b.writeLong(seed);}
      static Blood read(FriendlyByteBuf b) {return new Blood(b.readResourceLocation(),b.readDouble(),b.readDouble(),b.readDouble(),b.readFloat(),b.readFloat(),b.readFloat(),b.readUnsignedByte(),b.readLong());}
      static void handle(Blood msg,Supplier<NetworkEvent.Context> ctx) {
         ctx.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->dev.ragdoll.forge.client.ClientBlood.spawn(msg)));
         ctx.get().setPacketHandled(true);
      }
   }


   public record Marks(int id,net.minecraft.nbt.CompoundTag data) {
      void write(FriendlyByteBuf b) {b.writeVarInt(id);b.writeNbt(data);}
      static Marks read(FriendlyByteBuf b) {return new Marks(b.readVarInt(),b.readNbt());}
      static void handle(Marks msg,Supplier<NetworkEvent.Context> ctx) {
         ctx.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->dev.ragdoll.forge.client.BodyBlood.receive(msg.id,msg.data)));
         ctx.get().setPacketHandled(true);
      }
   }


}
