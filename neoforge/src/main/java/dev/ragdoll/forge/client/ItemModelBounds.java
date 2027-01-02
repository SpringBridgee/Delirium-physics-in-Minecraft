package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.forge.body.ItemPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import org.joml.Vector3f;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

/** Measure emitted model vertices in the canonical orientation, center without scaling, and extract tight parts. */
final class ItemModelBounds {
    private ItemModelBounds() {}
    private static final WeakHashMap<ItemEntity, Measurement> CACHE = new WeakHashMap<>();

    private record Measurement(BakedModel model, ItemStack stack, boolean left, boolean highDetail,
                               float cx, float cy, float cz, boolean valid) {}

    static void remove(ItemEntity entity) {
        CACHE.remove(entity);
    }

    static void clear() {
        CACHE.clear();
        ItemPhysics.clearProfiles();
    }

    static void align(ItemEntity entity, BakedModel model, float handScale,
                      boolean left, boolean gun, PoseStack pose, BiConsumer<PoseStack, MultiBufferSource> render) {
        var stack = entity.getItem();
        boolean highDetail = !gun || TaczMesh.highDetail(pose);
        Measurement measurement = CACHE.get(entity);
        if (measurement == null || measurement.model() != model || measurement.left() != left
                || measurement.highDetail() != highDetail
                || !ItemStack.isSameItemSameComponents(measurement.stack(), stack)) {
            Vector3f origin = gun ? pose.last().pose().getTranslation(new Vector3f()) : new Vector3f();
            measurement = measure(model, stack, handScale, left, gun, highDetail, origin, render);
            CACHE.put(entity, measurement);
        }
        if (measurement.valid()) {
            pose.translate(-measurement.cx(), -measurement.cy(), -measurement.cz());
        }
    }

    private static Measurement measure(BakedModel model, ItemStack stack, float handScale, boolean left, boolean gun,
                                       boolean highDetail, Vector3f origin, BiConsumer<PoseStack, MultiBufferSource> render) {
        var collector = new BoundsCollector(origin);
        try {
            var pose = new PoseStack();
            pose.translate(origin.x, origin.y, origin.z);
            var buffers = new IdentityHashMap<RenderType, VertexConsumer>();
            render.accept(pose, type -> buffers.computeIfAbsent(type, ignored -> collector));
        } catch (RuntimeException ignored) {
            return new Measurement(model, stack.copy(), left, highDetail, 0, 0, 0, false);
        }
        if (collector.minX > collector.maxX) {
            return new Measurement(model, stack.copy(), left, highDetail, 0, 0, 0, false);
        }
        float cx = (collector.minX + collector.maxX) * .5f;
        float cy = (collector.minY + collector.maxY) * .5f;
        float cz = (collector.minZ + collector.maxZ) * .5f;
        if (highDetail && Minecraft.getInstance().getSingleplayerServer() != null) {
            cacheLocalProfile(stack, handScale, gun, collector, cx, cy, cz);
        }
        return new Measurement(model, stack.copy(), left, highDetail, cx, cy, cz, true);
    }

    private static void cacheLocalProfile(ItemStack stack, float handScale, boolean gun,
                                               BoundsCollector collector, float cx, float cy, float cz) {
        String key = ItemPhysics.shapeKey(stack);
        // Consult the same LRU as the solver so a later measurement can refill evicted entries.
        if (ItemPhysics.hasLocalProfile(key)) return;
        float scale = Math.max(.2f, handScale);
        float sizeX = Math.max(.04f, (collector.maxX - collector.minX) / scale);
        float sizeY = Math.max(.04f, (collector.maxY - collector.minY) / scale);
        float sizeZ = Math.max(.04f, (collector.maxZ - collector.minZ) / scale);
        boolean complex = gun || stack.getItem() instanceof SwordItem || stack.getItem() instanceof TieredItem
                || stack.getItem() instanceof ShieldItem || stack.getItem() instanceof BowItem
                || stack.getItem() instanceof CrossbowItem || stack.getItem() instanceof TridentItem
                || sizeX > .45f || sizeY > .45f || sizeZ > .45f;
        if (!complex) return;

        List<ItemPhysics.Part> parts;
        if (stack.getItem() instanceof BlockItem) {
            parts = List.of(new ItemPhysics.Part(0, 0, 0, 1, 1, 1, .08f));
        } else {
            parts = extractCompoundParts(collector.samples, cx, cy, cz, scale, sizeX, sizeY, sizeZ);
        }
        ItemPhysics.registerLocalProfile(key, sizeX, sizeY, sizeZ, parts);
    }

    static List<ItemPhysics.Part> extractCompoundParts(List<float[]> samples, float cx, float cy, float cz,
                                                       float scale, float sizeX, float sizeY, float sizeZ) {
        if (samples.isEmpty()) return List.of(new ItemPhysics.Part(0, 0, 0, 1, 1, 1, .08f));
        int gx = gridBins(sizeX), gy = gridBins(sizeY), gz = gridBins(sizeZ);
        List<ItemPhysics.Part> merged = voxelizeAndMerge(samples, cx, cy, cz, scale, sizeX, sizeY, sizeZ, gx, gy, gz);
        if (merged.size() > 10) {
            merged = voxelizeAndMerge(samples, cx, cy, cz, scale, sizeX, sizeY, sizeZ,
                    Math.min(2, gx), Math.min(3, gy), Math.min(2, gz));
        }
        if (merged.isEmpty() || merged.size() > 10) {
            return List.of(new ItemPhysics.Part(0, 0, 0, 1, 1, 1, .08f));
        }
        return merged;
    }

