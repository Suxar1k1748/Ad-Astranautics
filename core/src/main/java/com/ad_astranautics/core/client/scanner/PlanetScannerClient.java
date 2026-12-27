package com.ad_astranautics.core.client.scanner;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.client.EarthSkyRenderer;
import com.ad_astranautics.core.client.SpaceSkyRenderer;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.util.SpaceUtil;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import earth.terrarium.adastra.common.items.armor.SpaceSuitItem;
import earth.terrarium.adastra.common.tags.ModItemTags;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class PlanetScannerClient {

    private static final float WAVE_DURATION_SEC = 2.40f;
    private static final float VIBRATION_DURATION_SEC = 0.55f;
    private static final float REVEAL_START_SEC = 0.40f;
    private static final float REVEAL_STEP_SEC = 0.27f;
    private static final float REVEAL_POP_SEC = 0.26f;
    private static final float HOVER_RADIUS_PX = 44.0f;

    public static final KeyMapping KEY_SCAN = new KeyMapping(
            "key.ad_astranautics.planet_scanner",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.ad_astranautics"
    );

    public static Component getScanKeyDisplayName() {
        return KEY_SCAN.getTranslatedKeyMessage().copy();
    }

    private static final class RevealEntry {
        final PlanetCatalog.Entry planet;
        final float revealAtSec;
        boolean pingPlayed;

        RevealEntry(PlanetCatalog.Entry planet, float revealAtSec) {
            this.planet = planet;
            this.revealAtSec = revealAtSec;
        }
    }

    private record ProjectedPlanet(
            PlanetCatalog.Entry planet,
            float ndcX,
            float ndcY,
            boolean inFront,
            double distanceMeters,
            float revealProgress
    ) {}

    private static boolean active = false;
    private static ResourceKey<Level> activeDimension = null;
    private static float elapsedSec = 0.0f;
    private static long lastFrameNanos = 0L;
    private static final List<RevealEntry> revealOrder = new ArrayList<>();
    private static volatile List<ProjectedPlanet> projectedPlanets = List.of();
    private static String hoveredPlanetId = null;
    private static final Map<String, Float> hoverMixMap = new HashMap<>();

    private PlanetScannerClient() {}

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_SCAN);
    }

    public static void reset() {
        active = false;
        activeDimension = null;
        elapsedSec = 0.0f;
        lastFrameNanos = 0L;
        revealOrder.clear();
        projectedPlanets = List.of();
        hoveredPlanetId = null;
        hoverMixMap.clear();
        ScanDistortionHelper.release();
    }

    public static boolean hasFullSpaceSuit(LocalPlayer player) {
        if (player == null) {
            return false;
        }
        return SpaceSuitItem.hasFullSet(player) || SpaceSuitItem.hasFullSet(player, ModItemTags.SPACE_RESISTANT_ARMOR);
    }

    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        ScanDistortionHelper.onNewFrame();
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        if (lastFrameNanos == 0L || mc.isPaused() || mc.level == null) {
            lastFrameNanos = now;
            return;
        }
        float dt = (float) Math.max(0.0, Math.min(0.05, (now - lastFrameNanos) * 1.0e-9));
        lastFrameNanos = now;
        elapsedSec += dt;

        if (!mc.isPaused()) {
            stepHoverAnimations(dt);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            if (active) {
                reset();
            }
            return;
        }

        while (KEY_SCAN.consumeClick()) {
            if (mc.screen != null || !hasFullSpaceSuit(player)) {
                continue;
            }
            if (active) {
                if (elapsedSec > 0.65f) {
                    deactivate(mc);
                }
            } else {
                activate(mc, level, player);
            }
        }

        if (!active) {
            return;
        }
        if (!level.dimension().equals(activeDimension) || !hasFullSpaceSuit(player)) {
            deactivateSilent();
            return;
        }
        if (mc.isPaused()) {
            return;
        }

        for (int i = 0; i < revealOrder.size(); i++) {
            RevealEntry entry = revealOrder.get(i);
            if (!entry.pingPlayed && elapsedSec >= entry.revealAtSec) {
                entry.pingPlayed = true;
                playMarkerRevealSound(mc.getSoundManager(), i);
            }
        }
    }

    private static void activate(Minecraft mc, ClientLevel level, LocalPlayer player) {
        List<RevealEntry> sorted = buildSortedRevealList(level, player);
        if (sorted.isEmpty()) {
            return;
        }
        active = true;
        activeDimension = level.dimension();
        elapsedSec = 0.0f;
        lastFrameNanos = System.nanoTime();
        revealOrder.clear();
        revealOrder.addAll(sorted);
        projectedPlanets = List.of();
        hoveredPlanetId = null;
        hoverMixMap.clear();

        playActivationSounds(mc.getSoundManager());
    }

    private static void deactivate(Minecraft mc) {
        deactivateSilent();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.COMPARATOR_CLICK, 1.15f, 0.07f));
    }

    private static void deactivateSilent() {
        active = false;
        activeDimension = null;
        elapsedSec = 0.0f;
        lastFrameNanos = 0L;
        revealOrder.clear();
        projectedPlanets = List.of();
        hoveredPlanetId = null;
        hoverMixMap.clear();
    }

    private static List<RevealEntry> buildSortedRevealList(ClientLevel level, LocalPlayer player) {
        boolean inSpace = SpaceUtil.isSpaceLevel(level);
        OrbitManager.Planet hostPlanet = inSpace
                ? null
                : OrbitManager.getPlanet(level.dimension().location().toString());
        if (!inSpace && hostPlanet == null) {
            return List.of();
        }

        Vec3 eye = player.getEyePosition();
        double camX = eye.x;
        double camY = eye.y;
        double camZ = eye.z;
        if (hostPlanet != null) {
            PlanetFrame.FaceState hostState = PlanetFrame.getClientState(hostPlanet);
            Vector3d virtualCam = PlanetFrame.renderVirtualSpaceCameraPos(hostPlanet, hostState, camX, camY, camZ);
            camX = virtualCam.x;
            camY = virtualCam.y;
            camZ = virtualCam.z;
        }

        record TempDist(PlanetCatalog.Entry entry, double dist) {}
        List<TempDist> candidates = new ArrayList<>();
        for (PlanetCatalog.Entry entry : PlanetCatalog.PLANETS) {
            if (hostPlanet != null && hostPlanet.name.equals(entry.id())) {
                continue;
            }
            OrbitManager.Planet orbitPlanet = OrbitManager.getPlanet(entry.id());
            if (orbitPlanet == null) {
                continue;
            }
            double dx = OrbitManager.getRenderPlanetX(orbitPlanet.name) - camX;
            double dy = OrbitManager.getPlanetSurfaceY(orbitPlanet.name) - camY;
            double dz = OrbitManager.getRenderPlanetZ(orbitPlanet.name) - camZ;
            double surfaceDist = Math.max(0.0, Math.sqrt(dx * dx + dy * dy + dz * dz) - orbitPlanet.collisionRadius);
            candidates.add(new TempDist(entry, surfaceDist));
        }

        candidates.sort(Comparator.comparingDouble(TempDist::dist));
        List<RevealEntry> result = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            result.add(new RevealEntry(candidates.get(i).entry(), REVEAL_START_SEC + i * REVEAL_STEP_SEC));
        }
        return result;
    }

    private static void playActivationSounds(SoundManager soundManager) {
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.BEACON_ACTIVATE, 1.40f, 0.11f));
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.CONDUIT_ACTIVATE, 1.50f, 0.08f));
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.35f, 0.09f));
    }

    private static void playMarkerRevealSound(SoundManager soundManager, int index) {
        // спокойный тихий техно-отклик без звона аметиста
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.COMPARATOR_CLICK, 1.65f + index * 0.06f, 0.06f));
        soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.80f + index * 0.04f, 0.045f));
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active || elapsedSec >= VIBRATION_DURATION_SEC) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) {
            return;
        }
        float t = elapsedSec;
        float envelope = (float) Math.exp(-6.5 * t) * (1.0f - Mth.clamp(t / VIBRATION_DURATION_SEC, 0.0f, 1.0f));
        float yawDelta = (float) (Math.sin(t * 92.0) * 0.13f * envelope);
        float pitchDelta = (float) (Math.cos(t * 107.0) * 0.11f * envelope);
        float rollDelta = (float) (Math.sin(t * 79.0) * 0.10f * envelope);
        event.setYaw(event.getYaw() + yawDelta);
        event.setPitch(event.getPitch() + pitchDelta);
        event.setRoll(event.getRoll() + rollDelta);
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (!active) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            if (elapsedSec < WAVE_DURATION_SEC) {
                PlanetScanWaveRenderer.renderWave(elapsedSec / WAVE_DURATION_SEC);
            }
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            updateProjectedPlanets(event);
        }
    }

    private static void updateProjectedPlanets(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || revealOrder.isEmpty()) {
            projectedPlanets = List.of();
            return;
        }

        boolean inSpace = SpaceUtil.isSpaceLevel(level);
        OrbitManager.Planet hostPlanet = inSpace
                ? null
                : OrbitManager.getPlanet(level.dimension().location().toString());
        if (!inSpace && hostPlanet == null) {
            projectedPlanets = List.of();
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        double vCamX = camPos.x;
        double vCamY = camPos.y;
        double vCamZ = camPos.z;
        Quaterniond frameInv = new Quaterniond();

        if (hostPlanet != null) {
            PlanetFrame.FaceState hostState = PlanetFrame.getClientState(hostPlanet);
            PlanetFrame.CubeFace face = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;
            Vector3d virtualCam = PlanetFrame.renderVirtualSpaceCameraPos(hostPlanet, hostState, camPos.x, camPos.y, camPos.z);
            vCamX = virtualCam.x;
            vCamY = virtualCam.y;
            vCamZ = virtualCam.z;
            PlanetFrame.renderFrameRotation(hostPlanet, face).invert(frameInv);
        }

        Matrix4d modelView = new Matrix4d(event.getModelViewMatrix());
        Matrix4d proj = new Matrix4d(SpaceSkyRenderer.resolveUnbobbedProjectionMatrix(event.getProjectionMatrix()));
        Vector3d dir = new Vector3d();
        Vector4d viewVec = new Vector4d();
        List<ProjectedPlanet> next = new ArrayList<>(revealOrder.size());

        for (RevealEntry entry : revealOrder) {
            if (elapsedSec < entry.revealAtSec) {
                continue;
            }
            OrbitManager.Planet orbitPlanet = OrbitManager.getPlanet(entry.planet.id());
            if (orbitPlanet == null) {
                continue;
            }
            double rx = OrbitManager.getRenderPlanetX(orbitPlanet.name) - vCamX;
            double ry = OrbitManager.getPlanetSurfaceY(orbitPlanet.name) - vCamY;
            double rz = OrbitManager.getRenderPlanetZ(orbitPlanet.name) - vCamZ;
            double centerDist = Math.sqrt(rx * rx + ry * ry + rz * rz);
            double surfaceDist = Math.max(0.0, centerDist - orbitPlanet.collisionRadius);
            if (centerDist < 1.0) {
                continue;
            }

            dir.set(rx / centerDist, ry / centerDist, rz / centerDist);
            if (hostPlanet != null) {
                frameInv.transform(dir);
                // у поверхности земли видна суточная луна из EarthSkyRenderer, синхронизируем метку с ней
                if ("earth".equals(hostPlanet.name) && "moon".equals(orbitPlanet.name)) {
                    double altDist = PlanetFrame.surfaceVisualAltitudeOffset(hostPlanet, camPos.y);
                    float orbitalVis = PlanetFrame.celestialVisibilityForAltitude("moon", hostPlanet, altDist);
                    double[] diurnalRange = PlanetFrame.diurnalFadeRange(hostPlanet);
                    float diurnalT = Mth.clamp((float) ((camPos.y - diurnalRange[0]) / Math.max(1.0, diurnalRange[1] - diurnalRange[0])), 0.0f, 1.0f);
                    float diurnalFade = 1.0f - diurnalT * diurnalT * (3.0f - 2.0f * diurnalT);
                    if (diurnalFade > 0.002f) {
                        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
                        Vector3f diurnalDir = EarthSkyRenderer.computeDiurnalMoonDir(level, partialTick);
                        if (orbitalVis <= 0.002f) {
                            dir.set(diurnalDir.x(), diurnalDir.y(), diurnalDir.z());
                        } else {
                            float orbitalWeight = Mth.clamp(orbitalVis / Math.max(0.001f, orbitalVis + diurnalFade), 0.0f, 1.0f);
                            dir.set(
                                    Mth.lerp(orbitalWeight, (double) diurnalDir.x(), dir.x),
                                    Mth.lerp(orbitalWeight, (double) diurnalDir.y(), dir.y),
                                    Mth.lerp(orbitalWeight, (double) diurnalDir.z(), dir.z)
                            ).normalize();
                        }
                    }
                }
            }

            // проецируем направление на фиксированную сферу 100м во избежание потери точности float
            viewVec.set(dir.x * 100.0, dir.y * 100.0, dir.z * 100.0, 1.0);
            modelView.transform(viewVec);

            double clipW = -viewVec.z;
            boolean inFront = clipW > 0.05;
            double safeW = Math.max(0.05, Math.abs(clipW));
            double clipX = proj.m00() * viewVec.x + proj.m10() * viewVec.y + proj.m20() * viewVec.z;
            double clipY = proj.m01() * viewVec.x + proj.m11() * viewVec.y + proj.m21() * viewVec.z;
            float ndcX = (float) (clipX / safeW);
            float ndcY = (float) (clipY / safeW);
            if (!inFront) {
                ndcX = -ndcX;
                ndcY = -ndcY;
            }

            float pop = Mth.clamp((elapsedSec - entry.revealAtSec) / REVEAL_POP_SEC, 0.0f, 1.0f);
            next.add(new ProjectedPlanet(entry.planet, ndcX, ndcY, inFront, surfaceDist, pop));
        }

        projectedPlanets = next;
    }

    private static void stepHoverAnimations(float dt) {
        for (PlanetCatalog.Entry entry : PlanetCatalog.PLANETS) {
            boolean hovered = entry.id().equals(hoveredPlanetId);
            float cur = hoverMixMap.getOrDefault(entry.id(), 0.0f);
            float target = hovered ? 1.0f : 0.0f;
            float speed = hovered ? 11.0f : 8.0f;
            float alpha = 1.0f - (float) Math.exp(-speed * dt);
            float next = Mth.lerp(alpha, cur, target);
            if (next < 0.002f && !hovered) {
                hoverMixMap.remove(entry.id());
            } else {
                hoverMixMap.put(entry.id(), next);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui) {
            return;
        }

        List<ProjectedPlanet> planets = projectedPlanets;
        if (planets.isEmpty()) {
            hoveredPlanetId = null;
            return;
        }

        GuiGraphics gg = event.getGuiGraphics();
        Font font = mc.font;
        int guiW = gg.guiWidth();
        int guiH = gg.guiHeight();
        float centerX = guiW * 0.5f;
        float centerY = guiH * 0.5f;

        ProjectedPlanet bestHover = null;
        float bestHoverDist = HOVER_RADIUS_PX;

        for (ProjectedPlanet p : planets) {
            if (!p.inFront() || Math.abs(p.ndcX()) > 1.04f || Math.abs(p.ndcY()) > 1.04f) {
                continue;
            }
            float sx = (p.ndcX() * 0.5f + 0.5f) * guiW;
            float sy = (0.5f - p.ndcY() * 0.5f) * guiH;
            float distToCrosshair = (float) Math.hypot(sx - centerX, sy - centerY);
            if (distToCrosshair <= bestHoverDist) {
                bestHoverDist = distToCrosshair;
                bestHover = p;
            }
        }
        hoveredPlanetId = bestHover != null ? bestHover.planet().id() : null;

        for (ProjectedPlanet p : planets) {
            float popEase = 1.0f - (float) Math.pow(1.0f - p.revealProgress(), 3.0f);
            if (popEase <= 0.01f) {
                continue;
            }
            boolean onScreen = p.inFront() && Math.abs(p.ndcX()) <= 1.02f && Math.abs(p.ndcY()) <= 1.02f;
            if (onScreen) {
                float sx = (p.ndcX() * 0.5f + 0.5f) * guiW;
                float sy = (0.5f - p.ndcY() * 0.5f) * guiH;
                float hMix = hoverMixMap.getOrDefault(p.planet().id(), 0.0f);
                drawOnScreenMarker(gg, font, p, sx, sy, popEase, hMix);
            } else {
                drawOffScreenEdgeIndicator(gg, font, p, guiW, guiH, popEase);
            }
        }

        if (bestHover != null) {
            float hMix = Math.max(0.15f, hoverMixMap.getOrDefault(bestHover.planet().id(), 0.25f));
            float sx = (bestHover.ndcX() * 0.5f + 0.5f) * guiW;
            float sy = (0.5f - bestHover.ndcY() * 0.5f) * guiH;
            drawHoverCard(gg, font, bestHover, sx, sy, guiW, guiH, hMix);
        }
    }

    private static void drawOnScreenMarker(
            GuiGraphics gg,
            Font font,
            ProjectedPlanet p,
            float sx,
            float sy,
            float popEase,
            float hoverMix
    ) {
        int ringAlpha = Mth.clamp((int) ((160 + 85 * hoverMix) * popEase), 16, 255);
        int dotAlpha = Mth.clamp((int) (220 * popEase), 16, 255);
        int ringColor = (ringAlpha << 24) | 0xD2DAE4;
        int dotColor = (dotAlpha << 24) | 0xFFFFFF;

        float scale = Mth.lerp(popEase, 1.25f, 1.0f) + 0.12f * hoverMix;
        int half = 4;

        gg.pose().pushPose();
        gg.pose().translate(sx, sy, 0.0f);
        gg.pose().scale(scale, scale, 1.0f);

        gg.fill(-half, -half, -half + 3, -half + 1, ringColor);
        gg.fill(-half, -half, -half + 1, -half + 3, ringColor);
        gg.fill(half - 2, -half, half + 1, -half + 1, ringColor);
        gg.fill(half, -half, half + 1, -half + 3, ringColor);
        gg.fill(-half, half, -half + 3, half + 1, ringColor);
        gg.fill(-half, half - 2, -half + 1, half + 1, ringColor);
        gg.fill(half - 2, half, half + 1, half + 1, ringColor);
        gg.fill(half, half - 2, half + 1, half + 1, ringColor);
        gg.fill(-1, -1, 1, 1, dotColor);

        String name = Component.translatable(p.planet().nameKey()).getString();
        String dist = formatDistance(p.distanceMeters());
        int nameColor = (Mth.clamp((int) (230 * popEase), 20, 255) << 24) | 0xEAEFF5;
        int distColor = (Mth.clamp((int) (180 * popEase), 20, 255) << 24) | 0xA4AEBA;

        gg.pose().pushPose();
        gg.pose().translate(0.0f, 8.0f, 0.0f);
        gg.pose().scale(0.75f, 0.75f, 1.0f);
        gg.drawString(font, name, -font.width(name) / 2, 0, nameColor, true);
        gg.drawString(font, dist, -font.width(dist) / 2, 10, distColor, true);
        gg.pose().popPose();

        gg.pose().popPose();
    }

    private static void drawOffScreenEdgeIndicator(
            GuiGraphics gg,
            Font font,
            ProjectedPlanet p,
            int guiW,
            int guiH,
            float popEase
    ) {
        double vx = p.ndcX();
        double vy = -p.ndcY();
        double len = Math.hypot(vx, vy);
        if (len < 1e-4) {
            vx = 0.0;
            vy = -1.0;
        } else {
            vx /= len;
            vy /= len;
        }

        float marginX = 28.0f;
        float marginY = 22.0f;
        float halfW = Math.max(20.0f, guiW * 0.5f - marginX);
        float halfH = Math.max(20.0f, guiH * 0.5f - marginY);
        float tX = Math.abs(vx) > 1e-4 ? (float) (halfW / Math.abs(vx)) : Float.MAX_VALUE;
        float tY = Math.abs(vy) > 1e-4 ? (float) (halfH / Math.abs(vy)) : Float.MAX_VALUE;
        float edgeT = Math.min(tX, tY);

        float sx = guiW * 0.5f + (float) (vx * edgeT);
        float sy = guiH * 0.5f + (float) (vy * edgeT);

        int alpha = Mth.clamp((int) (120 * popEase), 16, 180);
        int dotColor = (alpha << 24) | 0xCFD8E3;
        int textColor = (alpha << 24) | 0xD8E0EA;

        String name = Component.translatable(p.planet().nameKey()).getString();

        gg.pose().pushPose();
        gg.pose().translate(sx, sy, 0.0f);
        gg.fill(-1, -1, 2, 2, dotColor);
        gg.pose().scale(0.68f, 0.68f, 1.0f);
        gg.drawString(font, name, -font.width(name) / 2, 5, textColor, true);
        gg.pose().popPose();
    }

    private static void drawHoverCard(
            GuiGraphics gg,
            Font font,
            ProjectedPlanet p,
            float markerX,
            float markerY,
            int guiW,
            int guiH,
            float hoverMix
    ) {
        PlanetCatalog.Entry entry = p.planet();
        String title = Component.translatable(entry.nameKey()).getString();
        String distText = formatDistance(p.distanceMeters());

        String oresLbl = Component.translatable("ad_astranautics.planet_scanner.label.ores").getString() + " ";
        String suitLbl = Component.translatable("ad_astranautics.planet_scanner.label.suit").getString() + " ";

        List<ItemStack> oreStacks = entry.oreStacks();
        List<ItemStack> suitStacks = entry.suitStacks();
        String atmoVal = Component.translatable(entry.atmoKey()).getString();
        String suitVal = Component.translatable(entry.suitKey()).getString();
        String gravVal = entry.gravityText();
        String tempVal = entry.temperatureText();

        final float textScale = 0.85f;
        final float itemScale = 0.625f;
        final int itemStep = 12;

        // ширина объединенной строки: иконка 8px + статус 6px + атмосфера + скафандр (4 иконки или текст)
        int oresRowW = font.width(oresLbl) + Math.max(1, oreStacks.size()) * itemStep;
        int suitPartW = suitStacks.isEmpty() ? font.width(suitVal) : suitStacks.size() * (itemStep - 1);
        int atmoSuitRowW = 20 + font.width(atmoVal) + 8 + font.width(suitLbl) + suitPartW;
        int statsRowW = (11 + font.width(tempVal)) + 14 + (11 + font.width(gravVal));

        int contentW = Math.max(font.width(title) + 16 + font.width(distText), 146);
        contentW = Math.max(contentW, oresRowW);
        contentW = Math.max(contentW, Math.max(atmoSuitRowW, statsRowW));

        int padX = 8;
        int padY = 6;
        int rowH = 12;
        int unscaledW = contentW + padX * 2;
        int unscaledH = padY * 2 + 12 + 7 + rowH * 3;

        int cardW = Math.round(unscaledW * textScale);
        int cardH = Math.round(unscaledH * textScale);

        float rawX = markerX < guiW * 0.58f ? markerX + 24.0f : markerX - cardW - 24.0f;
        float rawY = markerY - cardH * 0.35f;
        float cardX = Mth.clamp(rawX, 8.0f, Math.max(8.0f, guiW - cardW - 8.0f));
        float cardY = Mth.clamp(rawY, 8.0f, Math.max(8.0f, guiH - cardH - 8.0f));

        int a = Mth.clamp((int) (245 * hoverMix), 16, 255);
        int bgCol = (Mth.clamp((int) (214 * hoverMix), 16, 224) << 24) | 0x101216;
        int borderCol = (Mth.clamp((int) (145 * hoverMix), 16, 175) << 24) | 0x6F7885;
        int divCol = (Mth.clamp((int) (42 * hoverMix), 8, 60) << 24) | 0xFFFFFF;

        int titleCol = (a << 24) | 0xF2F5F8;
        int mutedCol = (a << 24) | 0x9AA4B2;
        int textCol = (a << 24) | 0xDCE2EA;

        gg.pose().pushPose();
        gg.pose().translate(cardX, cardY, 200.0f);
        gg.pose().scale(textScale, textScale, 1.0f);

        gg.fill(0, 0, unscaledW, unscaledH, bgCol);
        gg.fill(0, 0, unscaledW, 1, borderCol);
        gg.fill(0, unscaledH - 1, unscaledW, unscaledH, borderCol);
        gg.fill(0, 1, 1, unscaledH - 1, borderCol);
        gg.fill(unscaledW - 1, 1, unscaledW, unscaledH - 1, borderCol);

        int y = padY;
        gg.drawString(font, title, padX, y, titleCol, true);
        gg.drawString(font, distText, unscaledW - padX - font.width(distText), y, mutedCol, true);
        y += 12;

        y += 2;
        gg.fill(padX, y, unscaledW - padX, y + 1, divCol);
        y += 5;

        int oresY = y;
        gg.drawString(font, oresLbl, padX, oresY + 1, mutedCol, true);
        y += rowH;

        // объединенная строка атмосферы и рекомендованного скафандра
        int atmoY = y;
        Ti69HudIcons.drawAtmosphereIcon(gg, padX, atmoY + 1, a);
        Ti69HudIcons.drawOxygenStatusMark(gg, padX + 10, atmoY + 2, entry.breathable(), a);
        gg.drawString(font, atmoVal, padX + 19, atmoY + 1, textCol, true);

        int suitStartX = padX + 19 + font.width(atmoVal) + 8;
        gg.drawString(font, suitLbl, suitStartX, atmoY + 1, mutedCol, true);
        int suitItemsX = suitStartX + font.width(suitLbl);
        if (suitStacks.isEmpty()) {
            gg.drawString(font, suitVal, suitItemsX, atmoY + 1, textCol, true);
        }
        y += rowH;

        // строка температуры и гравитации с иконками в стиле TI-69
        int statX = padX;
        Ti69HudIcons.drawTemperatureIcon(gg, statX, y + 1, a);
        statX += 11;
        gg.drawString(font, tempVal, statX, y + 1, textCol, true);
        statX += font.width(tempVal) + 14;

        Ti69HudIcons.drawGravityIcon(gg, statX, y + 1, a);
        statX += 11;
        gg.drawString(font, gravVal, statX, y + 1, textCol, true);

        // мини-текстуры руд и брони рисуем поверх карточки, чтобы предметный рендер не сбивал текст
        if (hoverMix > 0.20f) {
            drawMiniItemRow(gg, oreStacks, padX + font.width(oresLbl), oresY, itemStep, itemScale);
            if (!suitStacks.isEmpty()) {
                drawMiniItemRow(gg, suitStacks, suitItemsX, atmoY, itemStep - 1, itemScale);
            }
        }

        gg.pose().popPose();
    }

    private static void drawMiniItemRow(GuiGraphics gg, List<ItemStack> stacks, int startX, int y, int stepX, float scale) {
        if (stacks.isEmpty()) return;
        for (int i = 0; i < stacks.size(); i++) {
            gg.pose().pushPose();
            gg.pose().translate(startX + i * stepX, y, 40.0f);
            gg.pose().scale(scale, scale, 1.0f);
            gg.renderFakeItem(stacks.get(i), 0, 0);
            gg.pose().popPose();
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static String formatDistance(double meters) {
        if (meters >= 1_000_000.0) {
            String v = String.format(Locale.ROOT, "%.2f", meters / 1_000_000.0);
            return Component.translatable("ad_astranautics.planet_scanner.unit.mm", v).getString();
        }
        if (meters >= 1000.0) {
            String v = String.format(Locale.ROOT, "%.1f", meters / 1000.0);
            return Component.translatable("ad_astranautics.planet_scanner.unit.km", v).getString();
        }
        String v = String.format(Locale.ROOT, "%.0f", meters);
        return Component.translatable("ad_astranautics.planet_scanner.unit.m", v).getString();
    }
}
