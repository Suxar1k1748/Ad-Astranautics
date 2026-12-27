package com.ad_astranautics.core.flag.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.flag.FlagWaypointEntry;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import com.ad_astranautics.core.flag.FlagWaypointView;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector4d;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID, value = Dist.CLIENT)
public final class FlagWaypointRenderer {

    private record ProjectedMarker(
            float ndcX,
            float ndcY,
            double distance,
            String name,
            int colorRgb,
            ResourceKey<Level> dim,
            boolean sameDimension
    ) {}

    private static volatile List<ProjectedMarker> frameMarkers = List.of();

    private FlagWaypointRenderer() {}

    public static void clearCache() {
        frameMarkers = List.of();
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            frameMarkers = List.of();
            return;
        }

        List<FlagWaypointView> views = ClientFlagWaypoints.getWaypoints();
        if (views.isEmpty()) {
            frameMarkers = List.of();
            return;
        }

        ResourceKey<Level> playerDim = level.dimension();
        boolean playerInSpace = SpaceUtil.SPACE.equals(playerDim);
        OrbitManager.Planet hostPlanet = playerInSpace ? null : OrbitManager.getPlanet(playerDim.location().toString());
        PlanetFrame.FaceState hostState = hostPlanet != null ? PlanetFrame.getClientState(hostPlanet) : null;
        PlanetFrame.CubeFace hostFace = hostState != null ? hostState.face() : PlanetFrame.CubeFace.TOP;

        Vec3 camPos = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        ClientSubLevelContainer subContainer = SubLevelContainer.getContainer(level);
        Matrix4d modelView = new Matrix4d(event.getModelViewMatrix());
        Matrix4d proj = new Matrix4d(event.getProjectionMatrix());

        Vector3d virtualCam = hostPlanet != null
                ? PlanetFrame.renderVirtualSpaceCameraPos(hostPlanet, hostState, camPos.x, camPos.y, camPos.z)
                : null;
        Quaterniond hostFrameInv = hostPlanet != null
                ? PlanetFrame.renderFrameRotation(hostPlanet, hostFace).invert(new Quaterniond())
                : null;

        List<ProjectedMarker> next = new ArrayList<>();
        Vector3d worldPos = new Vector3d();
        Vector3d targetSpacePos = new Vector3d();
        Vector3d deltaVec = new Vector3d();
        Vector4d viewVec = new Vector4d();

        for (FlagWaypointView view : views) {
            if (!FlagWaypointPresets.isEnabled(view.maxDistance())) continue;
            if (!view.isVisibleIn(playerDim)) continue;

            double dx;
            double dy;
            double dz;

            if (playerDim.equals(view.dim())) {
                boolean resolvedLiveShipPos = false;
                if (view.shipId() != null && subContainer != null) {
                    SubLevel sub = subContainer.getSubLevel(view.shipId());
                    if (sub instanceof ClientSubLevel clientSub && !clientSub.isRemoved()) {
                        Pose3dc pose = clientSub.renderPose(partialTick);
                        if (pose == null) {
                            pose = clientSub.renderPose();
                        }
                        if (pose != null) {
                            worldPos.set(
                                    view.upperPos().getX() + FlagWaypointEntry.LOCAL_OFFSET_X,
                                    view.upperPos().getY() + FlagWaypointEntry.LOCAL_OFFSET_Y,
                                    view.upperPos().getZ() + FlagWaypointEntry.LOCAL_OFFSET_Z
                            );
                            pose.transformPosition(worldPos);
                            resolvedLiveShipPos = true;
                        }
                    }
                }
                if (!resolvedLiveShipPos) {
                    worldPos.set(view.worldX(), view.worldY(), view.worldZ());
                }
                dx = worldPos.x - camPos.x;
                dy = worldPos.y - camPos.y;
                dz = worldPos.z - camPos.z;
            } else {
                if (!playerInSpace && hostPlanet == null) {
                    continue;
                }
                if (SpaceUtil.SPACE.equals(view.dim())) {
                    double wx = view.worldX();
                    double wy = view.worldY();
                    double wz = view.worldZ();
                    // интерполируем сдвиг планеты внутри тика, иначе метки дрожат относительно камеры
                    OrbitManager.Planet anchor = resolveNearestOrbitHost(hostPlanet, wx, wy, wz);
                    if (anchor != null) {
                        wx += OrbitManager.getRenderPlanetX(anchor.name) - OrbitManager.getPlanetX(anchor.name);
                        wz += OrbitManager.getRenderPlanetZ(anchor.name) - OrbitManager.getPlanetZ(anchor.name);
                    }
                    targetSpacePos.set(wx, wy, wz);
                } else {
                    OrbitManager.Planet targetPlanet = OrbitManager.getPlanet(view.dim().location().toString());
                    if (targetPlanet == null) {
                        continue;
                    }
                    double[] uv = PlanetFrame.resolveLiveFaceUV(targetPlanet, null, view.worldX(), view.worldZ());
                    double alt = Math.max(0.0, view.worldY() - targetPlanet.surfaceY);
                    Vector3d cubePoint = PlanetFrame.CubeFace.TOP.pointAtAltitude(targetPlanet.collisionRadius, uv[0], uv[1], alt);
                    Vector3d spaceOffset = PlanetFrame.renderPlanetOrientation(targetPlanet).transform(cubePoint);
                    targetSpacePos.set(
                            OrbitManager.getRenderPlanetX(targetPlanet.name) + spaceOffset.x,
                            targetPlanet.surfaceY + spaceOffset.y,
                            OrbitManager.getRenderPlanetZ(targetPlanet.name) + spaceOffset.z
                    );
                }

                if (playerInSpace) {
                    dx = targetSpacePos.x - camPos.x;
                    dy = targetSpacePos.y - camPos.y;
                    dz = targetSpacePos.z - camPos.z;
                } else {
                    deltaVec.set(
                            targetSpacePos.x - virtualCam.x,
                            targetSpacePos.y - virtualCam.y,
                            targetSpacePos.z - virtualCam.z
                    );
                    hostFrameInv.transform(deltaVec);
                    dx = deltaVec.x;
                    dy = deltaVec.y;
                    dz = deltaVec.z;
                }
            }

            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            if (view.maxDistance() > 0 && dist > view.maxDistance()) {
                continue;
            }

            viewVec.set(dx, dy, dz, 1.0);
            modelView.transform(viewVec);

            double clipW = -viewVec.z;
            if (clipW <= 0.05) continue;

            double clipX = proj.m00() * viewVec.x + proj.m10() * viewVec.y + proj.m20() * viewVec.z;
            double clipY = proj.m01() * viewVec.x + proj.m11() * viewVec.y + proj.m21() * viewVec.z;
            float ndcX = (float) (clipX / clipW);
            float ndcY = (float) (clipY / clipW);

            if (Math.abs(ndcX) > 1.35f || Math.abs(ndcY) > 1.35f) continue;

            boolean sameDim = playerDim.equals(view.dim());
            next.add(new ProjectedMarker(ndcX, ndcY, dist, view.name(), view.colorRgb(), view.dim(), sameDim));
        }

