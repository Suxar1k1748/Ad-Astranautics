package com.ad_astranautics.core.flag.client;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.flag.FlagWaypointEntry;
import com.ad_astranautics.core.flag.FlagWaypointPresets;
import com.ad_astranautics.core.flag.FlagWaypointView;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4d;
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
            int colorRgb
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
        Vec3 camPos = event.getCamera().getPosition();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        ClientSubLevelContainer subContainer = SubLevelContainer.getContainer(level);
        Matrix4d modelView = new Matrix4d(event.getModelViewMatrix());
        Matrix4d proj = new Matrix4d(event.getProjectionMatrix());

        List<ProjectedMarker> next = new ArrayList<>();
        Vector3d worldPos = new Vector3d();
        Vector4d viewVec = new Vector4d();

        for (FlagWaypointView view : views) {
            if (!playerDim.equals(view.dim())) continue;
            if (!FlagWaypointPresets.isEnabled(view.maxDistance())) continue;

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
            double dx = worldPos.x - camPos.x;
            double dy = worldPos.y - camPos.y;
            double dz = worldPos.z - camPos.z;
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

            next.add(new ProjectedMarker(ndcX, ndcY, dist, view.name(), view.colorRgb()));
        }

        frameMarkers = next;
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui) return;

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
            String distText = FlagWaypointPresets.formatLiveDistance(marker.distance());

            int titleWidth = font.width(title);
            int distWidth = font.width(distText);
            int innerW = Math.max(titleWidth + 8, distWidth);
            int boxW = innerW + 8;
            int boxH = 20;

            int left = -boxW / 2;
            int top = -boxH - 4;
            int right = left + boxW;
            int bottom = top + boxH;

            int rgb = marker.colorRgb() & 0xFFFFFF;
            int bgColor = 0x9C101218;
            int borderColor = 0xCC000000 | rgb;
            int accentColor = 0xFF000000 | rgb;

            gg.pose().pushPose();
            gg.pose().translate(sx, sy, 0.0f);
            gg.pose().scale(0.66f, 0.66f, 1.0f);

            gg.fill(left, top, right, bottom, bgColor);
            gg.fill(left, top, right, top + 1, borderColor);
            gg.fill(left, bottom - 1, right, bottom, borderColor);
            gg.fill(left, top + 1, left + 1, bottom - 1, borderColor);
            gg.fill(right - 1, top + 1, right, bottom - 1, borderColor);

            int titleRowWidth = 6 + titleWidth;
            int titleStartX = left + (boxW - titleRowWidth) / 2;
            gg.fill(titleStartX, top + 4, titleStartX + 4, top + 8, accentColor);
            gg.drawString(font, title, titleStartX + 6, top + 2, 0xFFF5F5F5, true);

            int distX = left + (boxW - distWidth) / 2;
            gg.drawString(font, distText, distX, top + 11, 0xFFB8C4D4, true);

            gg.pose().popPose();
        }
    }
}
