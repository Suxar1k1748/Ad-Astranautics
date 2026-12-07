package com.ad_astranautics.core.client.scanner;

import com.ad_astranautics.core.client.ClientShaderRegistry;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

public final class PlanetScanWaveRenderType extends RenderType {

    private PlanetScanWaveRenderType(
            String name,
            VertexFormat format,
            VertexFormat.Mode mode,
            int bufferSize,
            boolean affectsCrumbling,
            boolean sortOnUpload,
            Runnable setupState,
            Runnable clearState
    ) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    private static final ShaderStateShard SCAN_WAVE_SHADER = new ShaderStateShard(
            ClientShaderRegistry::getPlanetScanWaveShader
    );

    private static final EmptyTextureStateShard SCAN_DISTORTION_TEXTURE = new EmptyTextureStateShard(
            ScanDistortionHelper::setup,
            ScanDistortionHelper::clear
    );

    public static final RenderType INSTANCE = create(
            "ad_astranautics_planet_scan_wave",
            DefaultVertexFormat.POSITION_TEX_COLOR,
            VertexFormat.Mode.QUADS,
            4096,
            false,
            false,
            RenderType.CompositeState.builder()
                    .setShaderState(SCAN_WAVE_SHADER)
                    .setTextureState(SCAN_DISTORTION_TEXTURE)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setCullState(NO_CULL)
                    .setLightmapState(NO_LIGHTMAP)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)
    );
}
