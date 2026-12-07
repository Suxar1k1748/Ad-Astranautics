package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// в космосе пропускаем выборку биомов вокруг камеры
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {

    @WrapOperation(
            method = "setupColor",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/CubicSampler;gaussianSampleVec3(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)Lnet/minecraft/world/phys/Vec3;"
            )
    )
    private static Vec3 ad_astranautics$skipSpaceBiomeFogSampling(
            Vec3 pos,
            CubicSampler.Vec3Fetcher fetcher,
            Operation<Vec3> original
    ) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && SpaceUtil.isSpaceLevel(level)) {
            return Vec3.ZERO;
        }
        return original.call(pos, fetcher);
    }
}
