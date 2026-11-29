package com.ad_astranautics.core.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.client.EarthSkyRenderer;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.dispatcher.VanillaSubLevelRenderDispatcher;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.level.Level;

@Mixin(value = LevelRenderer.class, priority = 1100)
public class LevelRendererMixin {

    @Shadow
    private ClientLevel level;

    @Unique
    private boolean ad_astranautics$suppressVanillaSunMoon = false;

    @Unique
    private boolean ad_astranautics$skipNextSunMoonDraw = false;

    @Unique
    private boolean ad_astranautics$renderCustomSunMoonAfterSky = false;

    // прячем плоские ванильные солнце и луну чтобы после неба нарисовать наши 3D
    @Inject(method = "renderSky", at = @At("HEAD"))
    private void ad_astranautics$beforeVanillaRenderSky(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            Camera camera,
            boolean isFoggy,
            Runnable setupFog,
            CallbackInfo ci
    ) {
        this.ad_astranautics$skipNextSunMoonDraw = false;
        this.ad_astranautics$renderCustomSunMoonAfterSky = false;
        this.ad_astranautics$suppressVanillaSunMoon = this.level != null
                && this.level.dimension().equals(Level.OVERWORLD)
                && !Config.isCustomSkyEnabled()
                && !Config.isVanillaSunMoonEnabled();
    }

    @Redirect(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderTexture(ILnet/minecraft/resources/ResourceLocation;)V"
            ),
            require = 0
    )
    private void ad_astranautics$trackVanillaSunMoonTexture(int textureId, ResourceLocation texture) {
        if (this.ad_astranautics$suppressVanillaSunMoon && texture != null && "minecraft".equals(texture.getNamespace())) {
            String path = texture.getPath();
            if ("textures/environment/sun.png".equals(path) || "textures/environment/moon_phases.png".equals(path)) {
                this.ad_astranautics$skipNextSunMoonDraw = true;
                this.ad_astranautics$renderCustomSunMoonAfterSky = true;
                return;
            }
        }
        this.ad_astranautics$skipNextSunMoonDraw = false;
        RenderSystem.setShaderTexture(textureId, texture);
    }

    @Redirect(
            method = "renderSky",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/MeshData;)V"
            ),
            require = 0
    )
    private void ad_astranautics$skipVanillaSunMoonDraw(MeshData meshData) {
        if (this.ad_astranautics$skipNextSunMoonDraw) {
            this.ad_astranautics$skipNextSunMoonDraw = false;
            if (meshData != null) {
                meshData.close();
            }
            return;
        }
        BufferUploader.drawWithShader(meshData);
    }

    @Inject(method = "renderSky", at = @At("RETURN"))
    private void ad_astranautics$afterVanillaRenderSky(
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            Camera camera,
            boolean isFoggy,
            Runnable setupFog,
            CallbackInfo ci
    ) {
        boolean drawCustom = this.ad_astranautics$renderCustomSunMoonAfterSky;
        ClientLevel currentLevel = this.level;
        this.ad_astranautics$suppressVanillaSunMoon = false;
        this.ad_astranautics$skipNextSunMoonDraw = false;
        this.ad_astranautics$renderCustomSunMoonAfterSky = false;
        if (drawCustom && currentLevel != null) {
            EarthSkyRenderer.renderCustomSunAndMoonOverVanillaSky(
                    frustumMatrix, projectionMatrix, partialTick, camera, currentLevel
            );
        }
    }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelVanillaCloudsInSpace(PoseStack pPoseStack, Matrix4f pProjectionMatrix, Matrix4f pCloudProjectionMatrix, float pPartialTick, double pCamX, double pCamY, double pCamZ, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && SpaceUtil.isSpaceLevel(mc.level)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelVanillaWeatherInSpace(LightTexture pLightTexture, float pPartialTick, double pCamX, double pCamY, double pCamZ, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && SpaceUtil.isSpaceLevel(mc.level)) {
            ci.cancel();
        }
    }

    // подменяем renderPose без partialTick чтобы рамка блока не дергалась на летящем корабле
    @Redirect(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Ldev/ryanhcode/sable/sublevel/ClientSubLevel;renderPose()Ldev/ryanhcode/sable/companion/math/Pose3dc;"
        ),
        remap = false,
        require = 0
    )
    private static Pose3dc ad_astranautics$interpolateHitOutlinePose(ClientSubLevel subLevel) {
        float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        return subLevel.renderPose(pt);
    }

    // досылаем uniform Sable сразу после apply шейдера иначе террейн при загрузке черный
    @Inject(
        method = "renderSectionLayer",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderInstance;apply()V",
            shift = At.Shift.AFTER
        ),
        require = 0
    )
    private void ad_astranautics$syncSableDynamicEffectsForTerrain(
            RenderType renderType,
            double camX, double camY, double camZ,
            Matrix4f frustumMatrix, Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            VanillaSubLevelRenderDispatcher.setupDynamicEffects(shader, false, true);
        }
    }
}
