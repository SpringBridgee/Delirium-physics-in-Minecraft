package dev.ragdoll.forge.test;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.util.*;

/** Opt-in dedicated-server acceptance fixture; excluded from ordinary builds and the shipped jar. */
@Mod.EventBusSubscriber(modid="activeragdoll")
public final class PersistenceAcceptance {
    private static final Path MANIFEST=Path.of("acceptance-manifest.nbt");
    private static final int X=1600,Z=1600;
    private static MinecraftServer server;
    private static String stage;
    private static int ticks;
    private static CompoundTag expected;
    private static final List<RagdollEntity> originals=new ArrayList<>();
    private static boolean unloaded;
    private static final Map<UUID, CompoundTag> paused = new HashMap<>();
    @SubscribeEvent public static void start(ServerStartedEvent event) {
        stage=System.getProperty("ragdoll.persistenceStage");
        if(stage==null)return;
        server=event.getServer();ticks=0;
        try {
            var level=server.overworld();level.setChunkForced(X>>4,Z>>4,true);
            if(stage.equals("write")) {
                expected=new CompoundTag();
                for(int x=X;x<X+16;x++)for(int z=Z;z<Z+16;z++)level.setBlockAndUpdate(new BlockPos(x,63,z),Blocks.STONE.defaultBlockState());
                for(int i=0;i<4;i++) {
                    var size=i%2==0?BipedSize.ADULT:BipedSize.BABY;
                    double[] feet={X+3+i*3,64,Z+8};
                    var body=NmBody.takeOver(BodyManager.nm(),feet,0,0,0,0,new double[3],List.of(new double[]{X,63,Z,X+16,64,Z+16}),size);
                    if(i>=2)body.severLimb(2);body.die();
                    var corpse=new RagdollEntity(RagdollForge.RAGDOLL.get(),level);corpse.initFromBody(body,true);
                    corpse.setBloodEquipment(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
                    corpse.captureSkinTexture(new net.minecraft.resources.ResourceLocation("textures/entity/zombie/zombie.png"));
                    corpse.getPersistentData().putString("AcceptanceMarker","corpse-"+i);
                    if(!level.addFreshEntity(corpse))throw new IllegalStateException("corpse spawn rejected");
                    originals.add(corpse);expected.putUUID("id"+i,corpse.getUUID());
                }
            } else expected=NbtIo.readCompressed(MANIFEST.toFile());
        }catch(Throwable error){fail(error);}
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        if(server==null || event.phase!=TickEvent.Phase.END)return;
        try {
            ++ticks;var level=server.overworld();
            if(stage.equals("write") && ticks==30) {
                for(int i=0;i<4;i++){var tag=new CompoundTag();originals.get(i).saveWithoutId(tag);expected.putInt("age"+i,tag.getInt("CorpseAge"));}
                NbtIo.writeCompressed(expected,MANIFEST.toFile());
                server.saveEverything(false,true,true);finish("write");
            } else if (stage.equals("missing-dll") && (ticks == 30 || ticks == 70)) {
                for (int i = 0; i < 4; i++) {
                    UUID uuid = expected.getUUID("id" + i);
                    if (!(level.getEntity(uuid) instanceof RagdollEntity corpse) || corpse.physicsBody() != null) {
                        throw new AssertionError("Unrestored corpse was removed or unexpectedly acquired physics");
                    }
                    var tag = new CompoundTag();
                    corpse.saveWithoutId(tag);
                    if (!corpse.shouldBeSaved() || tag.getList("BodyState", net.minecraft.nbt.Tag.TAG_DOUBLE).isEmpty()) {
                        throw new AssertionError("Unrestored corpse lost its serialized snapshot");
                    }
                    if (ticks == 30) paused.put(uuid, tag);
                    else {
                        CompoundTag before = paused.get(uuid);
                        if (tag.getInt("CorpseAge") != before.getInt("CorpseAge")
                                || !tag.get("BodyState").equals(before.get("BodyState"))) {
                            throw new AssertionError("Unrestored corpse changed while dormant");
                        }
                    }
                }
                if (ticks == 70) {
                    server.saveEverything(false, true, true);
                    finish("missing-dll");
                }
            } else if(stage.equals("read") && ticks==50) {
                check(level,true);level.setChunkForced(X>>4,Z>>4,false);server.saveEverything(false,true,true);
            } else if(stage.equals("read") && ticks>50 && !unloaded) {
                boolean gone=true;for(int i=0;i<4;i++)gone &= level.getEntity(expected.getUUID("id"+i))==null;
                if(gone){unloaded=true;level.setChunkForced(X>>4,Z>>4,true);ticks=10000;}
                else if(ticks>1200)throw new AssertionError("chunk never unloaded");
            } else if(stage.equals("read") && unloaded && ticks==10050) {
                check(level,false);finish("restart-and-chunk-reload");
            }
        }catch(Throwable error){fail(error);}
    }
    private static void check(ServerLevel level,boolean first) {
        for(int i=0;i<4;i++) {
            Entity entity=level.getEntity(expected.getUUID("id"+i));
            if(!(entity instanceof RagdollEntity corpse))throw new AssertionError("missing corpse "+i);
            var body=corpse.physicsBody();
            if(body==null || !body.finite())throw new AssertionError("physics not restored "+i);
            if(body.size()!=(i%2==0?BipedSize.ADULT:BipedSize.BABY))throw new AssertionError("size lost "+i);
            if(body.severedMask()!=(i>=2?12:0))throw new AssertionError("missing limb restored "+i);
            if(!corpse.equipment(EquipmentSlot.HEAD).is(Items.IRON_HELMET))throw new AssertionError("equipment lost");
            if(corpse.skinTexture()==null || !corpse.getPersistentData().getString("AcceptanceMarker").equals("corpse-"+i))throw new AssertionError("appearance/metadata lost");
            var tag=new CompoundTag();corpse.saveWithoutId(tag);
            if(tag.getInt("CorpseAge")<=expected.getInt("age"+i))throw new AssertionError("corpse lifetime reset");
            if(first)originals.add(corpse);else if(corpse==originals.get(i))throw new AssertionError("entity was not recreated after unload");
        }
    }
    private static void finish(String name)throws Exception {
        Files.writeString(Path.of("acceptance-"+name+".passed"),"passed\n");
        RagdollForge.LOG.info("Persistence acceptance passed: {}",name);var running=server;server=null;running.halt(false);
    }
    private static void fail(Throwable error) {
        RagdollForge.LOG.error("Persistence acceptance failed",error);
        try{Files.writeString(Path.of("acceptance.failed"),error.toString());}catch(Exception ignored){}
        var running=server;server=null;if(running!=null)running.halt(false);
    }
}
