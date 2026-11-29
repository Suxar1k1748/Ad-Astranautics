package com.ad_astranautics.fixes.mixin.adastra;

import com.ad_astranautics.core.client.SpaceSkyRenderer;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexSorting;
import earth.terrarium.adastra.client.dimension.ModSkyRenderer;
import earth.terrarium.adastra.client.dimension.PlanetRenderer;
import earth.terrarium.adastra.client.dimension.SkyRenderable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import org.lwjgl.opengl.GL11;

@Mixin(value = ModSkyRenderer.class, remap = false)
public abstract class ModSkyRendererMixin {

    @Shadow(remap = false)
    @Final
    private PlanetRenderer renderer;

    @Unique
    private float ad_astranautics$local2DFade = 1.0f;

    @Unique
    private boolean ad_astranautics$isMoonHost = false;

    @Unique
    private Matrix4f ad_astranautics$savedSystemProj;

    @Unique
    private ClientLevel ad_astranautics$renderLevel;

    @Unique
    private float ad_astranautics$renderPartialTick;

    @Unique
    private Matrix4f ad_astranautics$renderFrustum;

    @Unique
    private Matrix4f ad_astranautics$renderProj;

    @Unique
    private boolean ad_astranautics$renderedStarsOrPastFog = false;

    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private Matrix4f ad_astranautics$useUnbobbedSkyProjection(Matrix4f projectionMatrix) {
        return SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(projectionMatrix);
    }

    @Inject(method = "render", at = @At("HEAD"), remap = false)
    private void ad_astranautics$computeLocalFade(
            ClientLevel level,
            float partialTick,
            PoseStack poseStack,
            Camera camera,
            Matrix4f projectionMatrix,
            Matrix4f frustrumMatrix,
            boolean isFoggy,
            Runnable setupFog,
            CallbackInfo ci
    ) {
        this.ad_astranautics$savedSystemProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        RenderSystem.setProjectionMatrix(SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(projectionMatrix), VertexSorting.DISTANCE_TO_ORIGIN);

        this.ad_astranautics$renderLevel = level;
        this.ad_astranautics$renderPartialTick = partialTick;
        this.ad_astranautics$renderFrustum = frustrumMatrix;
        this.ad_astranautics$renderProj = projectionMatrix;
        this.ad_astranautics$renderedStarsOrPastFog = false;

        OrbitManager.Planet host = OrbitManager.getPlanet(level.dimension().location().toString());
        if (host == null || host.isStar) {
            ad_astranautics$isMoonHost = false;
            ad_astranautics$local2DFade = 1.0f;
            return;
        }
        ad_astranautics$isMoonHost = "moon".equals(host.name);
        if (!Config.isCustomSkyEnabled()) {
            ad_astranautics$local2DFade = 1.0f;
            return;
        }
        double altDist = PlanetFrame.surfaceVisualAltitudeOffset(host, camera.getPosition().y);
        float t = Mth.clamp((float) ((altDist - 85.0) / 40.0), 0.0f, 1.0f);
        float s = t * t * (3.0f - 2.0f * t);
        ad_astranautics$local2DFade = 1.0f - s;
    }

