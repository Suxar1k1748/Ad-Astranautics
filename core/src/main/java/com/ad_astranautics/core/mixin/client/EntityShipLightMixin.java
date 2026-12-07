package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.light.PlotDynamicLightManager;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EntityRenderer.class, priority = 1100)
public abstract class EntityShipLightMixin<T extends Entity> {

    @Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$applySpaceAndDynamicBlockLight(
            T entity,
            float partialTicks,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (entity == null || !(entity.level() instanceof ClientLevel clientLevel)) {
            return;
        }
        int packed = cir.getReturnValueI();
        int existingBlock = LightTexture.block(packed);
        int existingSky = LightTexture.sky(packed);
        boolean isSpace = SpaceUtil.isSpaceOrOrbitLevel(clientLevel);
        int targetSky = isSpace ? 15 : existingSky;
        if (existingBlock >= 15 && targetSky == existingSky) {
            return;
        }
        int bestBlock = existingBlock;

        if (bestBlock < 15) {
            Vec3 worldProbe = entity.getLightProbePosition(partialTicks);
            bestBlock = Math.max(bestBlock, PlotDynamicLightManager.getDynamicBlockLight(clientLevel, worldProbe));
        }

        if (bestBlock > existingBlock || targetSky != existingSky) {
            cir.setReturnValue(LightTexture.pack(Math.min(15, bestBlock), targetSky));
        }
    }
}