    private static int gridBins(float extent) {
        if (extent < .12f) return 1;
        if (extent < .45f) return 2;
        if (extent < .90f) return 4;
        return 5;
    }

    private static List<ItemPhysics.Part> voxelizeAndMerge(List<float[]> samples, float cx, float cy, float cz,
                                                           float scale, float sx, float sy, float sz,
                                                           int gx, int gy, int gz) {
        boolean[][][] occ = new boolean[gx][gy][gz];
        for (float[] s : samples) {
            float nx = (s[0] - cx) / (scale * sx) + .5f;
            float ny = (s[1] - cy) / (scale * sy) + .5f;
            float nz = (s[2] - cz) / (scale * sz) + .5f;
            int ix = Mth.clamp((int) Math.floor(nx * gx), 0, gx - 1);
            int iy = Mth.clamp((int) Math.floor(ny * gy), 0, gy - 1);
            int iz = Mth.clamp((int) Math.floor(nz * gz), 0, gz - 1);
            occ[ix][iy][iz] = true;
        }
        List<ItemPhysics.Part> parts = new ArrayList<>();
        for (int x = 0; x < gx; x++) {
            for (int y = 0; y < gy; y++) {
                for (int z = 0; z < gz; z++) {
                    if (!occ[x][y][z]) continue;
                    int xEnd = x + 1;
                    while (xEnd < gx && occ[xEnd][y][z]) xEnd++;
                    int yEnd = y + 1;
                    outerY:
                    while (yEnd < gy) {
                        for (int ix = x; ix < xEnd; ix++) if (!occ[ix][yEnd][z]) break outerY;
                        yEnd++;
                    }
                    int zEnd = z + 1;
                    outerZ:
                    while (zEnd < gz) {
                        for (int ix = x; ix < xEnd; ix++) {
                            for (int iy = y; iy < yEnd; iy++) if (!occ[ix][iy][zEnd]) break outerZ;
                        }
                        zEnd++;
                    }
                    for (int ix = x; ix < xEnd; ix++) {
                        for (int iy = y; iy < yEnd; iy++) {
                            for (int iz = z; iz < zEnd; iz++) occ[ix][iy][iz] = false;
                        }
                    }
                    float w = (xEnd - x) / (float) gx;
                    float l = (yEnd - y) / (float) gy;
                    float d = (zEnd - z) / (float) gz;
                    float px = (x + xEnd) / (2f * gx) - .5f;
                    float py = (y + yEnd) / (2f * gy) - .5f;
                    float pz = (z + zEnd) / (2f * gz) - .5f;
                    parts.add(new ItemPhysics.Part(px, py, pz, w, l, d, .08f));
                }
            }
        }
        return parts;
    }

    static void withTaczMesh(Runnable draw) {
        if (TaczMesh.DISPLAY == null) {
            draw.run();
            return;
        }
        try {
            TaczMesh.DISPLAY.invoke(null, draw);
        } catch (IllegalAccessException e) {
            draw.run();
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException failure) throw failure;
            if (e.getCause() instanceof Error failure) throw failure;
            throw new IllegalStateException(e.getCause());
        }
    }

    private static final class TaczMesh {
        private static final Method DISPLAY = method("com.tacz.guns.client.renderer.item.DisplayItemRenderContext",
                "render", Runnable.class);
        private static final Method HIGH_DETAIL = method("com.tacz.guns.util.RenderDistance",
                "inRenderHighPolyModelDistance", PoseStack.class);

        private static Method method(String owner, String name, Class<?> parameter) {
            try {
                return Class.forName(owner).getMethod(name, parameter);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        private static boolean highDetail(PoseStack pose) {
            if (HIGH_DETAIL == null) return true;
            try {
                return (boolean) HIGH_DETAIL.invoke(null, pose);
            } catch (ReflectiveOperationException ignored) {
                return true;
            }
        }
    }

    private static final class BoundsCollector implements VertexConsumer {
        private final Vector3f origin;
        private final List<float[]> samples = new ArrayList<>(128);
        private final float[][] quad = new float[4][3];
        private int quadCount;
        float minX = Float.POSITIVE_INFINITY, minY = minX, minZ = minX;
        float maxX = Float.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;

        BoundsCollector(Vector3f origin) {
            this.origin = origin;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return this;
            float vx = x - origin.x;
            float vy = y - origin.y;
            float vz = z - origin.z;
            minX = Math.min(minX, vx);
            minY = Math.min(minY, vy);
            minZ = Math.min(minZ, vz);
            maxX = Math.max(maxX, vx);
            maxY = Math.max(maxY, vy);
            maxZ = Math.max(maxZ, vz);
            if (samples.size() < 4096) {
                float[] pt = {vx, vy, vz};
                samples.add(pt);
                quad[quadCount++] = pt;
                if (quadCount == 4) {
                    // Add edge and diagonal midpoints so long thin spans occupy intermediate voxel cells.
                    samples.add(mid(quad[0], quad[1]));
                    samples.add(mid(quad[1], quad[2]));
                    samples.add(mid(quad[2], quad[3]));
                    samples.add(mid(quad[3], quad[0]));
                    samples.add(mid(quad[0], quad[2]));
                    quadCount = 0;
                }
            }
            return this;
        }

        private static float[] mid(float[] a, float[] b) {
            return new float[]{(a[0] + b[0]) * .5f, (a[1] + b[1]) * .5f, (a[2] + b[2]) * .5f};
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
