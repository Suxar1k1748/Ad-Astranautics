package com.ad_astranautics.core.client;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinhelpers.camera.new_camera_types.SableCameraTypes;
import dev.ryanhcode.sable.mixinterface.camera.camera_zoom.CameraZoomExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

@EventBusSubscriber(modid = "ad_astranautics", value = Dist.CLIENT)
public final class ShipSeatCameraState {

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/SeatCamera");
    private static final int TRANSITION_GRACE_TICKS = 40;

    public static boolean isSeatedOnShip = false;
    public static float localYaw = 0.0f;
    public static float localPitch = 0.0f;
    public static float prevLocalYaw = 0.0f;
    public static float prevLocalPitch = 0.0f;

    public static boolean unlockedViewActive = false;
    public static float unlockedYaw = 0.0f;
    public static float unlockedPitch = 0.0f;
    public static float prevUnlockedYaw = 0.0f;
    public static float prevUnlockedPitch = 0.0f;

    private static int seatLookupDepth = 0;
    private static UUID boundSeatId = null;
    private static UUID boundShipId = null;
    private static BlockPos boundPlotPos = null;
    private static int transitionGraceTicks = 0;
    private static Quaternionf lastWorldCameraRot = null;

    private ShipSeatCameraState() {}

    public static void beginSeatLookup() {
        seatLookupDepth++;
    }

    public static void endSeatLookup() {
        if (seatLookupDepth > 0) {
            seatLookupDepth--;
        }
    }

    public static void clearSeatLookup() {
        seatLookupDepth = 0;
    }

    public static boolean isResolvingSeatLookup() {
        return seatLookupDepth > 0;
    }

    public static boolean isShipOverviewType(CameraType type) {
        return type == SableCameraTypes.SUB_LEVEL_VIEW || type == SableCameraTypes.SUB_LEVEL_VIEW_UNLOCKED;
    }

    // сохраняем состояние кресла и камеры через respawn/пересборку ClientLevel при смене измерения
    public static void beginDimensionTransition() {
        if (isSeatedOnShip && boundShipId != null) {
            transitionGraceTicks = TRANSITION_GRACE_TICKS;
            prevLocalYaw = localYaw;
            prevLocalPitch = localPitch;
            prevUnlockedYaw = unlockedYaw;
            prevUnlockedPitch = unlockedPitch;
        }
    }

    public static boolean isSeatedInTransition() {
        return isSeatedOnShip && transitionGraceTicks > 0 && boundShipId != null;
    }

    @Nullable
    public static UUID getBoundShipId() {
        return boundShipId;
    }

    @Nullable
    public static BlockPos getBoundPlotPos() {
        return boundPlotPos;
    }

    public static void recordLastWorldCameraRotation(Quaternionf rot) {
        if (rot != null) {
            if (lastWorldCameraRot == null) {
                lastWorldCameraRot = new Quaternionf(rot);
            } else {
                lastWorldCameraRot.set(rot);
            }
        }
    }

    @Nullable
    public static Quaternionf getLastWorldCameraRotation() {
        return lastWorldCameraRot;
    }

    public static void syncCameraMode(ClientSubLevel clientShip) {
        Minecraft mc = Minecraft.getInstance();
        boolean isUnlocked = isSeatedOnShip
                && mc.options != null
                && mc.options.getCameraType() == SableCameraTypes.SUB_LEVEL_VIEW_UNLOCKED;
        if (isUnlocked && !unlockedViewActive) {
            float[] worldAngles = computeWorldAngles(clientShip, localYaw, localPitch);
            unlockedYaw = worldAngles[0];
            unlockedPitch = worldAngles[1];
            prevUnlockedYaw = unlockedYaw;
            prevUnlockedPitch = unlockedPitch;
        }
        unlockedViewActive = isUnlocked;
    }

    private static float[] transformAngles(Quaterniondc rot, float yaw, float pitch) {
        if (rot == null) {
            return new float[]{yaw, pitch};
        }
        double radY = Math.toRadians(yaw);
        double radP = Math.toRadians(pitch);
        Vector3d dir = new Vector3d(
                -Math.sin(radY) * Math.cos(radP),
                -Math.sin(radP),
                Math.cos(radY) * Math.cos(radP)
        );
        Vector3d transformed = new Quaterniond(rot).transform(dir);
        float outYaw = (float) Math.toDegrees(Math.atan2(-transformed.x, transformed.z));
        float outPitch = (float) Math.toDegrees(Math.asin(-Mth.clamp(transformed.y, -1.0, 1.0)));
        return new float[]{outYaw, outPitch};
    }

