package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import org.joml.Vector2i;
import org.joml.Vector3dc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Mixin(value = SubLevelTrackingSystem.class, remap = false)
public abstract class SubLevelTrackingSystemMixin {

    @Unique private static final Logger ad_astranautics$LOGGER = LoggerFactory.getLogger("AdAstranautics/SableNet");
    @Unique private static final double FULL_RATE_DIST_SQ = 64.0 * 64.0;
    @Unique private static final double NEAR_LOD_DIST_SQ = 256.0 * 256.0;
    @Unique private static final double MID_LOD_DIST_SQ = 1024.0 * 1024.0;
    @Unique private static final double SPACE_SHIP_VIEW_DISTANCE = 8192.0;

    @Unique private static volatile boolean ad_astranautics$ticketHandlesInitialized;
    @Unique private static MethodHandle ad_astranautics$ticketSubLevelGetter;
    @Unique private static MethodHandle ad_astranautics$ticketTypeGetter;

    @Shadow @Final private ServerLevel level;
    @Shadow private int interpolationTick;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$disableShipyardTrackingTick(SubLevelContainer container, CallbackInfo ci) {
        if (this.level != null && this.level.dimension().equals(ShipyardManager.SHIPYARD_DIMENSION)) {
            ci.cancel();
        }
    }

