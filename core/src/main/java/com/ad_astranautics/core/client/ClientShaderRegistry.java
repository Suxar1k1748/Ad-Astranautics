package com.ad_astranautics.core.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import java.io.IOException;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public class ClientShaderRegistry {

    private static ShaderInstance twinklingStarsShader;
    private static ShaderInstance proceduralPlanetShader;
    private static ShaderInstance atmosphereSkyShader;
    private static ShaderInstance sunRaysShader;
    private static ShaderInstance spaceNebulaShader;
    private static ShaderInstance spaceDustShader;
    private static ShaderInstance spaceMeteorsShader;
    private static ShaderInstance planetScanWaveShader;

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
        SpaceSkyRenderer.releaseBuffers();

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "twinkling_stars"),
                DefaultVertexFormat.POSITION_TEX_COLOR
            ),
            shader -> twinklingStarsShader = shader
        );

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "procedural_planet"),
                DefaultVertexFormat.POSITION
            ),
            shader -> proceduralPlanetShader = shader
        );

        // шейдеры двигателей регистрируются отдельно в ContentShaderRegistry
        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "atmosphere_sky"),
                DefaultVertexFormat.POSITION
            ),
            shader -> atmosphereSkyShader = shader
        );

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "sun_rays"),
                DefaultVertexFormat.POSITION
            ),
            shader -> sunRaysShader = shader
        );

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "space_nebula"),
                DefaultVertexFormat.POSITION
            ),
            shader -> spaceNebulaShader = shader
        );

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "space_dust"),
                DefaultVertexFormat.POSITION_TEX_COLOR
            ),
            shader -> spaceDustShader = shader
        );

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "space_meteors"),
                DefaultVertexFormat.POSITION_TEX_COLOR
            ),
            shader -> spaceMeteorsShader = shader
        );

        event.registerShader(
            new ShaderInstance(
                event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath("ad_astranautics", "planet_scan_wave"),
                DefaultVertexFormat.POSITION_TEX_COLOR
            ),
            shader -> planetScanWaveShader = shader
        );

    }

    public static ShaderInstance getTwinklingStarsShader() {
        return twinklingStarsShader;
    }

    public static ShaderInstance getProceduralPlanetShader() {
        return proceduralPlanetShader;
    }

    public static ShaderInstance getAtmosphereSkyShader() {
        return atmosphereSkyShader;
    }

    public static ShaderInstance getSunRaysShader() {
        return sunRaysShader;
    }

    public static ShaderInstance getSpaceNebulaShader() {
        return spaceNebulaShader;
    }

    public static ShaderInstance getSpaceDustShader() {
        return spaceDustShader;
    }

    public static ShaderInstance getSpaceMeteorsShader() {
        return spaceMeteorsShader;
    }

    public static ShaderInstance getPlanetScanWaveShader() {
        return planetScanWaveShader;
    }

}