    private static float[] computeWorldAngles(ClientSubLevel clientShip, float yaw, float pitch) {
        return transformAngles(clientShip != null ? clientShip.logicalPose().orientation() : null, yaw, pitch);
    }

    public static void turn(float deltaYaw, float deltaPitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null && mc.options.getCameraType() == SableCameraTypes.SUB_LEVEL_VIEW_UNLOCKED) {
            if (!unlockedViewActive && mc.player != null) {
                unlockedYaw = mc.player.getYRot();
                unlockedPitch = mc.player.getXRot();
                prevUnlockedYaw = unlockedYaw;
                prevUnlockedPitch = unlockedPitch;
                unlockedViewActive = true;
            }
            float nextPitch = Mth.clamp(unlockedPitch + deltaPitch, -89.0f, 89.0f);
            float appliedPitch = nextPitch - unlockedPitch;
            unlockedYaw = Mth.wrapDegrees(unlockedYaw + deltaYaw);
            prevUnlockedYaw = Mth.wrapDegrees(prevUnlockedYaw + deltaYaw);
            unlockedPitch = nextPitch;
            prevUnlockedPitch = Mth.clamp(prevUnlockedPitch + appliedPitch, -89.0f, 89.0f);
            return;
        }
        float nextPitch = Mth.clamp(localPitch + deltaPitch, -89.0f, 89.0f);
        float appliedPitch = nextPitch - localPitch;
        localYaw = Mth.wrapDegrees(localYaw + deltaYaw);
        prevLocalYaw = Mth.wrapDegrees(prevLocalYaw + deltaYaw);
        localPitch = nextPitch;
        prevLocalPitch = Mth.clamp(prevLocalPitch + appliedPitch, -89.0f, 89.0f);
        if (mc.player != null) {
            syncPlayerWorldOrientation(mc.player);
        }
    }

    public static void syncPlayerWorldOrientation(LocalPlayer player) {
        if (player == null || boundShipId == null || player.level() == null) {
            return;
        }

        SubLevelContainer container = SubLevelContainer.getContainer(player.level());
        SubLevel ship = container != null ? ((SubLevelContainerBridge) container).ad_astranautics$getSubLevel(boundShipId) : null;
        if (ship instanceof ClientSubLevel clientShip) {
            float[] global = computeWorldAngles(clientShip, localYaw, localPitch);
            setContinuousYaw(player, global[0]);
            player.setXRot(global[1]);
        } else if (transitionGraceTicks <= 0) {
            setContinuousYaw(player, localYaw);
            player.setXRot(localPitch);
        }
    }

    // в ваниле yaw линейно интерполируется и не ограничен +-180, прямой прыжок через 179..-179 дергает модель на кадр
    private static void setContinuousYaw(LocalPlayer player, float yaw) {
        float body = player.getYRot();
        player.setYRot(body + Mth.wrapDegrees(yaw - body));
        player.yHeadRot = player.yHeadRot + Mth.wrapDegrees(yaw - player.yHeadRot);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre event) {
        prevLocalYaw = localYaw;
        prevLocalPitch = localPitch;
        prevUnlockedYaw = unlockedYaw;
        prevUnlockedPitch = unlockedPitch;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive()) {
            if (isSeatedOnShip && transitionGraceTicks <= 0) {
                reset();
            } else if (transitionGraceTicks > 0) {
                transitionGraceTicks--;
            }
            return;
        }

        Entity vehicle = player.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            BlockPos seatPlotPos = seat.ad_astranautics$getPlotBlockPos();
            if (shipUuid == null) {
                if (isSeatedOnShip && transitionGraceTicks <= 0) reset();
                return;
            }
            if (seatPlotPos != null && !seatPlotPos.equals(BlockPos.ZERO)) {
                boundPlotPos = seatPlotPos;
            }

            boolean preservingSameShipAcrossTeleport = isSeatedOnShip
                    && transitionGraceTicks > 0
                    && shipUuid.equals(boundShipId);

            if (preservingSameShipAcrossTeleport) {
                // после телепорта на том же корабле сохраняем углы камеры
                boundSeatId = vehicle.getUUID();
                transitionGraceTicks = 0;
            } else if (!isSeatedOnShip || boundSeatId == null || !boundSeatId.equals(vehicle.getUUID())) {
                boolean switchingSameShip = isSeatedOnShip && shipUuid.equals(boundShipId);
                isSeatedOnShip = true;
                boundSeatId = vehicle.getUUID();
                boundShipId = shipUuid;
                transitionGraceTicks = 0;

                if (!switchingSameShip) {
                    SubLevelContainer container = SubLevelContainer.getContainer(player.level());
                    SubLevel ship = container != null ? ((SubLevelContainerBridge) container).ad_astranautics$getSubLevel(shipUuid) : null;
                    if (ship instanceof ClientSubLevel clientShip) {
                        float[] local = transformAngles(
                                new Quaterniond(clientShip.logicalPose().orientation()).invert(),
                                player.getYRot(),
                                player.getXRot()
                        );
                        localYaw = local[0];
                        localPitch = local[1];
                        prevLocalYaw = localYaw;
                        prevLocalPitch = localPitch;
                    } else {
                        localYaw = vehicle.getYRot();
                        localPitch = 0.0f;
                        prevLocalYaw = localYaw;
                        prevLocalPitch = 0.0f;
                    }
                    LOGGER.debug("[AdAstranautics] Mounted ship seat {}: initialized localYaw={}, localPitch={}", boundSeatId, localYaw, localPitch);
                }
            }

            syncPlayerWorldOrientation(player);
            player.yRotO = player.getYRot();
            player.xRotO = player.getXRot();
            player.yHeadRotO = player.yHeadRot;
        } else {
            if (transitionGraceTicks > 0) {
                if (player.isShiftKeyDown()) {
                    transitionGraceTicks = 0;
                    onDismount(player);
                } else {
                    transitionGraceTicks--;
                    syncPlayerWorldOrientation(player);
                    player.yRotO = player.getYRot();
                    player.xRotO = player.getXRot();
                    player.yHeadRotO = player.yHeadRot;
                }
            } else if (isSeatedOnShip) {
                onDismount(player);
            }
        }
    }

    // при вставании переносим последний локальный взгляд в мировой, чтобы камеру не дернуло обратно
    private static void onDismount(LocalPlayer player) {
        if (!isSeatedOnShip) return;

        if (boundShipId != null && player.level() != null) {
            SubLevelContainer container = SubLevelContainer.getContainer(player.level());
            SubLevel ship = container != null ? ((SubLevelContainerBridge) container).ad_astranautics$getSubLevel(boundShipId) : null;
            if (ship instanceof ClientSubLevel clientShip) {
                float[] global = computeWorldAngles(clientShip, localYaw, localPitch);
                player.setYRot(global[0]);
                player.setXRot(global[1]);
                player.yRotO = global[0];
                player.xRotO = global[1];
                LOGGER.debug("[AdAstranautics] Dismounted ship seat: restored worldYaw={}, worldPitch={}", global[0], global[1]);
            }
        }
        reset();
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() instanceof CameraZoomExtension zoomExt) {
            zoomExt.sable$setZoomAmount(0.0f);
        }
        if (mc.options != null && isShipOverviewType(mc.options.getCameraType())) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    public static void reset() {
        isSeatedOnShip = false;
        boundSeatId = null;
        boundShipId = null;
        boundPlotPos = null;
        transitionGraceTicks = 0;
        lastWorldCameraRot = null;
        localYaw = 0.0f;
        localPitch = 0.0f;
        prevLocalYaw = 0.0f;
        prevLocalPitch = 0.0f;
        unlockedViewActive = false;
        unlockedYaw = 0.0f;
        unlockedPitch = 0.0f;
        prevUnlockedYaw = 0.0f;
        prevUnlockedPitch = 0.0f;
    }

    @Nullable
    public static float[] getSeatLookAngles(Entity entity, float partialTicks) {
        if (entity instanceof LocalPlayer && isSeatedOnShip) {
            float pitch = Mth.lerp(partialTicks, prevLocalPitch, localPitch);
            float yaw = Mth.rotLerp(partialTicks, prevLocalYaw, localYaw);
            return new float[]{pitch, yaw};
        }
        return null;
    }
}