    @Inject(method = "render", at = @At("RETURN"), remap = false)
    private void ad_astranautics$resetLocalFade(CallbackInfo ci) {
        if (this.ad_astranautics$renderedStarsOrPastFog && this.ad_astranautics$isMoonHost
                && Config.isCustomSkyEnabled() && Config.isVanillaSunMoonEnabled()
                && this.ad_astranautics$renderLevel != null && this.ad_astranautics$renderFrustum != null) {
            Matrix4f proj = this.ad_astranautics$renderProj != null
                    ? SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(this.ad_astranautics$renderProj)
                    : RenderSystem.getProjectionMatrix();
            SpaceSkyRenderer.renderVanillaSunAndMoon(
                    this.ad_astranautics$renderFrustum,
                    proj,
                    this.ad_astranautics$renderLevel,
                    this.ad_astranautics$renderPartialTick,
                    1.0f,
                    false
            );
        }
        this.ad_astranautics$renderLevel = null;
        this.ad_astranautics$renderFrustum = null;
        this.ad_astranautics$renderProj = null;
        this.ad_astranautics$renderedStarsOrPastFog = false;

        if (this.ad_astranautics$savedSystemProj != null) {
            RenderSystem.setProjectionMatrix(this.ad_astranautics$savedSystemProj, VertexSorting.DISTANCE_TO_ORIGIN);
            this.ad_astranautics$savedSystemProj = null;
        }
        ad_astranautics$local2DFade = 1.0f;
        ad_astranautics$isMoonHost = false;
        SpaceSkyRenderer.forceClearDepthBuffer();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        GL11.glCullFace(GL11.GL_BACK);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }

    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$renderSyncedRealStars(
            ClientLevel level,
            float partialTick,
            PoseStack poseStack,
            Matrix4f projectionMatrix,
            Runnable setupFog,
            CallbackInfo ci
    ) {
        this.ad_astranautics$renderedStarsOrPastFog = true;
        if (!Config.isCustomSkyEnabled()) return;

        OrbitManager.Planet host = OrbitManager.getPlanet(level.dimension().location().toString());
        if (host == null || host.isStar) return;

        float rain = level.getRainLevel(partialTick);
        float baseStar = this.renderer.starBrightness().orElseGet(() -> level.getStarBrightness(partialTick));
        double camY = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y;
        double entryY = PlanetFrame.resolvedVisualEntryY(host);
        float highAltT = (float) Mth.clamp(
                (camY - PlanetFrame.SURFACE_VISUAL_START_Y) / Math.max(100.0, entryY - PlanetFrame.SURFACE_VISUAL_START_Y),
                0.0, 1.0
        );
        float starAlpha = "moon".equals(host.name)
                ? 1.0f
                : Math.max(baseStar * (this.renderer.renderInRain() ? 1.0f : 1.0f - rain), highAltT);

        if ((Config.isStarsEnabled() || Config.isSpaceNebulaEnabled()) && starAlpha > 0.002f) {
            PlanetFrame.FaceState hostState = PlanetFrame.getClientState(host);
            PlanetFrame.CubeFace activeFace = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;
            Quaterniond frameInvD = PlanetFrame.renderFrameRotation(host, activeFace).invert(new Quaterniond());
            Quaternionf frameInvF = new Quaternionf((float) frameInvD.x, (float) frameInvD.y, (float) frameInvD.z, (float) frameInvD.w);
            Matrix4f starModelView = new Matrix4f(poseStack.last().pose()).rotate(frameInvF);

            FogRenderer.setupNoFog();
            double continuousTicks = (double) (level.getGameTime() % 240000L) + partialTick;
            SpaceSkyRenderer.renderRealStarField(starModelView, projectionMatrix, starAlpha, continuousTicks, false);
        }

        setupFog.run();
        ci.cancel();
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Learth/terrarium/adastra/client/dimension/ModSkyRenderer;renderStars(Lnet/minecraft/client/multiplayer/ClientLevel;FLcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;Ljava/lang/Runnable;)V",
                    shift = At.Shift.AFTER
            ),
            remap = false
    )
    private void ad_astranautics$renderLiveSpacePlanetsAfterStars(
            ClientLevel level,
            float partialTick,
            PoseStack poseStack,
            Camera camera,
            Matrix4f projectionMatrix,
            Matrix4f frustrumMatrix,
            boolean isFoggy,
            Runnable setupFog,
            CallbackInfo ci
    ) {
        if (!Config.isCustomSkyEnabled()) return;
        OrbitManager.Planet host = OrbitManager.getPlanet(level.dimension().location().toString());
        if (host == null || host.isStar) return;

        PlanetFrame.FaceState hostState = PlanetFrame.getClientState(host);
        double camY = camera.getPosition().y;
        double altDist = PlanetFrame.surfaceVisualAltitudeOffset(host, camY);
        float altFadeT = Mth.clamp((float) ((altDist - 45.0) / Math.max(1.0, PlanetFrame.ENTRY_ALTITUDE_OFFSET - 45.0)), 0.0f, 1.0f);
        float altFade = altFadeT * altFadeT * (3.0f - 2.0f * altFadeT);

        float timeOfDay = level.getTimeOfDay(partialTick);
        float dayCos = (float) Math.cos(timeOfDay * 2.0 * Math.PI);
        float dayStrength = Mth.clamp(dayCos * 1.4f + 0.25f, 0.0f, 1.0f);

        float atmosWeight = switch (host.name) {
            case "moon", "mercury" -> 0.0f;
            case "mars" -> 0.70f;
            case "glacio" -> 0.85f;
            case "venus" -> 0.95f;
            default -> 0.50f;
        };
        float worldVeil = Mth.clamp(atmosWeight * dayStrength * (1.0f - altFade), 0.0f, 1.0f);

        Vec3 skyColor = level.getSkyColor(camera.getPosition(), partialTick);
        float skyScale = 1.0f - altFade;
        float bgR = (float) Mth.clamp(skyColor.x * skyScale, 0.0, 1.0);
        float bgG = (float) Mth.clamp(skyColor.y * skyScale, 0.0, 1.0);
        float bgB = (float) Mth.clamp(skyColor.z * skyScale, 0.0, 1.0);

        SpaceSkyRenderer.renderPlanetInDimensionSky(
                host,
                hostState,
                camera,
                frustrumMatrix,
                projectionMatrix,
                worldVeil,
                (dx, dy, dz, out) -> out.set(bgR, bgG, bgB),
                level,
                partialTick
        );

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
        );
        RenderSystem.depthMask(false);
    }

    @Redirect(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Learth/terrarium/adastra/client/dimension/ModSkyRenderer;renderSky(Lcom/mojang/blaze3d/vertex/Tesselator;Lnet/minecraft/client/multiplayer/ClientLevel;FLcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;)V"
            ),
            remap = false
    )
    private void ad_astranautics$redirectMoonSkyDome(
            ModSkyRenderer instance,
            Tesselator tesselator,
            ClientLevel level,
            float partialTick,
            PoseStack poseStack,
            Matrix4f projectionMatrix
    ) {
        if (ad_astranautics$isMoonHost && Config.isCustomSkyEnabled()) {
            RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
            return;
        }
        instance.renderSky(tesselator, level, partialTick, poseStack, projectionMatrix);
    }

    @Redirect(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Learth/terrarium/adastra/client/dimension/PlanetRenderer;skyRenderables()Ljava/util/List;"
            ),
            remap = false
    )
    private List<SkyRenderable> ad_astranautics$filterReplacedPlanetSprites(PlanetRenderer rendererInstance) {
        boolean customSky = Config.isCustomSkyEnabled();
        if (!customSky) {
            return rendererInstance.skyRenderables();
        }
        if (ad_astranautics$isMoonHost) {
            return List.of();
        }
        List<SkyRenderable> original = rendererInstance.skyRenderables();
        if (original == null || original.isEmpty()) return List.of();
        List<SkyRenderable> filtered = new ArrayList<>(original.size());
        for (SkyRenderable r : original) {
            if (r == null || isReplacedPlanetSprite(r.texture())) continue;
            filtered.add(r);
        }
        return filtered;
    }

    @Inject(method = "renderSkyRenderable", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$fadeLocalSkyRenderable(
            Tesselator tesselator,
            PoseStack poseStack,
            Vec3 localRotation,
            Vec3 globalRotation,
            float scale,
            ResourceLocation texture,
            boolean blend,
            CallbackInfo ci
    ) {
        if (Config.isVanillaSunMoonEnabled() && isCustomSunSprite(texture)) {
            return;
        }
        float fade = ad_astranautics$local2DFade;
        if (fade <= 0.01f) {
            ci.cancel();
            return;
        }
        if (fade < 0.995f) {
            RenderSystem.enableBlend();
            float[] cur = RenderSystem.getShaderColor();
            RenderSystem.setShaderColor(cur[0], cur[1], cur[2], cur[3] * fade);
        }
    }

    @Inject(method = "renderSkyRenderable", at = @At("RETURN"), remap = false)
    private void ad_astranautics$restoreAfterSkyRenderable(CallbackInfo ci) {
        if (ad_astranautics$local2DFade < 0.995f) {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    @Unique
    private static boolean isReplacedPlanetSprite(ResourceLocation texture) {
        if (texture == null) return false;
        String path = texture.getPath();
        return path.endsWith("earth.png")
                || path.endsWith("venus.png")
                || path.endsWith("mercury.png")
                || path.endsWith("mars.png")
                || path.endsWith("moon.png")
                || path.endsWith("glacio.png");
    }

    @Unique
    private static boolean isCustomSunSprite(ResourceLocation texture) {
        if (texture == null) return false;
        String path = texture.getPath();
        return path.endsWith("sun.png")
                || path.endsWith("red_sun.png")
                || path.endsWith("blue_sun.png");
    }
}
