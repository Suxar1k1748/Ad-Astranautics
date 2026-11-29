package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.orbit.PlanetFrame;
import earth.terrarium.adastra.api.systems.PlanetData;
import earth.terrarium.adastra.client.utils.ClientData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientData.class, remap = false)
public abstract class ClientDataMixin {

    @Unique private static ResourceLocation ad_astranautics$lastDim;
    @Unique private static int ad_astranautics$lastLevelIdentity;
    @Unique private static long ad_astranautics$muteUntilMs;

    @Inject(method = "updateLocalData", at = @At("HEAD"), remap = false)
    private static void ad_astranautics$trackDimensionTransition(PlanetData data, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        ResourceLocation dim = mc.level.dimension().location();
        int levelIdentity = System.identityHashCode(mc.level);
        if (!dim.equals(ad_astranautics$lastDim) || levelIdentity != ad_astranautics$lastLevelIdentity) {
            ad_astranautics$lastDim = dim;
            ad_astranautics$lastLevelIdentity = levelIdentity;
            ad_astranautics$muteUntilMs = System.currentTimeMillis() + 4000L;
        }
    }

    @Redirect(
            method = "updateLocalData",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/sounds/SoundManager;play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V"
            ),
            remap = false
    )
    private static void ad_astranautics$suppressTeleportOxygenSound(SoundManager soundManager, SoundInstance sound) {
        if (System.currentTimeMillis() < ad_astranautics$muteUntilMs || PlanetFrame.isClientTeleportSoundMuted()) {
            return;
        }
        soundManager.play(sound);
    }
}
