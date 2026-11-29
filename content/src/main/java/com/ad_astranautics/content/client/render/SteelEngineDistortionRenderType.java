package com.ad_astranautics.content.client.render;

import com.ad_astranautics.content.client.ContentShaderRegistry;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

public class SteelEngineDistortionRenderType extends RenderType {

    public SteelEngineDistortionRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    public static final ShaderStateShard STEEL_ENGINE_DISTORTION_SHADER = new ShaderStateShard(
            ContentShaderRegistry::getSteelEngineDistortionShader
    );

    public static final EmptyTextureStateShard HEAT_DISTORTION_TEXTURE = new EmptyTextureStateShard(
            HeatDistortionHelper::setup,
            HeatDistortionHelper::clear
    );

    public static final RenderType INSTANCE = create(
            "ad_astranautics_steel_engine_distortion",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            2048,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(STEEL_ENGINE_DISTORTION_SHADER)
                    .setTextureState(HEAT_DISTORTION_TEXTURE)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setLightmapState(NO_LIGHTMAP)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)
    );
}
