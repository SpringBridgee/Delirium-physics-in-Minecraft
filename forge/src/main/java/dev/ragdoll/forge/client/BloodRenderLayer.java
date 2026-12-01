package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;

import java.util.function.Function;

final class BloodRenderLayer extends RenderStateShard {
    private static final Function<ResourceLocation, RenderType> LAYERS = Util.memoize(texture ->
            RenderType.create("activeragdoll_blood", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                    256, false, true, RenderType.CompositeState.builder()
                            .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                            .setTextureState(new TextureStateShard(texture, false, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .setWriteMaskState(COLOR_WRITE)
                            .createCompositeState(false)));

    private BloodRenderLayer() {
        super("activeragdoll_blood", () -> {}, () -> {});
    }

    /** Test against the model depth, but let multiple stains on the same skin texel blend. */
    static RenderType layer(ResourceLocation texture) {
        return LAYERS.apply(texture);
    }
}
