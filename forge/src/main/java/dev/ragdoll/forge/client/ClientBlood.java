package dev.ragdoll.forge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayDeque;
import java.util.Iterator;

/** Cosmetic, bounded client droplets and collision-surface stains. No entities or native physics. */
public final class ClientBlood {
    static final int MAX_DROPS=512,MAX_STAINS=2048,LIFETIME=3600;
    private static final ArrayDeque<Drop> DROPS=new ArrayDeque<>();
    private static final ArrayDeque<Stain> STAINS=new ArrayDeque<>();
    private static ClientLevel world;
    private static final class Drop {
        Vec3 p,previous,v;int age;float light=1;final float radius;final long seed;
        Drop(Vec3 p,Vec3 v,float radius,long seed) {this.p=this.previous=p;this.v=v;this.radius=radius;this.seed=seed;}
    }
    private static final class Stain {
        final Vec3 p;final float radius;final long seed;final float[] edge=new float[10];int age;float light=1;
        Stain(Vec3 p,float radius,long seed) {
            this.p=p;this.radius=radius;this.seed=seed;var random=RandomSource.create(seed);
            for(int i=0;i<edge.length;i++)edge[i]=.65f+random.nextFloat()*.35f;
        }
    }
    private ClientBlood() {}
    public static void clear() {DROPS.clear();STAINS.clear();world=null;}
    private static void use(ClientLevel level) {if(world!=level){clear();world=level;}}
    public static void spawn(Net.Blood msg) {
        if(!dev.ragdoll.forge.BloodOptions.GROUND_BLOOD.get()){clear();return;}
        var mc=Minecraft.getInstance();if(mc.level==null || !mc.level.dimension().location().equals(msg.dimension()))return;
        if(!Double.isFinite(msg.x()+msg.y()+msg.z()+msg.vx()+msg.vy()+msg.vz()))return;
        use(mc.level);
        Vec3 p=new Vec3(msg.x(),msg.y(),msg.z());
        if(mc.player==null || mc.player.distanceToSqr(p)>48*48)return;
        var random=RandomSource.create(msg.seed());
        boolean drip=msg.count()<=2;
        double spread=drip?.015:.12;
        for(int i=0;i<Math.min(32,msg.count());i++) {
            if(DROPS.size()>=MAX_DROPS)DROPS.removeFirst();
            Vec3 v=new Vec3(msg.vx()+(random.nextDouble()-.5)*spread,msg.vy()+random.nextDouble()*spread,msg.vz()+(random.nextDouble()-.5)*spread);
            DROPS.addLast(new Drop(p,v,.012f+random.nextFloat()*.013f,random.nextLong()));
        }
    }
    public static void tick(ClientLevel level) {
        if(!dev.ragdoll.forge.BloodOptions.GROUND_BLOOD.get()){clear();return;}
        use(level);
        for(Iterator<Drop> it=DROPS.iterator();it.hasNext();) {
            Drop d=it.next();
            if(++d.age>80 || !level.hasChunkAt(BlockPos.containing(d.p)) || !level.getFluidState(BlockPos.containing(d.p)).isEmpty()) {it.remove();continue;}
            d.previous=d.p;d.v=d.v.add(0,-.025,0).scale(.98);
            d.light=.12f+.88f*level.getMaxLocalRawBrightness(BlockPos.containing(d.p))/15f;
            Vec3 end=d.p.add(d.v);
            var hit=level.clip(new ClipContext(d.p,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,Minecraft.getInstance().player));
            if(hit.getType()!=HitResult.Type.MISS) {
                if(hit.getDirection()==Direction.UP && level.getFluidState(hit.getBlockPos()).isEmpty()) stain(level,hit.getLocation(),d);
                it.remove();
            } else d.p=end;
        }
        for(Iterator<Stain> it=STAINS.iterator();it.hasNext();) {
            Stain s=it.next();s.age++;
            BlockPos pos=BlockPos.containing(s.p.add(0,-.01,0));
            if(s.age%20==0) {
                if(!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty() || !supported(level,s.p)) {it.remove();continue;}
                s.light=.12f+.88f*level.getMaxLocalRawBrightness(pos.above())/15f;
                if(level.isRainingAt(pos.above()))s.age+=160;
            }
            if(s.age>=LIFETIME)it.remove();
        }
    }
    private static boolean supported(ClientLevel level,Vec3 p) {
        return dev.ragdoll.forge.body.BloodSurface.supported(level,p,Minecraft.getInstance().player);
    }
    private static void stain(ClientLevel level,Vec3 point,Drop d) {
        // Separate small lobes fit actual top faces, including slabs, rather than one large floating quad.
        var random=RandomSource.create(d.seed);
        for(int i=0;i<3;i++) {
            float radius=d.radius*(i==0?3.5f:1.7f);
            Vec3 p=point.add(i==0?0:(random.nextDouble()-.5)*.17,0,i==0?0:(random.nextDouble()-.5)*.17);
            if(!dev.ragdoll.forge.body.BloodSurface.fits(level,p,radius,Minecraft.getInstance().player))continue;
            if(STAINS.size()>=MAX_STAINS)STAINS.removeFirst();
            Stain s=new Stain(p,radius,random.nextLong());s.light=d.light;STAINS.addLast(s);
        }
    }
    public static void render(RenderLevelStageEvent event) {
        if(!dev.ragdoll.forge.BloodOptions.GROUND_BLOOD.get()){clear();return;}
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || world==null || Minecraft.getInstance().level!=world)return;
        if(DROPS.isEmpty() && STAINS.isEmpty())return;
        Vec3 camera=event.getCamera().getPosition();Matrix4f matrix=event.getPoseStack().last().pose();
        boolean pixelStyle = BloodOptions.STYLE.get() == BloodOptions.Style.PIXEL;
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.disableCull();RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b=Tesselator.getInstance().getBuilder();b.begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_COLOR);
        for(Stain s:STAINS) {
            if(s.p.distanceToSqr(camera)>48*48)continue;
            float fresh=Math.max(0,1-s.age/600f),alpha=Math.min(1,(LIFETIME-s.age)/400f)*.94f;
            float red=(.16f+.25f*fresh)*s.light;
            // Offset from the collision surface avoids fighting the block's own depth.
            Vec3 center=s.p.add(0,.003,0).subtract(camera);
            if (pixelStyle) {
                renderPixelStain(b, matrix, s, center, fresh, alpha);
                continue;
            }
            for(int i=0;i<10;i++) {
                int j=(i+1)%10;double a=i*Math.PI/5,c=j*Math.PI/5;
                vertex(b,matrix,center,red,.006f,.012f,alpha);
                vertex(b,matrix,center.add(Math.cos(a)*s.radius*s.edge[i],0,Math.sin(a)*s.radius*s.edge[i]),red*.8f,.005f,.01f,alpha*.8f);
                vertex(b,matrix,center.add(Math.cos(c)*s.radius*s.edge[j],0,Math.sin(c)*s.radius*s.edge[j]),red*.8f,.005f,.01f,alpha*.8f);
            }
        }
        if (pixelStyle) renderPixelDrops(b, matrix, event, camera);
        else renderDetailedDrops(b, matrix, event.getPartialTick(), camera);
        BufferUploader.drawWithShader(b.end());
        RenderSystem.enableCull();RenderSystem.depthMask(true);RenderSystem.disableBlend();
    }

    private static void renderPixelStain(BufferBuilder b, Matrix4f matrix, Stain stain, Vec3 center, float fresh, float alpha) {
        double size = stain.radius * .62;
        Vec3 x = new Vec3(size / 2, 0, 0), z = new Vec3(0, 0, size / 2);
        float red = (.23f + .29f * fresh) * stain.light;
        for (PixelBlood.Cell cell : PixelBlood.SPLASH) {
            Vec3 at = center.add(cell.u(stain.seed) * size, 0, cell.v(stain.seed) * size);
            square(b, matrix, at, x, z, red, .014f * stain.light, .016f * stain.light, alpha * (.97f / .94f));
        }
    }

    private static void renderPixelDrops(BufferBuilder b, Matrix4f matrix, RenderLevelStageEvent event, Vec3 camera) {
        var rotation = event.getCamera().rotation();
        var x = new Vector3f(1, 0, 0).rotate(rotation);
        var y = new Vector3f(0, 1, 0).rotate(rotation);
        Vec3 right = new Vec3(x.x, x.y, x.z), up = new Vec3(y.x, y.y, y.z);
        for (Drop drop : DROPS) {
            Vec3 at = drop.previous.lerp(drop.p, event.getPartialTick()).subtract(camera);
            square(b, matrix, at, right.scale(drop.radius), up.scale(drop.radius),
                    .43f * drop.light, .022f * drop.light, .021f * drop.light, 1);
        }
    }

    private static void renderDetailedDrops(BufferBuilder b, Matrix4f matrix, float delta, Vec3 camera) {
        for (Drop d : DROPS) {
            Vec3 p = d.previous.lerp(d.p, delta).subtract(camera);
            double r = d.radius, h = r * (1 + Math.min(2, d.v.length() * 5));
            Vec3[] ring = {p.add(r, 0, 0), p.add(0, 0, r), p.add(-r, 0, 0), p.add(0, 0, -r)};
            for (int i = 0; i < 4; i++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    vertex(b, matrix, p.add(0, h * sign, 0), .39f * d.light, .008f * d.light, .016f * d.light, 1);
                    vertex(b, matrix, ring[i], .24f * d.light, .003f * d.light, .008f * d.light, 1);
                    vertex(b, matrix, ring[(i + 1) % 4], .31f * d.light, .005f * d.light, .01f * d.light, 1);
                }
            }
        }
    }

    private static void square(BufferBuilder b, Matrix4f matrix, Vec3 center, Vec3 x, Vec3 y,
                               float red, float green, float blue, float alpha) {
        Vec3 a = center.subtract(x).subtract(y), c = center.add(x).add(y);
        vertex(b, matrix, a, red, green, blue, alpha);
        vertex(b, matrix, center.add(x).subtract(y), red, green, blue, alpha);
        vertex(b, matrix, c, red, green, blue, alpha);
        vertex(b, matrix, c, red, green, blue, alpha);
        vertex(b, matrix, center.subtract(x).add(y), red, green, blue, alpha);
        vertex(b, matrix, a, red, green, blue, alpha);
    }

    private static void vertex(BufferBuilder b,Matrix4f m,Vec3 p,float r,float g,float blue,float a) {
        b.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(r,g,blue,a).endVertex();
    }
}
