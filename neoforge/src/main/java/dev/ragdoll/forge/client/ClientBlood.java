package dev.ragdoll.forge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.body.ImpactMaterial;
import dev.ragdoll.forge.net.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayDeque;
import java.util.Iterator;

/** Client-side blood mist, bounded droplets and collision-surface stains. */
public final class ClientBlood {
    static final int MAX_DROPS=512,MAX_STAINS=2048,LIFETIME=3600;
    private static final int FRAGMENT_LIFETIME = 240;
    private static final DustParticleOptions MIST = new DustParticleOptions(new Vector3f(.45f, .02f, .02f), 1);
    private static final DustParticleOptions SUBTLE_MIST = new DustParticleOptions(new Vector3f(.45f, .02f, .02f), .60f);
    private static final DustParticleOptions SLASH_MIST = new DustParticleOptions(new Vector3f(.64f, .018f, .012f), 1.28f);
    private static final ResourceLocation WHITE_TEXTURE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");
    private static final ArrayDeque<Drop> DROPS=new ArrayDeque<>();
    private static final ArrayDeque<Stain> STAINS=new ArrayDeque<>();
    private static ClientLevel world;
    private static final ArrayDeque<WaterBlood> WATER = new ArrayDeque<>();
    private static final class WaterBlood {
        Vec3 p, previous; int age; float strength;
        final double phase;
        WaterBlood(Vec3 p) {
            this.p=this.previous=p; strength=.35f;
            phase=RandomSource.create(Double.doubleToLongBits(p.x*31+p.z*17+p.y)).nextDouble()*Math.PI*2;
        }
        float density(double x,double z,float time,double radius,double opacity) {
            double angle=phase+.002*time, c=Math.cos(angle),s=Math.sin(angle);
            double u=(x*c-z*s)/radius,v=(x*s+z*c)/radius;
            double cloud=Math.exp(-2.4*(u*u+v*v));
            for(int i=0;i<3;i++) {
                double a=phase+i*2.094;
                double dx=u-.65*Math.cos(a),dz=v-.65*Math.sin(a);
                cloud+=.45*Math.exp(-5*(dx*dx+dz*dz));
            }
            double tendrils=.78+.22*Math.sin(6*u+Math.sin(v*4)+phase)*Math.sin(v*5-phase);
            return (float)Math.min(.65,cloud*tendrils*opacity);
        }
    }
    private static void waterBlood(ClientLevel level, Vec3 point, ImpactMaterial material) {
        if (material.isBone() || !BloodOptions.WATER_BLOOD.get()) return;
        BlockPos pos=BlockPos.containing(point);
        if (!level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) return;
        for(int i=0;i<16 && level.getFluidState(pos.above()).is(net.minecraft.tags.FluidTags.WATER);i++) pos=pos.above();
        if (level.getFluidState(pos.above()).is(net.minecraft.tags.FluidTags.WATER)
                || !level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()) return;
        double y=pos.getY()+level.getFluidState(pos).getHeight(level,pos);
        Vec3 surface=new Vec3(point.x,y,point.z);
        for(WaterBlood patch:WATER) if(patch.p.distanceToSqr(surface)<.5) {
            if(patch.age<20) {patch.strength=Math.min(.8f,patch.strength+.04f);return;}
        }
        if(WATER.size()>=32)WATER.removeFirst();
        WATER.addLast(new WaterBlood(surface));
    }
    private static final class Drop {
        Vec3 p,previous,v;int age,light;final float radius;final long seed;
        final boolean runoff;
        final ImpactMaterial material;
        Drop(Vec3 p,Vec3 v,float radius,long seed,int light,boolean runoff,ImpactMaterial material) {
            this.p=this.previous=p;this.v=v;this.radius=radius;this.seed=seed;this.light=light;
            this.runoff=runoff;
            this.material=material;
        }
    }
    private static final class Stain {
        final Vec3 p;float radius;final long seed;final float[] edge=new float[10];int age,light;
        final ImpactMaterial material;
        Stain(Vec3 p,float radius,long seed,int light,ImpactMaterial material) {
            this.p=p;this.radius=radius;this.seed=seed;this.light=light;var random=RandomSource.create(seed);
            this.material=material;
            for(int i=0;i<edge.length;i++)edge[i]=.65f+random.nextFloat()*.35f;
        }
        int lifetime() { return material.isBone() ? FRAGMENT_LIFETIME : LIFETIME; }
    }
    private ClientBlood() {}
    public static void clear() {DROPS.clear();STAINS.clear();WATER.clear();world=null;}
    private static void use(ClientLevel level) {if(world!=level){clear();world=level;}}
    public static void spawn(Net.Blood msg) {
        boolean groundBlood = BloodOptions.GROUND_BLOOD.get();
        boolean drip = msg.count() <= 2;
        boolean mist = !drip && BloodOptions.BLOOD_MIST.get();
        if (!groundBlood) {
            clear();
            if (!mist) return;
        }
        var mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(msg.dimension())) return;
        if (!Double.isFinite(msg.x() + msg.y() + msg.z() + msg.vx() + msg.vy() + msg.vz())) return;
        Vec3 p = new Vec3(msg.x(), msg.y(), msg.z());
        if (mc.player == null || mc.player.distanceToSqr(p) > 48 * 48) return;
        if (mist && mc.player.distanceToSqr(p) <= 32 * 32) spawnMist(mc.level, p, msg);
        if (!groundBlood) return;
        use(mc.level);
        if (mc.level.getFluidState(BlockPos.containing(p)).is(net.minecraft.tags.FluidTags.WATER)) {
            waterBlood(mc.level,p,msg.material());return;
        }
        var random = RandomSource.create(msg.seed());
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p));
        double spread=drip?.015:.12;
        for(int i=0;i<Math.min(32,msg.count());i++) {
            if(DROPS.size()>=MAX_DROPS)DROPS.removeFirst();
            Vec3 v=new Vec3(msg.vx()+(random.nextDouble()-.5)*spread,msg.vy()+random.nextDouble()*spread,msg.vz()+(random.nextDouble()-.5)*spread);
            boolean runoff = msg.burst() == Net.Burst.RUNOFF;
            float radius = (runoff ? .022f : .012f) + random.nextFloat() * (runoff ? .016f : .013f);
            if (msg.material().isBone()) radius *= 1.55f;
            DROPS.addLast(new Drop(p,v,radius,random.nextLong(),light,runoff,msg.material()));
        }
    }
    static int mistCount(Net.Blood msg, boolean subtle) {
        if (msg.count() <= 2 || msg.burst() == Net.Burst.RUNOFF) return 0;
        if (msg.burst() == Net.Burst.SLASH && !msg.material().isBone()) return subtle ? 6 : 18;
        int count = (int) Math.round((Math.min(32, msg.count()) - 2) * .6) + 1;
        return subtle ? (count + 1) / 2 : count;
    }

    private static void spawnMist(ClientLevel level, Vec3 at, Net.Blood msg) {
        boolean subtle = BloodOptions.SUBTLE_BLOOD_MIST.get();
        int count = mistCount(msg, subtle);
        if (msg.burst() == Net.Burst.SLASH && !msg.material().isBone()) {
            slashMist(level, at, msg, count, subtle);
            return;
        }
        DustParticleOptions particle = subtle ? SUBTLE_MIST : MIST;
        if (msg.material().isBone()) {
            int color = boneColor(msg.material(), true);
            particle = new DustParticleOptions(new Vector3f(red(color), green(color), blue(color)), subtle ? .43f : .72f);
        }
        var random = RandomSource.create(msg.seed());
        for (int i = 0; i < count; i++) {
            level.addParticle(particle, at.x + random.nextGaussian() * .08,
                    at.y + random.nextGaussian() * .08, at.z + random.nextGaussian() * .08,
                    random.nextGaussian() * .02, random.nextGaussian() * .02, random.nextGaussian() * .02);
        }
    }

    // Distribute dust across the cut, perpendicular to the incoming blow. Vanilla dust
    // normalizes velocity, so the initial positions also define the width of the fan.
    private static void slashMist(ClientLevel level, Vec3 at, Net.Blood msg, int count, boolean subtle) {
        var random = RandomSource.create(msg.seed());
        double length = Math.hypot(msg.vx(), msg.vz());
        double nx = length > 1e-5 ? msg.vx() / length : 0;
        double nz = length > 1e-5 ? msg.vz() / length : 1;
        Vec3 sweep = msg.sweep();
        boolean directed = sweep.lengthSqr() > 0;
        double tilt = random.nextBoolean() ? .16 : -.16;
        double scale = subtle ? .58 : 1;
        for (int i = 0; i < count; i++) {
            double t = 2 * (i + random.nextDouble()) / count - 1;
            double side = t * .49 * scale;
            double out = (.04 + random.nextDouble() * .14) * scale;
            double rise = ((directed ? 0 : tilt * t) + random.nextGaussian() * .062) * scale;
            var dust = subtle ? SUBTLE_MIST : (i % 3 == 0 || Math.abs(t) > .78) ? MIST : SLASH_MIST;
            if (directed) {
                // Keep the same particle count, bias the fan and its motion toward the end of the stroke.
                double along = (t * .49 + .23) * scale;
                double speed = .76 + t * .58;
                double scatter = random.nextGaussian() * .06 * scale;
                level.addParticle(dust, at.x + nx * out + sweep.x * along - nz * scatter,
                        at.y + sweep.y * along + rise, at.z + nz * out + sweep.z * along + nx * scatter,
                        nx * .32 + sweep.x * speed, .08 + sweep.y * speed, nz * .32 + sweep.z * speed);
            } else {
                level.addParticle(dust, at.x + nx * out - nz * side, at.y + rise, at.z + nz * out + nx * side,
                        nx * .32 - nz * t * .95, .08 + rise * 1.3, nz * .32 + nx * t * .95);
            }
        }
    }

    public static void tick(ClientLevel level) {
        if(!dev.ragdoll.forge.BloodOptions.GROUND_BLOOD.get()){clear();return;}
        use(level);
        for(Iterator<Drop> it=DROPS.iterator();it.hasNext();) {
            Drop d=it.next();
            if(++d.age>80 || !level.hasChunkAt(BlockPos.containing(d.p))) {it.remove();continue;}
            if(!level.getFluidState(BlockPos.containing(d.p)).isEmpty()) {waterBlood(level,d.p,d.material);it.remove();continue;}
            d.previous=d.p;d.v=d.v.add(0,-.025,0).scale(.98);
            Vec3 end=d.p.add(d.v);
            var hit=level.clip(new ClipContext(d.p,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,Minecraft.getInstance().player));
            if(hit.getType()!=HitResult.Type.MISS) {
                if(level.getFluidState(hit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER))
                    waterBlood(level,hit.getLocation().add(0,-.01,0),d.material);
                else if(hit.getDirection()==Direction.UP && level.getFluidState(hit.getBlockPos()).isEmpty()) stain(level,hit.getLocation(),d);
                it.remove();
            } else {
                d.p = end;
                d.light = LevelRenderer.getLightColor(level, BlockPos.containing(end));
            }
        }
        if(!BloodOptions.WATER_BLOOD.get()) WATER.clear();
        for(var it=WATER.iterator();it.hasNext();) {
            WaterBlood patch=it.next();patch.previous=patch.p;
            BlockPos pos=BlockPos.containing(patch.p.add(0,-.05,0));
            if(!WaterBloodFade.visible(patch.strength, ++patch.age) || !level.hasChunkAt(pos)
                    || !level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) {it.remove();continue;}
            Vec3 flow=level.getFluidState(pos).getFlow(level,pos).multiply(.025,0,.025);
            Vec3 next=patch.p.add(flow);
            BlockPos dest=BlockPos.containing(next.add(0,-.05,0));
            var fluid=level.getFluidState(dest);
            if(level.hasChunkAt(dest) && fluid.is(net.minecraft.tags.FluidTags.WATER)
                    && level.getFluidState(dest.above()).isEmpty())
                patch.p=new Vec3(next.x,dest.getY()+fluid.getHeight(level,dest),next.z);
        }
        for(Iterator<Stain> it=STAINS.iterator();it.hasNext();) {
            Stain s=it.next();s.age++;
            BlockPos pos=BlockPos.containing(s.p.add(0,-.01,0));
            if(s.age%20==0) {
                if(!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty() || !supported(level,s.p)) {it.remove();continue;}
                s.light = stainLight(level, s.p);
                if(level.isRainingAt(pos.above()))s.age+=160;
            }
            if(s.age>=s.lifetime())it.remove();
        }
    }
    private static boolean supported(ClientLevel level,Vec3 p) {
        return dev.ragdoll.forge.body.BloodSurface.supported(level,p,Minecraft.getInstance().player);
    }
    private static void stain(ClientLevel level,Vec3 point,Drop d) {
        // Repeated drips feed one bounded pool instead of piling up identical decals.
        if (d.runoff) {
            var recent = STAINS.descendingIterator();
            for (int i = 0; i < 128 && recent.hasNext(); i++) {
                Stain stain = recent.next();
                if (stain.material.isBone() || Math.abs(stain.p.y - point.y) >= .01 || stain.p.distanceToSqr(point) >= .14 * .14) continue;
                float radius = Math.min(.45f, (float) Math.sqrt(stain.radius * stain.radius + d.radius * d.radius * 5));
                if (dev.ragdoll.forge.body.BloodSurface.fits(level, stain.p, radius, Minecraft.getInstance().player)) stain.radius = radius;
                stain.age = 0;
                stain.light = stainLight(level, stain.p);
                recent.remove();
                STAINS.addLast(stain);
                return;
            }
        }
        // Separate small lobes fit actual top faces, including slabs, rather than one large floating quad.
        var random=RandomSource.create(d.seed);
        if (d.material.isBone()) {
            float size = d.radius * 1.25f;
            if (dev.ragdoll.forge.body.BloodSurface.fits(level,point,size,Minecraft.getInstance().player)) {
                if (STAINS.size() >= MAX_STAINS) STAINS.removeFirst();
                STAINS.addLast(new Stain(point, size, d.seed, stainLight(level, point), d.material));
            }
            return;
        }
        for(int i=0;i<3;i++) {
            float radius=d.radius*(i==0?3.5f:1.7f);
            Vec3 p=point.add(i==0?0:(random.nextDouble()-.5)*.17,0,i==0?0:(random.nextDouble()-.5)*.17);
            if(!dev.ragdoll.forge.body.BloodSurface.fits(level,p,radius,Minecraft.getInstance().player))continue;
            if(STAINS.size()>=MAX_STAINS)STAINS.removeFirst();
            STAINS.addLast(new Stain(p, radius, random.nextLong(), stainLight(level, p), d.material));
        }
    }
    private static int stainLight(ClientLevel level, Vec3 surface) {
        // Sample the exposed side of the actual hit surface, also on slabs and stairs.
        return LevelRenderer.getLightColor(level, BlockPos.containing(surface.x, surface.y + .003, surface.z));
    }

    public static void render(RenderLevelStageEvent event) {
        if(!dev.ragdoll.forge.BloodOptions.GROUND_BLOOD.get()){clear();return;}
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || world==null || Minecraft.getInstance().level!=world)return;
        if(DROPS.isEmpty() && STAINS.isEmpty() && WATER.isEmpty())return;
        var oldShader = RenderSystem.getShader();
        int oldTexture = RenderSystem.getShaderTexture(0), oldLightmap = RenderSystem.getShaderTexture(2);
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(GameRenderer::getParticleShader);
            RenderSystem.setShaderTexture(0, WHITE_TEXTURE);
            Minecraft.getInstance().gameRenderer.lightTexture().turnOnLightLayer();
            drawBlood(event);
        } finally {
            RenderSystem.setShaderTexture(0, oldTexture);
            RenderSystem.setShaderTexture(2, oldLightmap);
            RenderSystem.setShader(() -> oldShader);
            RenderSystem.enableCull();RenderSystem.depthMask(true);RenderSystem.disableBlend();
        }
    }

    private static void drawBlood(RenderLevelStageEvent event) {
        Vec3 camera=event.getCamera().getPosition();Matrix4f matrix=event.getPoseStack().last().pose();
        boolean pixelStyle = BloodOptions.STYLE.get() == BloodOptions.Style.PIXEL;
        BufferBuilder b=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.PARTICLE);
        for(Stain s:STAINS) {
            if(s.p.distanceToSqr(camera)>48*48)continue;
            float fresh=Math.max(0,1-s.age/600f),alpha=Math.min(1,(LIFETIME-s.age)/400f)*.94f;
            float red=.16f+.25f*fresh;
            // Offset from the collision surface avoids fighting the block's own depth.
            Vec3 center=s.p.add(0,.003,0).subtract(camera);
            if (s.material.isBone()) {
                renderBoneFragment(b, matrix, s, center);
                continue;
            }
            if (pixelStyle) {
                renderPixelStain(b, matrix, s, center, fresh, alpha);
                continue;
            }
            for(int i=0;i<10;i++) {
                int j=(i+1)%10;double a=i*Math.PI/5,c=j*Math.PI/5;
                vertex(b,matrix,center,red,.006f,.012f,alpha,s.light);
                vertex(b,matrix,center.add(Math.cos(a)*s.radius*s.edge[i],0,Math.sin(a)*s.radius*s.edge[i]),red*.8f,.005f,.01f,alpha*.8f,s.light);
                vertex(b,matrix,center.add(Math.cos(c)*s.radius*s.edge[j],0,Math.sin(c)*s.radius*s.edge[j]),red*.8f,.005f,.01f,alpha*.8f,s.light);
            }
        }
        for(WaterBlood patch:WATER) {
            if(patch.p.distanceToSqr(camera)>48*48)continue;
            float time=patch.age+event.getPartialTick().getGameTimeDeltaPartialTick(false);
            double radius=WaterBloodFade.radius(time), extent=radius*1.7;
            double opacity=WaterBloodFade.opacity(patch.strength,time,radius);
            if (opacity * WaterBloodFade.MAX_CLOUD < WaterBloodFade.CUTOFF) continue;
            Vec3 origin=patch.previous.lerp(patch.p,event.getPartialTick().getGameTimeDeltaPartialTick(false));
            // A continuous density field gives translucent wisps without visible square patches.
            // Align tiles to block boundaries so the effect cannot smear onto a dry riverbank.
            double step=.25;
            double minX=Math.floor((origin.x-extent)/step)*step,minZ=Math.floor((origin.z-extent)/step)*step;
            for(double x=minX;x<origin.x+extent;x+=step)for(double z=minZ;z<origin.z+extent;z+=step) {
                BlockPos pos=BlockPos.containing(x+step/2,origin.y-.05,z+step/2);
                var fluid=world.getFluidState(pos);
                if(!fluid.is(net.minecraft.tags.FluidTags.WATER) || !world.getFluidState(pos.above()).isEmpty()
                        || !world.getBlockState(pos).getCollisionShape(world,pos).isEmpty())continue;
                float a0=patch.density(x-origin.x,z-origin.z,time,radius,opacity);
                float a1=patch.density(x+step-origin.x,z-origin.z,time,radius,opacity);
                float a2=patch.density(x+step-origin.x,z+step-origin.z,time,radius,opacity);
                float a3=patch.density(x-origin.x,z+step-origin.z,time,radius,opacity);
                if(Math.max(Math.max(a0,a1),Math.max(a2,a3)) < WaterBloodFade.CUTOFF)continue;
                double y=pos.getY()+fluid.getHeight(world,pos)+.006;
                Vec3 p0=new Vec3(x,y,z).subtract(camera),p1=p0.add(step,0,0),p2=p0.add(step,0,step),p3=p0.add(0,0,step);
                int light=LevelRenderer.getLightColor(world,pos.above());
                waterVertex(b,matrix,p0,a0,light);waterVertex(b,matrix,p1,a1,light);waterVertex(b,matrix,p2,a2,light);
                waterVertex(b,matrix,p2,a2,light);waterVertex(b,matrix,p3,a3,light);waterVertex(b,matrix,p0,a0,light);
            }
        }
        if (pixelStyle) renderPixelDrops(b, matrix, event, camera);
        else renderDetailedDrops(b, matrix, event.getPartialTick().getGameTimeDeltaPartialTick(false), camera);
        var mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
    }

    private static void waterVertex(BufferBuilder b,Matrix4f matrix,Vec3 p,float alpha,int light) {
        vertex(b,matrix,p,.36f-.12f*alpha,.012f,.024f,alpha,light);
    }

    private static void renderBoneFragment(BufferBuilder b, Matrix4f matrix, Stain fragment, Vec3 center) {
        double angle = (fragment.seed & 255) * (Math.PI / 128);
        Vec3 along = new Vec3(Math.cos(angle), 0, Math.sin(angle)).scale(fragment.radius);
        Vec3 across = new Vec3(-along.z, 0, along.x).scale(.48);
        int color = boneColor(fragment.material, false);
        float alpha = Math.min(1, (FRAGMENT_LIFETIME - fragment.age) / 35f);
        vertex(b, matrix, center.subtract(along), red(color) * .72f, green(color) * .72f, blue(color) * .72f, alpha, fragment.light);
        vertex(b, matrix, center.add(along).subtract(across), red(color), green(color), blue(color), alpha, fragment.light);
        vertex(b, matrix, center.add(along.scale(.4)).add(across), red(color), green(color), blue(color), alpha, fragment.light);
    }

    private static void renderPixelStain(BufferBuilder b, Matrix4f matrix, Stain stain, Vec3 center, float fresh, float alpha) {
        double size = stain.radius * .62;
        Vec3 x = new Vec3(size / 2, 0, 0), z = new Vec3(0, 0, size / 2);
        float red = .23f + .29f * fresh;
        for (PixelBlood.Cell cell : PixelBlood.SPLASH) {
            Vec3 at = center.add(cell.u(stain.seed) * size, 0, cell.v(stain.seed) * size);
            square(b, matrix, at, x, z, red, .014f, .016f, alpha * (.97f / .94f), stain.light);
        }
    }

    private static void renderPixelDrops(BufferBuilder b, Matrix4f matrix, RenderLevelStageEvent event, Vec3 camera) {
        var rotation = event.getCamera().rotation();
        var x = new Vector3f(1, 0, 0).rotate(rotation);
        var y = new Vector3f(0, 1, 0).rotate(rotation);
        Vec3 right = new Vec3(x.x, x.y, x.z), up = new Vec3(y.x, y.y, y.z);
        for (Drop drop : DROPS) {
            Vec3 at = drop.previous.lerp(drop.p, event.getPartialTick().getGameTimeDeltaPartialTick(false)).subtract(camera);
            int color = boneColor(drop.material, false);
            square(b, matrix, at, right.scale(drop.radius), up.scale(drop.radius),
                    drop.material.isBone() ? red(color) : .43f,
                    drop.material.isBone() ? green(color) : .022f,
                    drop.material.isBone() ? blue(color) : .021f, 1, drop.light);
        }
    }

    private static void renderDetailedDrops(BufferBuilder b, Matrix4f matrix, float delta, Vec3 camera) {
        for (Drop d : DROPS) {
            Vec3 p = d.previous.lerp(d.p, delta).subtract(camera);
            boolean bone = d.material.isBone();
            int color = boneColor(d.material, false);
            double r = d.radius, h = r * (bone ? 1.15 : 1 + Math.min(2, d.v.length() * 5));
            Vec3[] ring = {p.add(r, 0, 0), p.add(0, 0, r), p.add(-r, 0, 0), p.add(0, 0, -r)};
            for (int i = 0; i < 4; i++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    if (bone) {
                        boneVertex(b, matrix, p.add(0, h * sign, 0), color, 1, d.light);
                        boneVertex(b, matrix, ring[i], color, .69f, d.light);
                        boneVertex(b, matrix, ring[(i + 1) % 4], color, .85f, d.light);
                    } else {
                        vertex(b, matrix, p.add(0, h * sign, 0), .39f, .008f, .016f, 1, d.light);
                        vertex(b, matrix, ring[i], .24f, .003f, .008f, 1, d.light);
                        vertex(b, matrix, ring[(i + 1) % 4], .31f, .005f, .01f, 1, d.light);
                    }
                }
            }
        }
    }

    // Representative opaque texels from the three vanilla skeleton textures.
    private static int boneColor(ImpactMaterial material, boolean dust) {
        return switch (material) {
            case BONE -> dust ? 0xd3d3d3 : 0xbcbcbc;
            case STRAY_BONE -> dust ? 0xc5d6d5 : 0x9caeac;
            case WITHER_BONE -> dust ? 0x3c4141 : 0x343434;
            case BLOOD -> 0;
        };
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }

    private static void boneVertex(BufferBuilder b, Matrix4f matrix, Vec3 at, int rgb, float shade, int light) {
        vertex(b, matrix, at, red(rgb) * shade, green(rgb) * shade, blue(rgb) * shade, 1, light);
    }

    private static void square(BufferBuilder b, Matrix4f matrix, Vec3 center, Vec3 x, Vec3 y,
                               float red, float green, float blue, float alpha, int light) {
        Vec3 a = center.subtract(x).subtract(y), c = center.add(x).add(y);
        vertex(b, matrix, a, red, green, blue, alpha, light);
        vertex(b, matrix, center.add(x).subtract(y), red, green, blue, alpha, light);
        vertex(b, matrix, c, red, green, blue, alpha, light);
        vertex(b, matrix, c, red, green, blue, alpha, light);
        vertex(b, matrix, center.subtract(x).add(y), red, green, blue, alpha, light);
        vertex(b, matrix, a, red, green, blue, alpha, light);
    }

    private static void vertex(BufferBuilder b, Matrix4f m, Vec3 p, float r, float g, float blue, float a, int light) {
        b.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setUv(.5f, .5f).setColor(r, g, blue, a).setLight(light);
    }
}
