package com.ad_astranautics.core.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.client.EarthSkyRenderer;
import com.ad_astranautics.core.client.SpaceSkyRenderer;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

@Mixin(ClientLevel.class)
public class ClientLevelMixin {

    private static final DimensionSpecialEffects SPACE_EFFECTS = new DimensionSpecialEffects(Float.NaN, false, DimensionSpecialEffects.SkyType.NORMAL, false, false) {
        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 pFogColor, float pBrightness) {
            return pFogColor;
        }
        @Override
        public boolean isFoggyAt(int pX, int pY) {
            return false;
        }
        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f frustumMatrix, Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
            SpaceSkyRenderer.renderSky(frustumMatrix, projectionMatrix, partialTick, camera, level);
            return true;
        }
    };

    private static final DimensionSpecialEffects OVERWORLD_EFFECTS = new DimensionSpecialEffects(192.0F, true, DimensionSpecialEffects.SkyType.NORMAL, false, false) {
        @Override
        public Vec3 getBrightnessDependentFogColor(Vec3 pFogColor, float pBrightness) {
            double y = Minecraft.getInstance().cameraEntity != null ? Minecraft.getInstance().cameraEntity.getY() : 64.0;
            OrbitManager.Planet earth = OrbitManager.getPlanet("earth");
            double exitY = PlanetFrame.resolvedVisualExitY(earth);
            double visualStart = PlanetFrame.surfaceVisualStartY(earth);
            double startY = Config.isCustomSkyEnabled()
                    ? Math.max(visualStart, exitY - 2400.0)
                    : Math.max(visualStart + 700.0, exitY - 1200.0);
            if (y >= startY) {
                float factor = (float) Mth.clamp((y - startY) / Math.max(1.0, exitY - startY), 0.0, 1.0);
                Vec3 base = pFogColor.multiply((double)(pBrightness * 0.94F + 0.06F), (double)(pBrightness * 0.94F + 0.06F), (double)(pBrightness * 0.91F + 0.09F));
                return new Vec3(Mth.lerp(factor, base.x, 0.0), Mth.lerp(factor, base.y, 0.0), Mth.lerp(factor, base.z, 0.0));
            }
            return pFogColor.multiply((double)(pBrightness * 0.94F + 0.06F), (double)(pBrightness * 0.94F + 0.06F), (double)(pBrightness * 0.91F + 0.09F));
        }
        @Override
        public boolean isFoggyAt(int pX, int pY) {
            return false;
        }
        @Override
        public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f frustumMatrix, Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
            if (!Config.isCustomSkyEnabled()) {
                return false;
            }
            EarthSkyRenderer.renderSky(frustumMatrix, projectionMatrix, partialTick, camera, level);
            return true;
        }
    };

    @Inject(method = "effects", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getEffects(CallbackInfoReturnable<DimensionSpecialEffects> cir) {
        ClientLevel level = (ClientLevel) (Object) this;
        if (SpaceUtil.isSpaceLevel(level)) {
            cir.setReturnValue(SPACE_EFFECTS);
        } else if (level.dimension().equals(Level.OVERWORLD)) {
            cir.setReturnValue(OVERWORLD_EFFECTS);
        }
    }

    @Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$shortCircuitSpaceSkyColor(Vec3 pPos, float pPartialTick, CallbackInfoReturnable<Vec3> cir) {
        if (Minecraft.getInstance().cameraEntity == null) {
            return;
        }
        ClientLevel level = (ClientLevel) (Object) this;
        boolean isSpace = SpaceUtil.isSpaceLevel(level);
        boolean customSky = Config.isCustomSkyEnabled();
        String dimPath = level.dimension().location().getPath();
        boolean isMoon = "ad_astra".equals(level.dimension().location().getNamespace()) && dimPath.equals("moon");
        double y = Minecraft.getInstance().cameraEntity.getY();
        OrbitManager.Planet planet = OrbitManager.getPlanet(level.dimension().location().toString());
        double visualStart = PlanetFrame.surfaceVisualStartY(planet);
        double fadeStart = customSky ? visualStart : Math.max(visualStart, PlanetFrame.resolvedVisualEntryY(planet) - 1600.0);
        if (isSpace || (isMoon && customSky) || y >= fadeStart + 400.0) {
            cir.setReturnValue(Vec3.ZERO);
        }
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$modifySkyColor(Vec3 pPos, float pPartialTick, CallbackInfoReturnable<Vec3> cir) {
        if (Minecraft.getInstance().cameraEntity != null) {
            double y = Minecraft.getInstance().cameraEntity.getY();
            ClientLevel level = (ClientLevel) (Object) this;
            boolean customSky = Config.isCustomSkyEnabled();
            OrbitManager.Planet planet = OrbitManager.getPlanet(level.dimension().location().toString());
            double visualStart = PlanetFrame.surfaceVisualStartY(planet);
            double fadeStart = customSky ? visualStart : Math.max(visualStart, PlanetFrame.resolvedVisualEntryY(planet) - 1600.0);
            if (y >= fadeStart && y < fadeStart + 400.0 && !SpaceUtil.isSpaceLevel(level)) {
                float skyFactor = (float) Mth.clamp((y - fadeStart) / 400.0, 0.0, 1.0);
                Vec3 originalColor = cir.getReturnValue();

                double newR = Mth.lerp(skyFactor, originalColor.x, 0.0);
                double newG = Mth.lerp(skyFactor, originalColor.y, 0.0);
                double newB = Mth.lerp(skyFactor, originalColor.z, 0.0);

                cir.setReturnValue(new Vec3(newR, newG, newB));
            }
        }
    }

    @Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$skipSpaceAnimateTick(int pPosX, int pPosY, int pPosZ, CallbackInfo ci) {
        if (SpaceUtil.isSpaceLevel((ClientLevel) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "getStarBrightness", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$modifyStarBrightness(float pPartialTick, CallbackInfoReturnable<Float> cir) {
        if (Minecraft.getInstance().cameraEntity != null) {
            double y = Minecraft.getInstance().cameraEntity.getY();
            ClientLevel level = (ClientLevel) (Object) this;
            String dimPath = level.dimension().location().getPath();
            boolean isSpace = SpaceUtil.isSpaceLevel(level);
            boolean isMoon = "ad_astra".equals(level.dimension().location().getNamespace()) && dimPath.equals("moon");
            boolean customSky = Config.isCustomSkyEnabled();

            if (isMoon && customSky) {
                cir.setReturnValue(1.0F);
                return;
            }

            OrbitManager.Planet planet = OrbitManager.getPlanet(level.dimension().location().toString());
            double visualStart = PlanetFrame.surfaceVisualStartY(planet);
            double fadeStart = customSky ? visualStart : Math.max(visualStart, PlanetFrame.resolvedVisualEntryY(planet) - 1600.0);
            if (isSpace || y >= fadeStart) {
                float starFactor = isSpace ? 1.0F : (float) Mth.clamp((y - fadeStart) / 400.0, 0.0, 1.0);
                float originalBrightness = cir.getReturnValue();

                float newBrightness = Mth.lerp(starFactor, originalBrightness, 1.0F);

                cir.setReturnValue(newBrightness);
            }
        }
    }
}
