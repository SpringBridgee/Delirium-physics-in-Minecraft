package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SkinOpacityTest {
    @Test
    void opacityScalesSkinOnlyAndZeroSkipsTheMark() {
        for (boolean pixel : new boolean[]{true, false}) {
            for (String kind : List.of("slash", "arrow", "gun")) {
                var full = colors(kind, pixel, false, 1);
                var half = colors(kind, pixel, false, .5f);
                assertFalse(full.isEmpty());
                assertEquals(full.size(), half.size());
                for (int i = 0; i < full.size(); i++) assertEquals(full.get(i) * .5f, half.get(i), .00001f);
                assertTrue(colors(kind, pixel, false, 0).isEmpty());
                var armor = colors(kind, pixel, true, 1);
                assertFalse(armor.isEmpty());
                assertEquals(armor, colors(kind, pixel, true, 0));
            }
        }
    }

    private static List<Float> colors(String kind, boolean pixel, boolean armor, float opacity) {
        var colors = new ArrayList<Float>();
        var mark = new CompoundTag();
        mark.putString("Kind", kind);
        mark.putBoolean("Armor", armor);
        mark.putDouble("Y", 4.5);
        mark.putDouble("Z", -2);
        mark.putFloat("Radius", 1.3f);
        var surface = BodyBlood.Surface.at((part, delta, p, q) -> q.identity(), Vec3.ZERO, new PoseStack().last(),
                0, mark, Skeleton.BODY, false, false, false, opacity);
        VertexConsumer sink = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[]{VertexConsumer.class}, (proxy, method, args) -> {
                    if (method.getName().equals("setColor")) colors.add((Float) args[3]);
                    return method.getReturnType() == void.class ? null : proxy;
                });
        BodyBlood.drawStain(surface, null, texture -> sink, mark, 64, pixel, true, true);
        return colors;
    }
}
