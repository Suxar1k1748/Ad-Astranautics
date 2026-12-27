package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EntityRenderer.class, priority = 1100)
public abstract class EntityShipLightMixin<T extends Entity> {

    @Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$applySpaceSkyLight(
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
        if (SpaceUtil.isSpaceOrOrbitLevel(clientLevel) && existingSky != 15) {
            cir.setReturnValue(LightTexture.pack(existingBlock, 15));
        }
    }
}
