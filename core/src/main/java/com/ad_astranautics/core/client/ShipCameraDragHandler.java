package com.ad_astranautics.core.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.UUID;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public final class ShipCameraDragHandler {

    private static UUID lastShipUuid = null;
    private static Quaterniond lastShipOrientation = null;

    private ShipCameraDragHandler() {}

    public static void reset() {
        lastShipUuid = null;
        lastShipOrientation = null;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.getVehicle() != null) {
            lastShipUuid = null;
            lastShipOrientation = null;
            return;
        }

        // когда sable сам трекает игрока на палубе, он уже крутит камеру в GameRendererMixin, не дублируем
        if (Sable.HELPER.getTrackingSubLevel(player) != null) {
            lastShipUuid = null;
            lastShipOrientation = null;
            return;
        }

        SubLevel subLevel = Sable.HELPER.getContainingClient(player);
        if (subLevel == null && player.level() != null) {
            subLevel = Sable.HELPER.getContaining(player.level(), player.blockPosition());
            if (subLevel == null) {
                subLevel = Sable.HELPER.getContaining(player.level(), player.blockPosition().below());
            }
        }

        if (subLevel != null && !subLevel.isRemoved()) {
            UUID currentUuid = subLevel.getUniqueId();
            Quaterniondc currentOrientation = subLevel.logicalPose().orientation();

            if (currentUuid.equals(lastShipUuid) && lastShipOrientation != null) {
                Quaterniond deltaQ = new Quaterniond(currentOrientation).mul(new Quaterniond(lastShipOrientation).invert());

                float currentYaw = player.getYRot();
                double rad = Math.toRadians(currentYaw);
                Vector3d lookDir = new Vector3d(-Math.sin(rad), 0.0, Math.cos(rad));
                Vector3d rotated = deltaQ.transform(lookDir);

                if (rotated.lengthSquared() > 1e-6) {
                    double newYaw = Math.toDegrees(Math.atan2(-rotated.x, rotated.z));
                    double deltaYaw = Mth.wrapDegrees(newYaw - currentYaw);

                    // отсекаем шум float и скачки от телепортов
                    if (Double.isFinite(deltaYaw) && Math.abs(deltaYaw) > 0.001 && Math.abs(deltaYaw) < 90.0) {
                        player.setYRot(currentYaw + (float) deltaYaw);
                        player.yRotO += (float) deltaYaw;
                    }
                }
            }

            lastShipUuid = currentUuid;
            lastShipOrientation = new Quaterniond(currentOrientation);
        } else {
            lastShipUuid = null;
            lastShipOrientation = null;
        }
    }
}
