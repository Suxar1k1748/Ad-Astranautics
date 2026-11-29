package com.ad_astranautics.core.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.util.SpaceUtil;

@Mixin(ReceivingLevelScreen.class)
public class ReceivingLevelScreenMixin {

    @Inject(method = "tick", at = @At("HEAD"))
    private void ad_astranautics$onTick(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && SpaceUtil.isSpaceLevel(mc.level)) {
            mc.setScreen(null);
        }
    }
}
