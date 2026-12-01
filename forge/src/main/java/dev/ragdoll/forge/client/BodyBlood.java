package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.body.BloodMarks;
import dev.ragdoll.forge.entity.RagdollEntity;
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
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class BodyBlood {
    private static final ResourceLocation BLOOD_TEXTURE = new ResourceLocation("activeragdoll", "textures/effect/blood.png");
    private static final ResourceLocation WHITE_TEXTURE = new ResourceLocation("minecraft", "textures/misc/white.png");
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final Map<Integer, ListTag> MARKS = new HashMap<>();
    private static final int MAX_FLOWS = 4096;
    private static final Map<Long, PixelBlood.Flow> FLOWS = new LinkedHashMap<>(64, .75f, true);

    private BodyBlood() {}

    public static void receive(int id, CompoundTag tag) {
        if (tag == null) return;
        ListTag list = tag.getList("Marks", Tag.TAG_COMPOUND).copy();
        while (list.size() > BloodMarks.MAX) list.remove(list.size() - 1);
        MARKS.put(id, list);
    }

    public static void remove(int id) { MARKS.remove(id); }
    public static void clear() { MARKS.clear(); FLOWS.clear(); }

    public static void draw(PoseSource pose, Entity entity, float delta, PoseStack matrices, MultiBufferSource buffers, int light) {
        if (entity.isInvisible()) return;
        ListTag marks = new ListTag();
        var skin = MARKS.get(entity.getId());
        if (skin != null && BloodOptions.BODY_BLOOD.get()) marks.addAll(skin);
        if (BloodOptions.ARMOR_BLOOD.get()) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                var stack = BloodMarks.equipment(entity, slot);
                if (stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot && stack.hasTag()) {
                    marks.addAll(stack.getTag().getList(BloodMarks.KEY, Tag.TAG_COMPOUND));
                }
            }
        }
        if (marks.isEmpty()) return;

        boolean skeleton = entity instanceof AbstractSkeleton || entity instanceof RagdollEntity corpse && corpse.skeletonSkin();
        boolean piglin = entity instanceof AbstractPiglin || entity instanceof RagdollEntity corpse && corpse.piglinSkin();
        boolean pixelStyle = BloodOptions.STYLE.get() == BloodOptions.Style.PIXEL;
        boolean showWounds = BloodOptions.WOUNDS.get();
        boolean fades = entity instanceof LivingEntity && entity.isAlive();
        long now = entity.level().getGameTime();
        Vec3 origin = new Vec3(Mth.lerp(delta, entity.xOld, entity.getX()), Mth.lerp(delta, entity.yOld, entity.getY()),
                Mth.lerp(delta, entity.zOld, entity.getZ()));
        PoseSource sampled = PoseSource.sized((part, ignored, p, q) -> pose.lerpPart(part, delta, p, q), pose.size());
        for (int i = 0; i < marks.size(); i++) {
            CompoundTag mark = marks.getCompound(i);
            int part = mark.getInt("Part");
            if (part < 0 || part >= Skeleton.PARTS) continue;
            String kind = mark.getString("Kind");
            boolean wound = kind.equals("gun") || kind.equals("arrow") || kind.equals("slash");
            long age = Math.max(0, now - mark.getLong("Born"));
            float woundOpacity = wound && showWounds && !mark.getBoolean("Dried")
                    ? (fades ? Mth.clamp((BloodMarks.WOUND_LIFETIME - age) / 400f, 0, 1) : 1) : 0;
            Surface surface = Surface.at(sampled, origin, matrices.last(), light, mark, part, skeleton, piglin);
            if (surface == null) continue;
            float fresh = Math.max(0, 1 - age / 1200f);
            long seed = mark.getLong("Seed");
            if (pixelStyle) {
                drawPixels(surface, buffers.getBuffer(BloodRenderLayer.layer(WHITE_TEXTURE)), kind, wound, seed, age, fresh, woundOpacity);
            } else {
                float radius = Mth.clamp(mark.getFloat("Radius"), .5f, 3f) * (1 + Math.min(1, age / 100f) * .3f);
                drawDetailed(surface, buffers, wound, kind, seed, radius, fresh, woundOpacity);
            }
        }
    }

    private static void drawPixels(Surface surface, VertexConsumer vertices, String kind, boolean wound, long seed,
                                   long age, float fresh, float woundOpacity) {
        double centerU = PixelBlood.texel(surface.point[surface.u], surface.min[surface.u], surface.max[surface.u]);
        double centerV = PixelBlood.texel(surface.point[surface.v], surface.min[surface.v], surface.max[surface.v]);
        float stainRed = .44f + .17f * fresh;
        var spread = PixelBlood.cells(kind);
        for (PixelBlood.Cell cell : spread) {
            if (cell.delay() > age) continue;
            double u = centerU + cell.u(seed), v = centerV + cell.v(seed);
            // Each cell is one skin texel. Clip at the original face edge without rescaling the pattern.
            if (!surface.hasTexel(u, v)) continue;
            float core = cell.core() ? woundOpacity : 0;
            float red = Mth.lerp(core, stainRed, .26f + .10f * fresh);
            float alpha = Mth.lerp(core, .70f, .93f);
            surface.quad(vertices, u, v, u + 1, v + 1, 0, red, .025f, .022f, alpha);
        }
        if (!wound || age < PixelBlood.FLOW_START) return;
        int length = PixelBlood.flowLength(seed);
        if (length == 0) return;
        PixelBlood.Flow flow = FLOWS.computeIfAbsent(seed, key -> new PixelBlood.Flow(length));
        if (FLOWS.size() > MAX_FLOWS) FLOWS.remove(FLOWS.keySet().iterator().next());
        if (flow.due(age)) flow.advance(spread, seed, age, (u, v) -> surface.texelWorldY(centerU + u, centerV + v));
        for (PixelBlood.Point point : flow.trail) {
            double u = centerU + point.u(), v = centerV + point.v();
            if (surface.hasTexel(u, v)) surface.quad(vertices, u, v, u + 1, v + 1, 0, stainRed * .87f, .025f, .022f, .61f);
        }
    }

    private static void drawDetailed(Surface surface, MultiBufferSource buffers, boolean wound, String kind,
                                     long seed, float radius, float fresh, float woundOpacity) {
        // Deterministic lobes expand existing marks without extra NBT records or packets.
        var random = RandomSource.create(seed);
        for (int patch = 0; patch < 4; patch++) {
            boolean detail = wound && patch == 3;
            if (detail && woundOpacity == 0) continue;
            ResourceLocation texture = detail ? new ResourceLocation("activeragdoll", "textures/effect/wound_" + kind + ".png") : BLOOD_TEXTURE;
            var vertices = buffers.getBuffer(BloodRenderLayer.layer(texture));
            float patchRadius = radius * (detail ? 1 : patch == 0 ? 1.75f : .65f);
            boolean lobe = patch == 1 || patch == 2;
            double u = surface.point[surface.u] + (lobe ? (random.nextDouble() - .5) * radius * 2.4 : 0);
            double v = surface.point[surface.v] + (lobe ? (random.nextDouble() - .35) * radius * 2.8 : 0);
            surface.quad(vertices, u - patchRadius, v - patchRadius, u + patchRadius, v + patchRadius, patch * .006,
                    detail ? 1 : .28f + .3f * fresh, detail ? 1 : .008f, detail ? 1 : .015f,
                    detail ? .98f * woundOpacity : patch == 0 ? .82f : .9f);
        }
    }

    private record Surface(Vec3 origin, PoseStack.Pose matrices, int light, LimbMesh.Skin skin, float scale,
                           int axis, int sign, int u, int v, double[] point, double[] min, double[] max,
                           double[] position, Quaternionf rotation, Vector3f normal) {
        static Surface at(PoseSource pose, Vec3 origin, PoseStack.Pose matrices, int light, CompoundTag mark, int part,
                          boolean skeleton, boolean piglin) {
            double[] point = {mark.getDouble("X"), mark.getDouble("Y"), mark.getDouble("Z")};
            if (!Double.isFinite(point[0] + point[1] + point[2])) return null;
            double[] min = Skeleton.BOX_MIN[part].clone(), max = Skeleton.BOX_MAX[part].clone();
            boolean armored = mark.getBoolean("Armor");
            if (skeleton && part >= 2 && !armored) {
                min[0]++;
                max[0]--;
                min[2]++;
                max[2]--;
            }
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
            double pad = skeleton ? 0 : part == 0 ? (piglin ? .02 : .52) : .27;
            if (armored) pad = BloodMarks.slot(part) == EquipmentSlot.LEGS ? .52 : 1.02;
            point[axis] = (sign < 0 ? min[axis] - pad : max[axis] + pad) + sign * .018;
            double[] position = new double[3];
            Quaternionf rotation = new Quaternionf();
            pose.lerpPart(part, 0, position, rotation);
            Vector3f normal = new Vector3f(axis == 0 ? -sign : 0, axis == 1 ? -sign : 0, axis == 2 ? sign : 0).rotate(rotation);
            return new Surface(origin, matrices, light, part < 2 ? null : LimbMesh.decalSkin(pose, (part - 2) / 2),
                    (float) pose.size().part(part) / 16, axis, sign, (axis + 1) % 3, (axis + 2) % 3,
                    point, min, max, position, rotation, normal);
        }

        boolean hasTexel(double x, double y) {
            return x >= min[u] && x < max[u] && y >= min[v] && y < max[v];
        }

        double texelWorldY(double x, double y) {
            if (!hasTexel(x, y)) return Double.POSITIVE_INFINITY;
            double[] local = point.clone();
            local[u] = Math.min(x + .5, max[u]);
            local[v] = Math.min(y + .5, max[v]);
            return world(local)[1];
        }

        private double[] world(double[] p) {
            if (skin != null) return skin.apply(p[0], p[1], p[2]);
            Vector3f offset = new Vector3f((float) -p[0], (float) -p[1], (float) p[2]).mul(scale).rotate(rotation);
            return new double[]{position[0] + offset.x, position[1] + offset.y, position[2] + offset.z};
        }

        void quad(VertexConsumer vertices, double u0, double v0, double u1, double v1, double depth,
                  float red, float green, float blue, float alpha) {
            double[] p = new double[3];
            p[axis] = point[axis] + sign * depth;
            for (int corner = 0; corner < 4; corner++) {
                boolean left = corner == 0 || corner == 3, top = corner < 2;
                p[u] = Mth.clamp(left ? u0 : u1, min[u], max[u]);
                p[v] = Mth.clamp(top ? v0 : v1, min[v], max[v]);
                double[] world = world(p);
                vertices.vertex(matrices.pose(), (float) (world[0] - origin.x), (float) (world[1] - origin.y), (float) (world[2] - origin.z))
                        .color(red, green, blue, alpha).uv(left ? 0 : 1, top ? 0 : 1)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(matrices.normal(), normal.x, normal.y, normal.z).endVertex();
            }
        }
    }
}
