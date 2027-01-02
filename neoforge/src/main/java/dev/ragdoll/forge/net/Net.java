package dev.ragdoll.forge.net;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.forge.body.GravityGun;
import dev.ragdoll.forge.body.BladeHit;
import dev.ragdoll.forge.body.ImpactMaterial;
import dev.ragdoll.forge.body.ItemPickup;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** NeoForge network protocol for ragdoll poses, gaits, wounds/blood, gravity gun actions, manual pickup, and physical dropped-item sync. */
public final class Net {
    private Net() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payload(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(RagdollForge.MOD_ID, path));
    }

    // NeoForge dispatches these play handlers on the main thread. Keep the client
    // references inside clientbound handlers so registration also works on a server.
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(GravityAction.TYPE, GravityAction.CODEC, GravityAction::handle);
        registrar.playToServer(PickUpItem.TYPE, PickUpItem.CODEC, PickUpItem::handle);
        registrar.playToClient(ItemPose.TYPE, ItemPose.CODEC, ItemPose::handle);
        event.registrar("2").playToClient(AnimationGait.TYPE, AnimationGait.CODEC, AnimationGait::handle);
        registrar.playToClient(State.TYPE, State.CODEC, State::handle);
        event.registrar("3").playToClient(Blade.TYPE, Blade.CODEC, Blade::handle);
        event.registrar("3").playToClient(Impact.TYPE, Impact.CODEC, Impact::handle);
        registrar.playToClient(Shot.TYPE, Shot.CODEC, Shot::handle);
        registrar.playToClient(CorpseCreated.TYPE, CorpseCreated.CODEC, CorpseCreated::handle);
        registrar.playToClient(Drop.TYPE, Drop.CODEC, Drop::handle);
        registrar.playToClient(Wounds.TYPE, Wounds.CODEC, Wounds::handle);
        event.registrar("3").playToClient(Blood.TYPE, Blood.CODEC, Blood::handle);
        registrar.playToClient(Marks.TYPE, Marks.CODEC, Marks::handle);
    }

    public static void toTracking(Entity entity, CustomPacketPayload message) {
        PacketDistributor.sendToPlayersTrackingEntity(entity, message);
    }

    public static void toPlayer(ServerPlayer player, CustomPacketPayload message) {
        PacketDistributor.sendToPlayer(player, message);
    }

    public static void toServer(CustomPacketPayload message) {
        PacketDistributor.sendToServer(message);
    }

    /** Only the action is sent. The server picks the body and attachment from the player's look. */
    public record GravityAction(GravityGun.Action action) implements CustomPacketPayload {
        public static final Type<GravityAction> TYPE = payload("gravity_action");
        static final StreamCodec<FriendlyByteBuf, GravityAction> CODEC = StreamCodec.ofMember(GravityAction::write, GravityAction::read);
        @Override public Type<GravityAction> type() { return TYPE; }

        void write(FriendlyByteBuf buf) { buf.writeEnum(action); }
        static GravityAction read(FriendlyByteBuf buf) { return new GravityAction(buf.readEnum(GravityGun.Action.class)); }
        static void handle(GravityAction msg, IPayloadContext ctx) {
            if (ctx.player() instanceof ServerPlayer player) GravityGun.use(player, msg.action);
        }
    }

    /** The authoritative look ray, blocking geometry and inventory all come from the server. */
    public record PickUpItem() implements CustomPacketPayload {
        public static final Type<PickUpItem> TYPE = payload("pick_up_item");
        static final StreamCodec<FriendlyByteBuf, PickUpItem> CODEC = StreamCodec.ofMember(PickUpItem::write, PickUpItem::read);
        @Override public Type<PickUpItem> type() { return TYPE; }

        void write(FriendlyByteBuf buf) {}
        static PickUpItem read(FriendlyByteBuf buf) { return new PickUpItem(); }
        static void handle(PickUpItem message, IPayloadContext ctx) {
            if (ctx.player() instanceof ServerPlayer player) ItemPickup.pickUp(player);
        }
    }

    public record ItemPose(int id, Vec3 center, Quaternionf orientation, Vec3 velocity, Vector3f angular, boolean sleeping) implements CustomPacketPayload {
        public static final Type<ItemPose> TYPE = payload("item_pose");
        static final StreamCodec<FriendlyByteBuf, ItemPose> CODEC = StreamCodec.ofMember(ItemPose::write, ItemPose::read);
        @Override public Type<ItemPose> type() { return TYPE; }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeDouble(center.x);
            buf.writeDouble(center.y);
            buf.writeDouble(center.z);
            buf.writeQuaternion(orientation);
            buf.writeFloat((float) velocity.x);
            buf.writeFloat((float) velocity.y);
            buf.writeFloat((float) velocity.z);
            buf.writeVector3f(angular);
            buf.writeBoolean(sleeping);
        }
        static ItemPose read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Quaternionf orientation = buf.readQuaternion();
            Vec3 velocity = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
            Vector3f angular = buf.readVector3f();
            boolean sleeping = buf.readBoolean();
            return new ItemPose(id, center, orientation, velocity, angular, sleeping);
        }
        static void handle(ItemPose message, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.itemPose(message);
        }
    }

    /** Remote entities do not accumulate the authoritative walkDist while interpolating network positions. */
    public record AnimationGait(int id, AnimationFrames.Gait gait) implements CustomPacketPayload {
        public static final Type<AnimationGait> TYPE = payload("animation_gait");
        static final StreamCodec<FriendlyByteBuf, AnimationGait> CODEC = StreamCodec.ofMember(AnimationGait::write, AnimationGait::read);
        @Override public Type<AnimationGait> type() { return TYPE; }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeFloat(gait.previousPhase());
            buf.writeFloat(gait.phase());
            buf.writeFloat(gait.amount());
            buf.writeFloat(gait.previousYaw());
            buf.writeFloat(gait.yaw());
            buf.writeFloat(gait.previousAmount());
            buf.writeBoolean(gait.gunReady());
        }

        static AnimationGait read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            float previousPhase = buf.readFloat(), phase = buf.readFloat(), amount = buf.readFloat();
            float previousYaw = buf.readFloat(), yaw = buf.readFloat();
            float previousAmount = buf.readFloat();
            return new AnimationGait(id, new AnimationFrames.Gait(previousPhase, phase, amount, previousYaw, yaw, previousAmount, buf.readBoolean()));
        }

        static void handle(AnimationGait msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.gait(msg.id, msg.gait);
        }
    }

    /** Render state: 7 numbers per drawn box (position as doubles, rotation as floats). */
    public record State(int id, double[] state, boolean combatAllowed, int shotAge, int severed) implements CustomPacketPayload {
        public static final Type<State> TYPE = payload("state");
        static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.ofMember(State::write, State::read);
        @Override public Type<State> type() { return TYPE; }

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

        static void handle(State msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.state(msg.id, msg.state, msg.combatAllowed, msg.shotAge, msg.severed);
        }
    }

    public record Blade(int attacker, long start, dev.ragdoll.forge.body.DuelPose.Path path) implements CustomPacketPayload {
        public static final Type<Blade> TYPE = payload("blade");
        static final StreamCodec<FriendlyByteBuf, Blade> CODEC = StreamCodec.ofMember(Blade::write, Blade::read);
        @Override public Type<Blade> type() { return TYPE; }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(attacker).writeVarLong(start);
            buf.writeEnum(path.move());
            buf.writeFloat(path.yaw()).writeFloat(path.slope()).writeFloat(path.length()).writeBoolean(path.left()).writeBoolean(path.support()).writeFloat(path.loadRatio());
        }
        static Blade read(FriendlyByteBuf buf) {
            return new Blade(buf.readVarInt(), buf.readVarLong(), new dev.ragdoll.forge.body.DuelPose.Path(
                    buf.readEnum(dev.ragdoll.forge.body.BladeMotion.class), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readFloat()));
        }
        static void handle(Blade msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.BladePose.receive(msg);
        }
    }

    public record Impact(int attacker, int victim, long tick, BladeHit hit) implements CustomPacketPayload {
        public static final Type<Impact> TYPE = payload("impact");
        static final StreamCodec<FriendlyByteBuf, Impact> CODEC = StreamCodec.ofMember(Impact::write, Impact::read);
        @Override public Type<Impact> type() { return TYPE; }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(attacker).writeVarInt(victim).writeVarLong(tick);
            buf.writeByte(hit.part());
            buf.writeVector3f(hit.local().toVector3f());
            buf.writeVector3f(hit.inset().toVector3f());
            buf.writeVector3f(hit.force().toVector3f());
            buf.writeFloat(hit.phase()).writeFloat(hit.fraction());
            buf.writeEnum(hit.motion());
            buf.writeFloat(hit.strain());
        }
        static Impact read(FriendlyByteBuf buf) {
            return new Impact(buf.readVarInt(),buf.readVarInt(),buf.readVarLong(),
                    new BladeHit(buf.readUnsignedByte(),new Vec3(buf.readVector3f()),new Vec3(buf.readVector3f()),
                            new Vec3(buf.readVector3f()),buf.readFloat(),buf.readFloat(),buf.readEnum(dev.ragdoll.forge.body.BladeMotion.class),buf.readFloat()));
        }
        static void handle(Impact msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.BladePose.receive(msg);
        }
    }

    public record Shot(int id) implements CustomPacketPayload {
        public static final Type<Shot> TYPE = payload("shot");
        static final StreamCodec<FriendlyByteBuf, Shot> CODEC = StreamCodec.ofMember(Shot::write, Shot::read);
        @Override public Type<Shot> type() { return TYPE; }

        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }
        static Shot read(FriendlyByteBuf buf) { return new Shot(buf.readVarInt()); }

        static void handle(Shot msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.shot(msg.id);
        }
    }

    /** Sent after the server has inserted the replacement entity, including to late trackers. */
    public record CorpseCreated(int id) implements CustomPacketPayload {
        public static final Type<CorpseCreated> TYPE = payload("corpse_created");
        static final StreamCodec<FriendlyByteBuf, CorpseCreated> CODEC = StreamCodec.ofMember(CorpseCreated::write, CorpseCreated::read);
        @Override public Type<CorpseCreated> type() { return TYPE; }

        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }
        static CorpseCreated read(FriendlyByteBuf buf) { return new CorpseCreated(buf.readVarInt()); }
        static void handle(CorpseCreated msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.corpseCreated(msg.id);
        }
    }

    public record Drop(int id) implements CustomPacketPayload {
        public static final Type<Drop> TYPE = payload("drop");
        static final StreamCodec<FriendlyByteBuf, Drop> CODEC = StreamCodec.ofMember(Drop::write, Drop::read);
        @Override public Type<Drop> type() { return TYPE; }

        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }

        static Drop read(FriendlyByteBuf buf) { return new Drop(buf.readVarInt()); }

        static void handle(Drop msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.drop(msg.id);
        }
    }

    /** Arrows stuck in an entity: part, point (model px), direction (model space). */
    public record Wounds(int id, List<float[]> arrows) implements CustomPacketPayload {
        public static final Type<Wounds> TYPE = payload("wounds");
        static final StreamCodec<FriendlyByteBuf, Wounds> CODEC = StreamCodec.ofMember(Wounds::write, Wounds::read);
        @Override public Type<Wounds> type() { return TYPE; }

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

        static void handle(Wounds msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientNet.wounds(msg.id, msg.arrows);
        }
    }
   // The former runoff byte used 0/1. Keep those values and the packet length for ordinary hits and drips.
   public enum Burst {
      IMPACT, RUNOFF, SLASH;

      public static Burst melee(String kind) {
         return "slash".equals(kind) ? SLASH : IMPACT;
      }
   }

   public static void blood(net.minecraft.server.level.ServerLevel level,double[] at,double[] velocity,int count) {
      blood(level, at, velocity, count, Burst.IMPACT, ImpactMaterial.BLOOD, Vec3.ZERO);
   }
   public static void impactBurst(net.minecraft.server.level.ServerLevel level, double[] at, double[] velocity, int count, ImpactMaterial material, Burst burst, Vec3 sweep) {
      blood(level, at, velocity, count, burst, material, material.isBone() ? Vec3.ZERO : sweep);
   }
   public static void runoffDrop(net.minecraft.server.level.ServerLevel level, double[] at, int count) {
      blood(level, at, new double[]{0, -.025, 0}, count, Burst.RUNOFF, ImpactMaterial.BLOOD, Vec3.ZERO);
   }
   private static void blood(net.minecraft.server.level.ServerLevel level,double[] at,double[] velocity,int count, Burst burst, ImpactMaterial material, Vec3 sweep) {
      if(at==null || !Double.isFinite(at[0]+at[1]+at[2]+velocity[0]+velocity[1]+velocity[2])) return;
      long seed=level.random.nextLong();
      if (burst != Burst.RUNOFF && !material.isBone()) dev.ragdoll.forge.body.BloodSplashes.burst(level,at,velocity,count,seed);

      PacketDistributor.sendToPlayersNear(level, null, at[0], at[1], at[2], 48,
         new Blood(level.dimension().location(),at[0],at[1],at[2],(float)velocity[0],(float)velocity[1],(float)velocity[2],Math.max(1,Math.min(32,count)),seed,burst,material,sweep));
   }
   public record Blood(ResourceLocation dimension,double x,double y,double z,float vx,float vy,float vz,int count,long seed,
                       Burst burst, ImpactMaterial material, Vec3 sweep) implements CustomPacketPayload {
        public static final Type<Blood> TYPE = payload("blood");
        static final StreamCodec<FriendlyByteBuf, Blood> CODEC = StreamCodec.ofMember(Blood::write, Blood::read);
        @Override public Type<Blood> type() { return TYPE; }

      public Blood(ResourceLocation dimension, double x, double y, double z, float vx, float vy, float vz,
                   int count, long seed, Burst burst, ImpactMaterial material) {
         this(dimension, x, y, z, vx, vy, vz, count, seed, burst, material, Vec3.ZERO);
      }

      void write(FriendlyByteBuf b) {
         b.writeResourceLocation(dimension);
         b.writeDouble(x).writeDouble(y).writeDouble(z);
         b.writeFloat(vx).writeFloat(vy).writeFloat(vz).writeByte(count).writeLong(seed);
         b.writeEnum(burst);
         b.writeEnum(material);
         // Optional trailing direction. Never repurpose the velocity that drives physical droplets.
         if (burst == Burst.SLASH && sweep.lengthSqr() > 0) {
            b.writeByte((int) Math.round(sweep.x * 127));
            b.writeByte((int) Math.round(sweep.y * 127));
            b.writeByte((int) Math.round(sweep.z * 127));
         }
      }

      static Blood read(FriendlyByteBuf b) {
         var dimension = b.readResourceLocation();
         double x = b.readDouble(), y = b.readDouble(), z = b.readDouble();
         float vx = b.readFloat(), vy = b.readFloat(), vz = b.readFloat();
         int count = b.readUnsignedByte();
         long seed = b.readLong();
         var burst = b.readEnum(Burst.class);
         var material = b.readEnum(ImpactMaterial.class);
         Vec3 sweep = burst == Burst.SLASH && b.isReadable(3)
                 ? new Vec3(b.readByte(), b.readByte(), b.readByte()).normalize() : Vec3.ZERO;
         return new Blood(dimension, x, y, z, vx, vy, vz, count, seed, burst, material, sweep);
      }
        static void handle(Blood msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.ClientBlood.spawn(msg);
        }
   }


   public record Marks(int id,net.minecraft.nbt.CompoundTag data) implements CustomPacketPayload {
        public static final Type<Marks> TYPE = payload("marks");
        static final StreamCodec<FriendlyByteBuf, Marks> CODEC = StreamCodec.ofMember(Marks::write, Marks::read);
        @Override public Type<Marks> type() { return TYPE; }

      void write(FriendlyByteBuf b) {b.writeVarInt(id);b.writeNbt(data);}
      static Marks read(FriendlyByteBuf b) {return new Marks(b.readVarInt(),b.readNbt());}
        static void handle(Marks msg, IPayloadContext ctx) {
            dev.ragdoll.forge.client.BodyBlood.receive(msg.id,msg.data);
        }
   }


}
