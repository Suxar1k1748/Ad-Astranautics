package com.ad_astranautics.content.client.render;

import com.ad_astranautics.content.client.ContentShaderRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

public class SteelEngineFlameRenderType extends RenderType {
    public SteelEngineFlameRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    public static final ShaderStateShard STEEL_ENGINE_FLAME_SHADER = new ShaderStateShard(
            ContentShaderRegistry::getSteelEngineFlameShader
    );

    public static final RenderType INSTANCE = create(
            "ad_astranautics_steel_engine_flame",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            2048,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(STEEL_ENGINE_FLAME_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setLightmapState(NO_LIGHTMAP)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)
    );

    public static final ShaderStateShard PONDER_FLAME_SHADER = new ShaderStateShard(
            ContentShaderRegistry::getSteelEngineFlameShader
    ) {
        @Override
        public void setupRenderState() {
            long nowMs = System.currentTimeMillis();
            RenderSystem.setShaderGameTime(nowMs / 50L, (nowMs % 50L) / 50.0f);
            super.setupRenderState();
        }
    };

    public static final RenderType PONDER_INSTANCE = create(
            "ad_astranautics_steel_engine_flame_ponder",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            2048,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(PONDER_FLAME_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setLightmapState(NO_LIGHTMAP)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)
    );
}
