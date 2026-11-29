package com.ad_astranautics.content.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

import java.io.IOException;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public final class ContentShaderRegistry {

    private static ShaderInstance steelEngineFlameShader;
    private static ShaderInstance steelEngineDistortionShader;

    private ContentShaderRegistry() {}

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(
                new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath("ad_astranautics", "steel_engine_flame"),
                        DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> steelEngineFlameShader = shader);

        event.registerShader(
                new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath("ad_astranautics", "steel_engine_distortion"),
                        DefaultVertexFormat.POSITION_TEX_COLOR),
                shader -> steelEngineDistortionShader = shader);
    }

    public static ShaderInstance getSteelEngineFlameShader() {
        return steelEngineFlameShader;
    }

    public static ShaderInstance getSteelEngineDistortionShader() {
        return steelEngineDistortionShader;
    }
}