        frameMarkers = next;
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui || mc.getOverlay() != null) return;

        List<ProjectedMarker> markers = frameMarkers;
        if (markers.isEmpty()) return;

        GuiGraphics gg = event.getGuiGraphics();
        Font font = mc.font;
        int guiW = gg.guiWidth();
        int guiH = gg.guiHeight();

        for (ProjectedMarker marker : markers) {
            float sx = (marker.ndcX() * 0.5f + 0.5f) * guiW;
            float sy = (0.5f - marker.ndcY() * 0.5f) * guiH;
            if (sx < -60 || sx > guiW + 60 || sy < -40 || sy > guiH + 40) continue;

            String title = marker.name().isEmpty()
                    ? Component.translatable("ad_astranautics.flag_waypoint.default_name").getString()
                    : marker.name();
            String distanceText = FlagWaypointPresets.formatLiveDistance(marker.distance());
            String dimText = marker.sameDimension()
                    ? null
                    : formatDimensionName(marker.dim().location());

            int titleWidth = font.width(title);
            int distWidth = font.width(distanceText);
            int dimWidth = dimText != null ? font.width(dimText) : 0;
            int innerW = Math.max(titleWidth + 8, Math.max(distWidth, dimWidth));
            int boxW = innerW + 6;
            int boxH = dimText != null ? 27 : 18;

            int left = -boxW / 2;
            int top = -boxH - 3;
            int right = left + boxW;
            int bottom = top + boxH;

            int rgb = marker.colorRgb() & 0xFFFFFF;
            int bgColor = 0x9C101218;
            int borderColor = 0xCC000000 | rgb;
            int accentColor = 0xFF000000 | rgb;

            float scale = marker.sameDimension() ? 0.50f : 0.42f;
            gg.pose().pushPose();
            gg.pose().translate(sx, sy, 0.0f);
            gg.pose().scale(scale, scale, 1.0f);

            gg.fill(left, top, right, bottom, bgColor);
            gg.fill(left, top, right, top + 1, borderColor);
            gg.fill(left, bottom - 1, right, bottom, borderColor);
            gg.fill(left, top + 1, left + 1, bottom - 1, borderColor);
            gg.fill(right - 1, top + 1, right, bottom - 1, borderColor);

            int titleRowWidth = 6 + titleWidth;
            int titleStartX = left + (boxW - titleRowWidth) / 2;
            gg.fill(titleStartX, top + 4, titleStartX + 4, top + 8, accentColor);
            gg.drawString(font, title, titleStartX + 6, top + 1, 0xFFF5F5F5, true);

            int distX = left + (boxW - distWidth) / 2;
            gg.drawString(font, distanceText, distX, top + 10, 0xFFB8C4D4, true);

            if (dimText != null) {
                int dimX = left + (boxW - dimWidth) / 2;
                gg.drawString(font, dimText, dimX, top + 19, 0xFF94A3B8, true);
            }

            gg.pose().popPose();
        }
    }

    private static OrbitManager.Planet resolveNearestOrbitHost(OrbitManager.Planet hostPlanet, double wx, double wy, double wz) {
        if (hostPlanet != null && !hostPlanet.isStar && hostPlanet.orbitRadius > 0.0) {
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(hostPlanet.name, wx, wy, wz);
            if (PlanetFrame.surfaceDistanceToCube(hostPlanet, local) <= OrbitalMechanics.maxOrbitAltitude(hostPlanet)) {
                return hostPlanet;
            }
        }
        OrbitManager.Planet best = null;
        double bestDist = Double.MAX_VALUE;
        for (OrbitManager.Planet p : OrbitManager.getPlanets()) {
            if (p.isStar || p.orbitRadius <= 0.0 || p.dimensionName == null) continue;
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(p.name, wx, wy, wz);
            double d = PlanetFrame.surfaceDistanceToCube(p, local);
            if (d <= OrbitalMechanics.maxOrbitAltitude(p) && d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private static String formatDimensionName(ResourceLocation dimId) {
        if (dimId == null) return "";
        String key = "dimension." + dimId.getNamespace() + "." + dimId.getPath();
        if (I18n.exists(key)) {
            return I18n.get(key);
        }
        return dimId.getPath();
    }
}