    @Inject(method = "onSubLevelAdded", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$disableShipyardTrackingAdded(SubLevel subLevel, CallbackInfo ci) {
        if (this.level != null && this.level.dimension().equals(ShipyardManager.SHIPYARD_DIMENSION)) {
            ci.cancel();
        }
    }

    @Inject(method = "onSubLevelRemoved", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$disableShipyardTrackingRemoved(SubLevel subLevel, SubLevelRemovalReason reason, CallbackInfo ci) {
        if (this.level != null && this.level.dimension().equals(ShipyardManager.SHIPYARD_DIMENSION)) {
            ci.cancel();
        }
    }

    // заворачиваем координаты плота в сетку 128x128, чтобы ключи из верфи не вылетали за массив при пересылке
    @Inject(
            method = "getSubLevelLong",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void ad_astranautics$safeSubLevelLong(
            ServerSubLevel subLevel,
            SubLevelContainer subLevels,
            CallbackInfoReturnable<Long> cir
    ) {
        if (subLevel != null && subLevel.getPlot() != null && subLevel.getPlot().plotPos != null) {
            Vector2i origin = subLevels.getOrigin();
            int px = subLevel.getPlot().plotPos.x;
            int pz = subLevel.getPlot().plotPos.z;
            int lx = (px >= origin.x) ? (px - origin.x) : px;
            int lz = (pz >= origin.y) ? (pz - origin.y) : pz;
            lx = Math.floorMod(lx, 128);
            lz = Math.floorMod(lz, 128);
            cir.setReturnValue(ChunkPos.asLong(lx, lz));
        }
    }

    @Inject(
            method = "shouldLoad",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$alwaysLoadSeatedPlayerOrSpace(
            Player player,
            Vector3dc entityPosition,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (player == null || entityPosition == null) {
            return;
        }
        if (player.getVehicle() instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            SubLevel seatShip = seat.ad_astranautics$getSubLevel();
            if (seatShip != null && !seatShip.isRemoved()
                    && seatShip.logicalPose().position().distanceSquared(entityPosition) < 4.0) {
                cir.setReturnValue(true);
                return;
            }
        }
        if (this.level != null && SpaceUtil.isSpaceLevel(this.level)) {
            // в космосе чанков нет, проверяем сферическую дистанцию вручную
            double dx = entityPosition.x() - player.getX();
            double dy = entityPosition.y() - player.getY();
            double dz = entityPosition.z() - player.getZ();
            cir.setReturnValue(dx * dx + dy * dy + dz * dz < SPACE_SHIP_VIEW_DISTANCE * SPACE_SHIP_VIEW_DISTANCE);
        }
    }

    @WrapOperation(
        method = "sendMovementUpdates",
        at = @At(
            value = "INVOKE",
            target = "Ldev/ryanhcode/sable/companion/math/Pose3d;withinTolerance(Ldev/ryanhcode/sable/companion/math/Pose3d;DD)Z"
        ),
        remap = false
    )
    private boolean ad_astranautics$optimizeMovementTolerance(Pose3d logicalPose, Pose3d lastNetworkedPose, double posTol, double rotTol, Operation<Boolean> original, @Local ServerSubLevel serverSubLevel) {
        if (serverSubLevel != null) {
            // при таскании посохом не даем кораблю засыпать, иначе дергается рывками
            if (PhysicsStaffTracker.isSubLevelBeingDragged(serverSubLevel.getUniqueId())) {
                return false;
            }

            // на стоячем корабле гасим мелкий сдвиг CoM от стройки, чтобы не было однопиксельной тряски
            if (serverSubLevel.getLastNetworkedStopped()) {
                boolean isResting = serverSubLevel.latestLinearVelocity.lengthSquared() < 1e-4 && 
                                    serverSubLevel.latestAngularVelocity.lengthSquared() < 1e-4;
                if (isResting) {
                    serverSubLevel.lastNetworkedPose().set((Pose3dc) logicalPose);
                    return true;
                }
            }
        }
        return original.call(logicalPose, lastNetworkedPose, posTol, rotTol);
    }

    // дальше 256 блоков ослабляем допуск дрожания, чтобы не слать лишние пакеты
    @WrapOperation(
            method = "sendMovementUpdates",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/Pose3d;withinTolerance(Ldev/ryanhcode/sable/companion/math/Pose3d;DD)Z"
            )
    )
    private boolean ad_astranautics$relaxFarIdleTolerance(
            Pose3d logicalPose,
            Pose3d lastNetworkedPose,
            double posTolerance,
            double rotTolerance,
            Operation<Boolean> original
    ) {
        Vector3dc pos = logicalPose.position();
        double minDistSq = Double.MAX_VALUE;
        for (ServerPlayer player : this.level.players()) {
            double dx = player.getX() - pos.x();
            double dy = player.getY() - pos.y();
            double dz = player.getZ() - pos.z();
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq < minDistSq) {
                minDistSq = dSq;
            }
        }
        if (minDistSq > NEAR_LOD_DIST_SQ) {
            return original.call(logicalPose, lastNetworkedPose, Math.max(posTolerance, 0.03), Math.max(rotTolerance, Math.toRadians(0.25)));
        }
        return original.call(logicalPose, lastNetworkedPose, posTolerance, rotTolerance);
    }

    @WrapOperation(
            method = "sendMovementUpdates",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;entrySet()Ljava/util/Set;"
            )
    )
    private Set<Map.Entry<UUID, List<Object>>> ad_astranautics$filterTicketsByDistanceLod(
            Map<UUID, List<Object>> map,
            Operation<Set<Map.Entry<UUID, List<Object>>>> original
    ) {
        Set<Map.Entry<UUID, List<Object>>> entries = original.call(map);
        if (entries.isEmpty()) {
            return entries;
        }
        Set<Map.Entry<UUID, List<Object>>> filtered = null;
        for (Map.Entry<UUID, List<Object>> entry : entries) {
            UUID playerUuid = entry.getKey();
            List<Object> tickets = entry.getValue();
            if (tickets == null || tickets.isEmpty()) {
                if (filtered == null) {
                    filtered = new LinkedHashSet<>(entries.size());
                    for (Map.Entry<UUID, List<Object>> prev : entries) {
                        if (prev == entry) break;
                        filtered.add(prev);
                    }
                }
                continue;
            }
            Player basePlayer = this.level.getPlayerByUUID(playerUuid);
            if (!(basePlayer instanceof ServerPlayer player)) {
                if (filtered != null) filtered.add(entry);
                continue;
            }
            SubLevel trackingSubLevel = Sable.HELPER.getTrackingSubLevel(player);
            SubLevel vehicleSubLevel = Sable.HELPER.getVehicleSubLevel(player);

            List<Object> kept = null;
            for (int i = 0; i < tickets.size(); i++) {
                Object ticket = tickets.get(i);
                if (ad_astranautics$shouldSendTicketToPlayer(ticket, player, trackingSubLevel, vehicleSubLevel)) {
                    if (kept != null) {
                        kept.add(ticket);
                    }
                } else if (kept == null) {
                    kept = new ArrayList<>(tickets.size());
                    for (int j = 0; j < i; j++) {
                        kept.add(tickets.get(j));
                    }
                }
            }
            if (kept == null) {
                if (filtered != null) filtered.add(entry);
            } else {
                if (filtered == null) {
                    filtered = new LinkedHashSet<>(entries.size());
                    for (Map.Entry<UUID, List<Object>> prev : entries) {
                        if (prev == entry) break;
                        filtered.add(prev);
                    }
                }
                if (!kept.isEmpty()) {
                    filtered.add(new AbstractMap.SimpleEntry<>(playerUuid, kept));
                }
            }
        }
        return filtered != null ? filtered : entries;
    }

    @Unique
    private boolean ad_astranautics$shouldSendTicketToPlayer(
            Object ticket,
            ServerPlayer player,
            SubLevel trackingSubLevel,
            SubLevel vehicleSubLevel
    ) {
        ad_astranautics$ensureTicketHandles(ticket.getClass());
        if (ad_astranautics$ticketSubLevelGetter == null || ad_astranautics$ticketTypeGetter == null) {
            return true;
        }
        try {
            Object typeObj = ad_astranautics$ticketTypeGetter.invoke(ticket);
            if (!(typeObj instanceof Enum<?> ticketEnum) || !"MOVE".equals(ticketEnum.name())) {
                // пакеты STOP не режем, иначе на клиенте корабль так и останется лететь
                return true;
            }
            Object subObj = ad_astranautics$ticketSubLevelGetter.invoke(ticket);
            if (!(subObj instanceof SubLevel subLevel)) {
                return true;
            }
            if (subLevel == trackingSubLevel || subLevel == vehicleSubLevel) {
                return true;
            }
            Vector3dc pos = subLevel.logicalPose().position();
            double dx = player.getX() - pos.x();
            double dy = player.getY() - pos.y();
            double dz = player.getZ() - pos.z();
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq <= FULL_RATE_DIST_SQ) {
                return true;
            }
            int hash = Math.abs(subLevel.getUniqueId().hashCode());
            if (distSq <= NEAR_LOD_DIST_SQ) {
                return ((this.interpolationTick + hash) & 1) == 0; // 10 Гц на дистанции 64..256 блоков
            }
            if (distSq <= MID_LOD_DIST_SQ) {
                return ((this.interpolationTick + hash) & 3) == 0; // 5 Гц на дистанции 256..1024 блоков
            }
            return ((this.interpolationTick + hash) % 10) == 0; // 2 Гц далее 1024 блоков
        } catch (Throwable t) {
            ad_astranautics$LOGGER.warn("Failed evaluating SubLevel snapshot LOD, sending packet normally", t);
            return true;
        }
    }

    @Unique
    private static void ad_astranautics$ensureTicketHandles(Class<?> ticketClass) {
        if (ad_astranautics$ticketHandlesInitialized) {
            return;
        }
        synchronized (SubLevelTrackingSystemMixin.class) {
            if (ad_astranautics$ticketHandlesInitialized) {
                return;
            }
            try {
                MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(ticketClass, MethodHandles.lookup());
                Field subField = ticketClass.getDeclaredField("subLevels");
                subField.setAccessible(true);
                Field typeField = ticketClass.getDeclaredField("type");
                typeField.setAccessible(true);
                ad_astranautics$ticketSubLevelGetter = lookup.unreflectGetter(subField);
                ad_astranautics$ticketTypeGetter = lookup.unreflectGetter(typeField);
            } catch (ReflectiveOperationException e) {
                ad_astranautics$LOGGER.error("Failed resolving SubLevelUpdateTicket getters; LOD disabled", e);
            } finally {
                ad_astranautics$ticketHandlesInitialized = true;
            }
        }
    }
}
