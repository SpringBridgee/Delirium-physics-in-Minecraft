package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.body.BloodMarks;
import dev.ragdoll.forge.body.CowParts;
import dev.ragdoll.forge.body.CowPose;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.ImpactMaterial;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class BodyBlood {
    private static final ResourceLocation BLOOD_TEXTURE = ResourceLocation.fromNamespaceAndPath("activeragdoll", "textures/effect/blood.png");
    private static final ResourceLocation WHITE_TEXTURE = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final Map<Integer, SkinMarks> MARKS = new HashMap<>();
    private static final int MAX_FLOWS = 4096;
    private static final Map<Long, PixelBlood.Flow> FLOWS = new LinkedHashMap<>(64, .75f, true);

    private BodyBlood() {}

    /** Index the server's trail once per tracking update. The index lives exactly as long as its marks. */
    static final class SkinMarks {
        final ListTag marks;
        private final Map<Long, Runoff> runoff;

        private static final class Runoff {
            boolean head, body;
            int underarm, sleeve;

            void include(CompoundTag mark) {
                int part = mark.getInt("Part");
                if (part == Skeleton.HEAD) {
                    head = true;
                    return;
                }
                body = true;
                if (!mark.contains("Face") || mark.getInt("Face") != 0) return;
                int side = mark.getInt("Side");
                if (Math.abs(side) != 1) return;
                int arm = side > 0 ? Skeleton.L_UARM : Skeleton.R_UARM;
                if (part == Skeleton.BODY) underarm |= 1 << arm;
                if (part == arm) sleeve |= 1 << arm;
            }
        }

        SkinMarks(ListTag marks) {
            this.marks = marks;
            Map<Long, Runoff> sources = null;
            for (int i = 0; i < marks.size(); ++i) {
                var mark = marks.getCompound(i);
                if (!mark.getBoolean("Runoff") || !mark.contains("Source")) continue;
                if (sources == null) sources = new HashMap<>();
                long source = mark.getLong("Source");
                sources.computeIfAbsent(source, ignored -> new Runoff()).include(mark);
            }
            runoff = sources == null ? Map.of() : sources;
        }

        HeadTrail.Neck neck(CompoundTag wound, boolean pixel, LimbMesh.DecalPose pose, Appearance appearance, int severed) {
            // Pixel skin hides all server runoff. Detailed skin can already have a full path.
            Runoff path = pixel ? null : runoff.get(wound.getLong("Seed"));
            // A deposit on the side of the torso is buried under the arm. Complete just the
            // exposed sleeve, and only until the server has already stained that same face.
            int missing = path != null && path.body ? path.underarm & ~path.sleeve : -1;
            return missing == 0 ? null : new HeadTrail.Neck(pose, appearance, severed, path != null && path.head, missing);
        }
    }

    public static void receive(int id, CompoundTag tag) {
        if (tag == null) return;
        ListTag list = tag.getList("Marks", Tag.TAG_COMPOUND).copy();
        while (list.size() > BloodMarks.MAX) list.remove(list.size() - 1);
        MARKS.put(id, new SkinMarks(list));
    }

    public static void remove(int id) { MARKS.remove(id); }
    public static void clear() { MARKS.clear(); FLOWS.clear(); }

    public static void drawAnimatedCow(net.minecraft.world.entity.animal.Cow cow, float delta,
                                       PoseStack stack, MultiBufferSource buffers, int light) {
        if (MARKS.containsKey(cow.getId()) && !cow.isBaby() && !cow.isPassenger() && !cow.isInWaterOrBubble())
            drawCow(cow, CowPose.animated(cow, delta), delta, stack, buffers, light);
    }

    public static void drawCow(Entity entity, CowPose pose, float delta, PoseStack stack, MultiBufferSource buffers, int light) {
        var skin = MARKS.get(entity.getId());
        if (skin == null || skin.marks.isEmpty() || entity.isInvisible() || ShaderPass.shadows() || !BloodOptions.BODY_BLOOD.get()) return;
        var marks = skin.marks;
        boolean pixel = BloodOptions.STYLE.get() == BloodOptions.Style.PIXEL;
        Vec3 origin = new Vec3(Mth.lerp(delta, entity.xOld, entity.getX()), Mth.lerp(delta, entity.yOld, entity.getY()),
                Mth.lerp(delta, entity.zOld, entity.getZ()));
        Function<ResourceLocation, VertexConsumer> layer = texture -> buffers.getBuffer(BloodRenderLayer.layer(texture));
        for (int i = 0; i < marks.size(); i++) {
            CompoundTag mark = marks.getCompound(i);
            int part = mark.getInt("Part");
            if (part < 0 || part >= CowParts.COUNT || !visibleMark(mark, pixel, false)) continue;
            Surface surface = Surface.cow(pose, origin, stack.last(), light, mark, part);
            if (surface != null) drawStain(surface, null, layer, mark, entity.level().getGameTime(), pixel,
                    BloodOptions.WOUNDS.get(), entity instanceof LivingEntity);
        }
    }

    // Render directly from the immutable component. Never retain or mutate its tag.
    @SuppressWarnings("deprecation")
    private static ListTag armorMarks(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(BloodMarks.KEY)) return null;
        return data.getUnsafe().getList(BloodMarks.KEY, Tag.TAG_COMPOUND);
    }

    public static void draw(PoseSource pose, Entity entity, float delta, PoseStack matrices, MultiBufferSource buffers, int light) {
        if (entity.isInvisible() || ShaderPass.shadows()) return;
        // Read the original lists in skin/slot order. Do not concatenate all their entries every frame.
        ListTag[] groups = null;
        int count = 0;
        var skin = MARKS.get(entity.getId());
        if (skin != null && !skin.marks.isEmpty() && BloodOptions.BODY_BLOOD.get()) {
            groups = new ListTag[1 + ARMOR_SLOTS.length];
            groups[count++] = skin.marks;
        }
        boolean armorBlood = BloodOptions.ARMOR_BLOOD.get();
        if (armorBlood) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                var stack = BloodMarks.equipment(entity, slot);
                if (!(stack.getItem() instanceof ArmorItem armor) || armor.getEquipmentSlot() != slot) continue;
                var stains = armorMarks(stack);
                if (stains == null || stains.isEmpty()) continue;
                if (groups == null) groups = new ListTag[1 + ARMOR_SLOTS.length];
                groups[count++] = stains;
            }
        }
        if (groups == null) return;

        boolean skeleton = ImpactMaterial.skeletonModel(entity);
        boolean boneMode = ImpactMaterial.of(entity).isBone();
        boolean piglin = HostTypes.piglinModel(entity);
        boolean illager = HostTypes.illagerModel(HostTypes.appearanceType(entity));
        boolean pixelStyle = BloodOptions.STYLE.get() == BloodOptions.Style.PIXEL;
        boolean showWounds = BloodOptions.WOUNDS.get();
        float skinOpacity = BloodOptions.SKIN_OPACITY.get() / 100f;
        boolean leggings = armorBlood && wearsArmor(entity, EquipmentSlot.LEGS);
        boolean boots = armorBlood && wearsArmor(entity, EquipmentSlot.FEET);
        int severed = ClientBodies.severed(entity.getId());
        boolean fades = entity instanceof LivingEntity && entity.isAlive();
        long now = entity.level().getGameTime();
        Vec3 origin = new Vec3(Mth.lerp(delta, entity.xOld, entity.getX()), Mth.lerp(delta, entity.yOld, entity.getY()),
                Mth.lerp(delta, entity.zOld, entity.getZ()));
        var sampled = new LimbMesh.DecalPose(pose, delta);
        var appearance = new Appearance(skeleton, piglin, illager, boneMode, showWounds, skinOpacity);
        Function<ResourceLocation, VertexConsumer> layer = texture -> buffers.getBuffer(BloodRenderLayer.layer(texture));
        for (int group = 0; group < count; group++) {
            var marks = groups[group];
            for (int i = 0; i < marks.size(); i++) {
                CompoundTag mark = marks.getCompound(i);
                int part = mark.getInt("Part");
                if (part < 0 || part >= Skeleton.PARTS || !visibleMark(mark, pixelStyle, boneMode)) continue;
                Surface surface = Surface.at(sampled, origin, matrices.last(), light, mark, part, appearance);
                if (surface == null) continue;
                if (appearance.bone(mark)) {
                    drawBoneScar(surface, layer.apply(WHITE_TEXTURE), mark, pixelStyle);
                    continue;
                }
                Waist waist = part == Skeleton.BODY && surface.axis != 1 && !skeleton && !illager && !mark.getBoolean("Armor")
                        ? new Waist(surface, sampled, severed, leggings, boots)
                        : null;
                var neck = part == Skeleton.HEAD && skin != null && marks == skin.marks
                        && !mark.getBoolean("Runoff") ? skin.neck(mark, pixelStyle, sampled, appearance, severed) : null;
                drawStain(surface, waist, layer, mark, now, pixelStyle, showWounds, fades, neck);
            }
        }
    }

    static boolean visibleMark(CompoundTag mark, boolean pixelStyle, boolean boneMode) {
        // Reject hidden runoff before building a skinned surface for each deposit.
        return !mark.getBoolean("Runoff") || (!boneMode && (!pixelStyle || mark.getBoolean("Armor")));
    }

    static void drawStain(Surface surface, Waist waist, Function<ResourceLocation, VertexConsumer> layer, CompoundTag mark, long now,
                          boolean pixelStyle, boolean showWounds, boolean fades) {
        drawStain(surface, waist, layer, mark, now, pixelStyle, showWounds, fades, null);
    }

    static void drawStain(Surface surface, Waist waist, Function<ResourceLocation, VertexConsumer> layer, CompoundTag mark, long now,
                          boolean pixelStyle, boolean showWounds, boolean fades, HeadTrail.Neck neck) {
        if (surface == null) return;
        // Keep continuous bleeding for droplets and pools. Skin pixels have a
        // single thin trail per wound, so never layer runoff deposits over them.
        boolean pixelSkin = pixelStyle && !mark.getBoolean("Armor");
        String kind = mark.getString("Kind");
        if (kind.equals("stab")) kind = "arrow"; // Reuse the puncture art only.
        Stroke stroke = kind.equals("slash") ? surface.stroke(mark) : null;
        boolean wound = kind.equals("gun") || kind.equals("arrow") || kind.equals("slash");
        long age = Math.max(0, now - mark.getLong("Born"));
        float woundOpacity = 0;
        if (wound && showWounds) {
            if (mark.getBoolean("Dried")) woundOpacity = pixelSkin ? 0 : .65f;
            else if (pixelSkin && fades) woundOpacity = Mth.clamp((BloodMarks.WOUND_LIFETIME - age) / 400f, 0, 1);
            else woundOpacity = 1;
        }
        float fresh = !pixelSkin && mark.contains("WetUntil")
                ? Math.max(0, 1 - Math.max(0, now - mark.getLong("WetUntil")) / 800f)
                : Math.max(0, 1 - age / 1200f);
        long seed = mark.getLong("Seed");
        if (mark.getBoolean("Runoff")) {
            float radius = Mth.clamp(mark.getFloat("Radius"), .3f, 1.5f) * (1 + 1.15f * absorption(mark, age));
            drawSoakedPatch(surface, layer, seed, radius, fresh, pixelStyle, false);
            return;
        }
        if (!pixelSkin && mark.contains("BleedFor")) {
            // Detailed textures and armor retain progressive soaking.
            drawSoakedPatch(surface, layer, seed, 1.25f + 2.15f * absorption(mark, age), fresh, pixelStyle, true);
        }
        // The server records the cut in model pixels. Keep existing wounds across option changes.
        if (mark.contains("CutX") && !mark.getBoolean("Armor")) {
            var vertices = layer.apply(WHITE_TEXTURE);
            drawIncision(surface, vertices, mark, age, fresh, woundOpacity, pixelStyle);
            if (pixelSkin || neck != null || !mark.contains("BleedFor")) {
                drawFlow(surface, waist, vertices, PixelBlood.cells(kind), surface.stamp(seed, false), seed, age, fresh, true, neck);
            }
            return;
        }
        if (pixelStyle) {
            var vertices = layer.apply(WHITE_TEXTURE);
            float spread = mark.getBoolean("Trauma") ? Mth.clamp(mark.getFloat("Radius") / 1.45f, .55f, 2.2f) : 1;
            var cells = stroke != null && stroke.diagonal() ? PixelBlood.diagonalSlash(seed)
                    : pixelSkin ? PixelBlood.skinCells(kind, seed) : PixelBlood.cells(kind);
            Stamp stamp = stroke == null ? surface.stamp(seed, pixelSkin && kind.equals("slash")) : surface.stamp(stroke);
            drawPixels(surface, waist, vertices, cells, stamp, age, fresh, woundOpacity, spread);
            if (wound && (pixelSkin || !mark.contains("BleedFor"))) {
                drawFlow(surface, waist, vertices, cells, stamp, seed, age, fresh, true, neck);
            }
        } else {
            float radius = Mth.clamp(mark.getFloat("Radius"), .5f, 3f) * (1 + Math.min(1, age / 100f) * .3f);
            drawDetailed(surface, waist, layer, wound, kind, seed, radius, fresh, woundOpacity, stroke);
            if (wound && (neck != null || !mark.contains("BleedFor")) && flows(neck, seed, age)) {
                drawFlow(surface, waist, layer.apply(BLOOD_TEXTURE),
                        stroke != null && stroke.diagonal() ? PixelBlood.diagonalSlash(seed)
                                : neck != null || stroke != null ? PixelBlood.skinCells(kind, seed) : PixelBlood.cells(kind),
                        stroke == null ? surface.stamp(seed, neck != null && kind.equals("slash")) : surface.stamp(stroke),
                        seed, age, fresh, false, neck);
            }
        }
    }

    /** A tapered slit or a single puncture on the contacted face. Surface clips at the joint. */
    private static void drawIncision(Surface s,VertexConsumer vertices,CompoundTag mark,long age,
                                     float fresh,float woundOpacity,boolean pixel) {
        double[] cut={mark.getFloat("CutX"),mark.getFloat("CutY"),mark.getFloat("CutZ")};
        double du=cut[s.u], dv=cut[s.v];
        double extent=Math.min(6,Math.hypot(du,dv));
        if (!Double.isFinite(extent)) return;
        boolean stab=extent<.1;
        double sweep=Math.min(1,(age+1)/3.0);
        int steps=stab ? 0 : (int)Math.ceil(extent*(pixel ? 2 : 4));
        double wet=Math.min(1,age/12.0)*fresh;
        for (int k=0;k<=steps;k++) {
            double t=stab ? 0 : (double)k/steps;
            double along=(t-.2)*sweep;
            double u=s.point[s.u]+du*along, v=s.point[s.v]+dv*along;
            if (pixel) { u=s.texelU(u)+.5; v=s.texelV(v)+.5; }
            double taper=stab ? 1 : .42+.58*Math.sin(Math.PI*t);
            double width=(pixel ? .5 : stab ? .48 : .29)*taper;
            double rim=width+.25+.38*wet*taper;
            s.quad(vertices,u-rim,v-rim,u+rim,v+rim,.031,.24f+.35f*fresh,.012f,.014f,.78f);
            if (woundOpacity > 0) s.quad(vertices,u-width,v-width,u+width,v+width,.042,.105f,.004f,.009f,.98f*woundOpacity);
        }
    }

    private static void drawBoneScar(Surface surface, VertexConsumer vertices, CompoundTag mark, boolean pixel) {
        double u = Mth.clamp(surface.point[surface.u], surface.min[surface.u] + .28, surface.max[surface.u] - .28);
        double v = Mth.clamp(surface.point[surface.v], surface.min[surface.v] + .28, surface.max[surface.v] - .28);
        double radius = Mth.clamp(mark.getFloat("Radius"), .65f, 3.2f);
        double sign = (mark.getLong("Seed") & 1) == 0 ? 1 : -1;
        for (int step = -1; step <= 1; step++) {
            double x = u + step * .46 * radius;
            double y = v + step * sign * .30 * radius;
            if (pixel) {
                x = surface.texelU(x) + .5;
                y = surface.texelV(y) + .5;
            }
            double width = pixel ? .5 : radius * (step == 0 ? .48 : .29);
            double height = pixel ? .5 : radius * (step == 0 ? .36 : .22);
            float shade = step == 0 ? .012f : .038f;
            surface.quad(vertices, x - width, y - height, x + width, y + height, .007 + (step + 1) * .004,
                    shade, shade, shade, step == 0 ? .96f : .82f);
        }
    }

    private static float absorption(CompoundTag mark,long age) {
        long fed=Math.min(age,Math.max(0,mark.getLong("WetUntil")-mark.getLong("Born")));
        return Math.min(1,fed/100f);
    }

    /** Connected irregular saturation patches with an absorbed edge and darker wet centre. */
    private static void drawSoakedPatch(Surface surface, Function<ResourceLocation, VertexConsumer> layer,
                                        long seed, float radius, float fresh, boolean pixelStyle, boolean source) {
        double u=surface.point[surface.u],v=surface.point[surface.v];
        var random=RandomSource.create(seed);
        if(pixelStyle) {
            u = PixelBlood.texel(u, surface.min[surface.u], surface.max[surface.u]);
            v = PixelBlood.texel(v, surface.min[surface.v], surface.max[surface.v]);
            var vertices=layer.apply(WHITE_TEXTURE);
            int reach=(int)Math.ceil(radius);
            for(int x=-reach;x<=reach;x++)for(int y=-reach;y<=reach;y++) {
                double distance=(x*x+y*y)/(radius*radius);
                double edge=.78+random.nextDouble()*.35;
                if(distance>edge || !surface.hasTexel(u+x,v+y))continue;
                surface.pixel(vertices,u+x,v+y,.24f+.23f*fresh,distance<.35?.88f:.64f,true);
            }
            return;
        }
        var vertices=layer.apply(BLOOD_TEXTURE);
        for(int lobe=0;lobe<(source?5:3);lobe++) {
            double x=u+(lobe==0?0:(random.nextDouble()-.5)*radius*1.25);
            double y=v+(lobe==0?0:(random.nextDouble()-.5)*radius*1.25);
            double r=radius*(lobe==0?1.22:.62+random.nextDouble()*.22);
            surface.quad(vertices,x-r,y-r,x+r,y+r,.008+lobe*.004,
                    .24f+.25f*fresh,.008f,.015f,lobe==0?.58f:.78f);
        }
        double core=radius*.55;
        surface.quad(vertices,u-core,v-core,u+core,v+core,.035,.19f+.20f*fresh,.004f,.009f,.90f);
    }

    private static boolean wearsArmor(Entity owner, EquipmentSlot slot) {
        return BloodMarks.equipment(owner, slot).getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot;
    }

    private static void drawPixels(Surface surface, Waist waist, VertexConsumer vertices, List<PixelBlood.Cell> cells, Stamp stamp,
                                   long age, float fresh, float woundOpacity, float spacing) {
        double centerU = stamp.u, centerV = stamp.v;
        float stainRed = .44f + .17f * fresh;
        for (PixelBlood.Cell cell : cells) {
            if (cell.delay() > age) continue;
            double u = centerU + Math.round(cell.u(stamp.rotation) * spacing), v = centerV + Math.round(cell.v(stamp.rotation) * spacing);
            Surface target = pixelSurface(surface, waist, u, v);
            if (target == null) continue;
            float core = target == surface && cell.core() ? woundOpacity : 0;
            float red = Mth.lerp(core, stainRed, .26f + .10f * fresh);
            float alpha = Mth.lerp(core, .70f, .93f);
            target.pixel(vertices, u, v, red, alpha, true);
        }
    }

    private static boolean flows(HeadTrail.Neck neck, long seed, long age) {
        // A head wound gets one narrow trail even when this seed would leave an ordinary stain dry.
        return neck != null ? age >= HeadTrail.START : age >= PixelBlood.FLOW_START && PixelBlood.flowLength(seed) > 0;
    }

    private static void drawFlow(Surface surface, Waist waist, VertexConsumer vertices, List<PixelBlood.Cell> cells, Stamp stamp, long seed,
                                 long age, float fresh, boolean pixelStyle, HeadTrail.Neck neck) {
        if (!flows(neck, seed, age)) return;
        PixelBlood.Flow flow = FLOWS.get(seed);
        if (flow == null || (flow instanceof HeadTrail) != (neck != null)) {
            int length = PixelBlood.flowLength(seed);
            flow = neck == null ? new PixelBlood.Flow(length) : new HeadTrail(Math.max(3, length));
            FLOWS.put(seed, flow);
        }
        if (FLOWS.size() > MAX_FLOWS) FLOWS.remove(FLOWS.keySet().iterator().next());
        float red = (.44f + .17f * fresh) * .87f;
        if (flow instanceof HeadTrail head) {
            head.draw(surface, neck, vertices, cells, stamp, age, red, pixelStyle);
            return;
        }
        double centerU = stamp.u, centerV = stamp.v;
        if (flow.due(age)) {
            PixelBlood.Height height = waist == null ? (u, v) -> {
                double x = centerU + u, y = centerV + v;
                return surface.hasTexel(x, y) ? surface.texelWorldY(x, y) : Double.POSITIVE_INFINITY;
            } : waist.gravity(centerU, centerV);
            flow.advance(cells, stamp.rotation, age, height);
        }
        for (PixelBlood.Point point : flow.trail) {
            double u = centerU + point.u(), v = centerV + point.v();
            Surface target = pixelSurface(surface, waist, u, v);
            if (target != null) target.pixel(vertices, u, v, red, .61f, pixelStyle);
        }
    }

    private static Surface pixelSurface(Surface surface, Waist waist, double u, double v) {
        return waist != null ? waist.at(u, v) : surface.hasTexel(u, v) ? surface : null;
    }

    private static void drawDetailed(Surface surface, Waist waist, Function<ResourceLocation, VertexConsumer> layer,
                                     boolean wound, String kind, long seed, float radius, float fresh, float woundOpacity, Stroke stroke) {
        // Deterministic lobes expand existing marks without extra NBT records or packets.
        var random = RandomSource.create(seed);
        for (int patch = 0; patch < 4; patch++) {
            boolean detail = wound && patch == 3;
            if (detail && woundOpacity == 0) continue;
            ResourceLocation texture = detail ? ResourceLocation.fromNamespaceAndPath("activeragdoll", "textures/effect/wound_" + kind + ".png") : BLOOD_TEXTURE;
            var vertices = layer.apply(texture);
            float patchRadius = radius * (detail ? 1 : patch == 0 ? 1.75f : .65f);
            boolean lobe = patch == 1 || patch == 2;
            double u = surface.point[surface.u] + (lobe ? (random.nextDouble() - .5) * radius * 2.4 : 0);
            double v = surface.point[surface.v] + (lobe ? (random.nextDouble() - .35) * radius * 2.8 : 0);
            double ru = patchRadius, rv = patchRadius;
            if (kind.equals("slash")) {
                // The cut in wound_slash occupies only the middle quarter of its texture.
                double along = detail ? 12.5 : patchRadius * 1.3;
                double across = detail ? 2.5 : patchRadius * .48;
                if (stroke != null) {
                    if (detail) {
                        surface.slash(vertices, u, v, stroke, .98f * woundOpacity);
                        continue;
                    }
                    // Place small lobes along the blade instead of filling a diagonal cut's bounding box.
                    double offset = lobe ? (patch == 1 ? -1 : 1) * radius * .94 : 0;
                    u = surface.point[surface.u] + offset * stroke.du + (u - surface.point[surface.u]) * .17;
                    v = surface.point[surface.v] + offset * stroke.dv + (v - surface.point[surface.v]) * .17;
                    ru = rv = radius * (lobe ? .69 : .90);
                } else {
                    ru = surface.u == 0 ? along : across;
                    rv = surface.u == 0 ? across : along;
                }
            }
            double u0 = u - ru, v0 = v - rv, u1 = u + ru, v1 = v + rv;
            float red = detail ? 1 : .28f + .3f * fresh;
            float alpha = detail ? .98f * woundOpacity : patch == 0 ? .82f : .9f;
            double depth = patch * .006;
            surface.quad(vertices, u0, v0, u1, v1, depth, red, detail ? 1 : .008f, detail ? 1 : .015f, alpha);
            if (!detail && waist != null && waist.modelY(u1, v1) > Waist.SEAM) {
                for (int part = Skeleton.R_THIGH; part < Skeleton.PARTS; part++) {
                    Surface leg = waist.leg(part);
                    if (leg != null) leg.quad(vertices, u0, v0, u1, v1, depth, red, .008f, .015f, alpha);
                }
            }
        }
    }

    /** The torso's UV plane continued down the adjacent leg faces in model space. */
    static final class Waist {
        private static final double SEAM = Skeleton.BOX_MAX[Skeleton.BODY][1];
        private final Surface torso;
        private final LimbMesh.DecalPose pose;
        private final int severed;
        private final boolean leggings, boots;
        private final Surface[] legs = new Surface[4];

        Waist(Surface torso, PoseSource pose, int severed, boolean leggings, boolean boots) {
            this(torso, new LimbMesh.DecalPose(pose, 0), severed, leggings, boots);
        }

        Waist(Surface torso, LimbMesh.DecalPose pose, int severed, boolean leggings, boolean boots) {
            this.torso = torso;
            this.pose = pose;
            this.severed = severed;
            this.leggings = leggings;
            this.boots = boots;
        }

        double modelY(double u, double v) { return torso.u == 1 ? u : v; }

        Surface at(double u, double v) {
            if (torso.hasTexel(u, v)) return torso;
            double y = modelY(u, v);
            if (y < SEAM || y >= Skeleton.BOX_MAX[Skeleton.L_SHIN][1]) return null;
            boolean left = torso.axis == 0 ? torso.sign > 0 : u + .5 >= 0;
            int part = left ? Skeleton.L_THIGH : Skeleton.R_THIGH;
            if (y >= Skeleton.BOX_MAX[part][1]) part++;
            Surface leg = leg(part);
            return leg != null && leg.hasTexel(u + .5, v + .5) ? leg : null;
        }

        Surface leg(int part) {
            boolean left = part >= Skeleton.L_THIGH;
            if ((severed & 1 << part) != 0 || torso.axis == 0 && left != (torso.sign > 0)) return null;
            int index = part - Skeleton.R_THIGH;
            if (legs[index] == null) {
                boolean shin = part == Skeleton.R_SHIN || part == Skeleton.L_SHIN;
                double[] min = Skeleton.BOX_MIN[part].clone(), max = Skeleton.BOX_MAX[part].clone();
                // Both thighs slightly overlap the midline in the bind pose.
                if (left) min[0] = Math.max(0, min[0]);
                else max[0] = Math.min(0, max[0]);
                double pad = (shin ? boots : leggings) ? (shin ? 1.02 : .52) : .27;
                legs[index] = Surface.onFace(pose, torso.origin, torso.matrices, torso.light, part, min, max,
                        new double[3], torso.axis, torso.sign, pad, torso.opacity);
            }
            return legs[index];
        }

        PixelBlood.Height gravity(double centerU, double centerV) {
            return new PixelBlood.Height() {
                @Override public double worldY(int u, int v) {
                    double x = centerU + u, y = centerV + v;
                    Surface target = at(x, y);
                    return target == null ? Double.POSITIVE_INFINITY : target.texelWorldY(x, y);
                }

                @Override public boolean connects(PixelBlood.Point from, PixelBlood.Point to) {
                    double fromU = centerU + from.u(), fromV = centerV + from.v();
                    double toU = centerU + to.u(), toV = centerV + to.v();
                    return torso.axis == 0 || modelY(fromU, fromV) < SEAM || modelY(toU, toV) < SEAM
                            || (fromU + .5 < 0) == (toU + .5 < 0);
                }
            };
        }
    }

    record Stroke(double du, double dv, int octant) {
        boolean diagonal() { return (octant & 1) != 0; }
    }

    record Appearance(boolean skeleton, boolean piglin, boolean illager, boolean boneMode, boolean showWounds,
                      float skinOpacity) {
        boolean bone(CompoundTag mark) { return boneMode || mark.getBoolean("Bone"); }

        float opacity(CompoundTag mark, boolean armored) {
            if (bone(mark)) return showWounds ? 1f : 0f;
            return armored ? 1f : skinOpacity;
        }
    }

    record Stamp(double u, double v, long rotation) {}

    record Surface(int part, Vec3 origin, PoseStack.Pose matrices, int light, LimbMesh.Skin skin, float scale,
                           int axis, int sign, int u, int v, double[] point, double[] min, double[] max,
                           double[] position, Quaternionf rotation, Vector3f normal, float opacity) {
        static Surface at(PoseSource pose, Vec3 origin, PoseStack.Pose matrices, int light, CompoundTag mark, int part,
                          boolean skeleton, boolean piglin, boolean illager) {
            return at(pose, origin, matrices, light, mark, part, skeleton, piglin, illager, 1f);
        }

        static Surface at(PoseSource pose, Vec3 origin, PoseStack.Pose matrices, int light, CompoundTag mark, int part,
                          boolean skeleton, boolean piglin, boolean illager, float skinOpacity) {
            return at(new LimbMesh.DecalPose(pose, 0), origin, matrices, light, mark, part,
                    new Appearance(skeleton, piglin, illager, false, true, skinOpacity));
        }

        static Surface at(LimbMesh.DecalPose pose, Vec3 origin, PoseStack.Pose matrices, int light, CompoundTag mark,
                          int part, Appearance appearance) {
            boolean armored = mark.getBoolean("Armor");
            float opacity = appearance.opacity(mark, armored);
            if (opacity <= 0) return null;
            boolean skeleton = appearance.skeleton, piglin = appearance.piglin, illager = appearance.illager;
            double[] point = {mark.getDouble("X"), mark.getDouble("Y"), mark.getDouble("Z")};
            if (!Double.isFinite(point[0] + point[1] + point[2])) return null;
            double[] min = Skeleton.BOX_MIN[part], max = Skeleton.BOX_MAX[part];
            if (!armored && (illager || skeleton && part >= 2)) {
                min = min.clone();
                max = max.clone();
            }
            if (illager && !armored) {
                if (part == Skeleton.HEAD) min[1] -= 2;
                if (part == Skeleton.BODY) { min[2]--; max[2]++; }
            }
            if (skeleton && part >= 2 && !armored) {
                min[0]++;
                max[0]--;
                min[2]++;
                max[2]--;
            }
            int face = nearestFace(mark, point, min, max);
            double pad = skeleton ? 0 : part == 0 ? (piglin ? .02 : .52) : .27;
            if (illager) pad = part == Skeleton.BODY ? .52 : .02;
            if (armored) pad = BloodMarks.slot(part) == EquipmentSlot.LEGS ? .52 : 1.02;
            return onFace(pose, origin, matrices, light, part, min, max, point, Math.abs(face)-1, Integer.signum(face), pad, opacity);
        }

        static Surface cow(CowPose pose, Vec3 origin, PoseStack.Pose matrices, int light, CompoundTag mark, int part) {
            var link = CowParts.part(pose, part);
            var box = link.box();
            // BloodMarks stores model pixels with the first two axes reversed.
            double[] min = {-box.maxX*16, -box.maxY*16, box.minZ*16};
            double[] max = {-box.minX*16, -box.minY*16, box.maxZ*16};
            double[] point = {mark.getDouble("X"), mark.getDouble("Y"), mark.getDouble("Z")};
            if (!Double.isFinite(point[0]+point[1]+point[2])) return null;
            int face = nearestFace(mark, point, min, max);
            int axis = Math.abs(face)-1, sign = Integer.signum(face);
            point[axis] = (sign < 0 ? min[axis] : max[axis]) + sign * .035;
            Vec3 pos = link.origin();
            Vector3f normal = new Vector3f(axis == 0 ? -sign : 0, axis == 1 ? -sign : 0, axis == 2 ? sign : 0).rotate(link.rotation());
            return new Surface(part, origin, matrices, light, null, 1f/16, axis, sign, (axis+1)%3, (axis+2)%3,
                    point, min, max, new double[]{pos.x, pos.y, pos.z}, link.rotation(), normal, 1f);
        }

        /** Signed axis, one-based so that both X faces have a sign. */
        private static int nearestFace(CompoundTag mark, double[] point, double[] min, double[] max) {
            int axis = 0, sign = 1;
            double nearest = Double.MAX_VALUE;
            for (int a = 0; a < 3; a++) {
                for (int side = -1; side <= 1; side += 2) {
                    double distance = Math.abs(point[a] - (side < 0 ? min[a] : max[a]));
                    if (distance < nearest) {
                        nearest = distance;
                        axis = a;
                        sign = side;
                    }
                }
            }
            if(mark.contains("Face") && mark.getInt("Face")>=0 && mark.getInt("Face")<3 && Math.abs(mark.getInt("Side"))==1) {
                axis=mark.getInt("Face");sign=mark.getInt("Side");
            }
            return sign * (axis + 1);
        }

        static Surface onFace(LimbMesh.DecalPose pose, Vec3 origin, PoseStack.Pose matrices, int light, int part,
                                      double[] min, double[] max, double[] point, int axis, int sign, double pad, float opacity) {
            point[axis] = (sign < 0 ? min[axis] - pad : max[axis] + pad) + sign * .018;
            var transform = pose.part(part);
            double[] position = transform.position();
            Quaternionf rotation = transform.rotation();
            Vector3f normal = new Vector3f(axis == 0 ? -sign : 0, axis == 1 ? -sign : 0, axis == 2 ? sign : 0).rotate(rotation);
            return new Surface(part, origin, matrices, light, part < 2 ? null : pose.skin((part - 2) / 2),
                    pose.scale(part), axis, sign, (axis + 1) % 3, (axis + 2) % 3,
                    point, min, max, position, rotation, normal, opacity);
        }

        Stroke stroke(CompoundTag mark) {
            byte[] sweep = mark.getByteArray("Sweep");
            if (sweep.length != 3) return null;
            double length = Math.hypot(sweep[u], sweep[v]);
            if (length < 12) return null; // Nearly normal to this face, no reliable tangent.
            int octant = (int) Math.round(Math.atan2(sweep[v], sweep[u]) * 4 / Math.PI) & 7;
            return new Stroke(sweep[u] / length, sweep[v] / length, octant);
        }

        Stamp stamp(Stroke stroke) {
            double x = PixelBlood.texel(point[u], min[u], max[u]);
            double y = PixelBlood.texel(point[v], min[v], max[v]);
            int turn = stroke.octant / 2;
            if (!stroke.diagonal()) {
                if ((turn & 1) == 0) x = slashCenter(x, u);
                else y = slashCenter(y, v);
            } else {
                // Move along the line only. The actual contact pixel stays on the scar.
                double slope = (turn & 1) == 0 ? 1 : -1;
                double shift = Math.round(((slashCenter(x, u) - x) + slope * (slashCenter(y, v) - y)) * .5);
                if (hasTexel(x + shift, y + slope * shift)) {
                    x += shift;
                    y += slope * shift;
                }
            }
            return new Stamp(x, y, turn);
        }

        Stamp stamp(long seed, boolean slash) {
            double x = PixelBlood.texel(point[u], min[u], max[u]);
            double y = PixelBlood.texel(point[v], min[v], max[v]);
            if (!slash) return new Stamp(x, y, seed);
            // Tangent X runs along U on the front/back, along V on the top.
            // On a side face the horizontal tangent is Z (also V).
            boolean alongU = u == 0;
            if (alongU) x = slashCenter(x, u);
            else y = slashCenter(y, v);
            return new Stamp(x, y, (seed & 2L) | (alongU ? 0 : 1));
        }

        private double slashCenter(double texel, int axis) {
            // Bias edge hits inward by at most two pixels. Keep the hit texel on the line.
            int last = Mth.ceil(max[axis] - min[axis]) - 1;
            int margin = Math.min(2, last / 2);
            return Mth.clamp(texel, min[axis] + margin, min[axis] + last - margin);
        }

        boolean hasTexel(double x, double y) {
            return x >= min[u] && x < max[u] && y >= min[v] && y < max[v];
        }

        double texelWorldY(double x, double y) {
            return texelCenter(x, y)[1];
        }

        double[] texelCenter(double x, double y) {
            double[] local = point.clone();
            local[u] = Math.min(texelU(x) + .5, max[u]);
            local[v] = Math.min(texelV(y) + .5, max[v]);
            return world(local);
        }

        private double texelU(double x) { return PixelBlood.texel(x + .5, min[u], max[u]); }
        private double texelV(double y) { return PixelBlood.texel(y + .5, min[v], max[v]); }

        void pixel(VertexConsumer vertices, double x, double y, float red, float alpha, boolean pixelStyle) {
            double left = texelU(x), top = texelV(y);
            double edge = pixelStyle ? 0 : .18;
            quad(vertices, left - edge, top - edge, left + 1 + edge, top + 1 + edge,
                    pixelStyle ? 0 : .025, red, .025f, .022f, alpha);
        }

        private double[] world(double[] p) {
            if (skin != null) return skin.apply(p[0], p[1], p[2]);
            Vector3f offset = new Vector3f((float) -p[0], (float) -p[1], (float) p[2]).mul(scale).rotate(rotation);
            return new double[]{position[0] + offset.x, position[1] + offset.y, position[2] + offset.z};
        }

        void slash(VertexConsumer vertices, double x, double y, Stroke stroke, float alpha) {
            // The painted blade runs down the texture diagonal. Map its diagonal to the projected
            // stroke and clip the face before computing UVs, so cuts never stretch at a limb edge.
            double ru = 3.8 * Math.abs(stroke.du) + .9 * Math.abs(stroke.dv);
            double rv = 3.8 * Math.abs(stroke.dv) + .9 * Math.abs(stroke.du);
            quad(vertices, x - ru, y - rv, x + ru, y + rv, .018, 1, 1, 1, alpha, stroke);
        }

        void quad(VertexConsumer vertices, double u0, double v0, double u1, double v1, double depth,
                  float red, float green, float blue, float alpha) {
            quad(vertices, u0, v0, u1, v1, depth, red, green, blue, alpha, null);
        }

        private void quad(VertexConsumer vertices, double u0, double v0, double u1, double v1, double depth,
                          float red, float green, float blue, float alpha, Stroke stroke) {
            if (opacity <= 0) return;
            alpha *= opacity;
            if (u1 <= min[u] || u0 >= max[u] || v1 <= min[v] || v0 >= max[v]) return;
            double[] p = new double[3];
            p[axis] = point[axis] + sign * depth;
            for (int corner = 0; corner < 4; corner++) {
                boolean left = corner == 0 || corner == 3, top = corner < 2;
                p[u] = Mth.clamp(left ? u0 : u1, min[u], max[u]);
                p[v] = Mth.clamp(top ? v0 : v1, min[v], max[v]);
                double[] world = world(p);
                double texU = (p[u] - u0) / (u1 - u0), texV = (p[v] - v0) / (v1 - v0);
                if (stroke != null) {
                    double x = p[u] - (u0 + u1) * .5, y = p[v] - (v0 + v1) * .5;
                    double along = (x * stroke.du + y * stroke.dv) * .049;
                    double across = (y * stroke.du - x * stroke.dv) * .080;
                    texU = .5 + along - across;
                    texV = .5 + along + across;
                }
                vertices.addVertex(matrices.pose(), (float) (world[0] - origin.x), (float) (world[1] - origin.y), (float) (world[2] - origin.z))
                        .setColor(red, green, blue, alpha).setUv((float) texU, (float) texV)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(matrices, normal.x, normal.y, normal.z);
            }
        }
    }
}
