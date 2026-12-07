package com.ad_astranautics.core.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import earth.terrarium.adastra.client.models.armor.SpaceSuitModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin {

    // ванильный рендер брони жестко берет armorCutoutNoCull (без смешивания альфы), из-за чего стекло скафандров становится непрозрачным
    @Redirect(
            method = "renderModel(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/Model;ILnet/minecraft/resources/ResourceLocation;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderType;armorCutoutNoCull(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/client/renderer/RenderType;"
            )
    )
    private RenderType ad_astranautics$preserveSpaceSuitVisorTranslucency(
            ResourceLocation texture,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int packedLight,
            Model model,
            int dyeColor,
            ResourceLocation textureArg
    ) {
        if (model instanceof SpaceSuitModel) {
            return model.renderType(texture);
        }
        return RenderType.armorCutoutNoCull(texture);
    }
}
