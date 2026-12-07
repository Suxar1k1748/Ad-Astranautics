package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(DebugScreenOverlay.class)
public abstract class DebugScreenOverlayMixin {

    @Inject(method = "getGameInformation", at = @At("RETURN"))
    private void ad_astranautics$addSpaceInfo(CallbackInfoReturnable<List<String>> cir) {
        List<String> list = cir.getReturnValue();
        if (list == null || list.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && SpaceUtil.isSpaceLevel(mc.level)) {
            list.remove("Waiting for chunk...");
        }
    }
}
