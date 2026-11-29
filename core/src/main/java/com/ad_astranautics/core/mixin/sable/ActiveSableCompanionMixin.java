package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class ActiveSableCompanionMixin {

    @Inject(method = "getContaining(Lnet/minecraft/world/level/Level;II)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateNonPlotContaining(Level level, int chunkX, int chunkZ, CallbackInfoReturnable<SubLevel> cir) {
        if (!ShipyardManager.isShipyardLevel(level)
                || ShipyardConstants.isPlotGridChunk(chunkX, chunkZ)
                || ShipyardManager.isShipyardPlot(chunkX, chunkZ)) {
            return;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(level, null);
        if (gameplayLevel != null && gameplayLevel != level && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(((ActiveSableCompanion) (Object) this).getContaining(gameplayLevel, chunkX, chunkZ));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(method = "getAllIntersecting", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegateShipyardIntersecting(Level level, BoundingBox3dc aabb, CallbackInfoReturnable<Iterable<SubLevel>> cir) {
        if (!ShipyardManager.isShipyardLevel(level)) {
            return;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(level, null);
        if (gameplayLevel != null && gameplayLevel != level && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(((ActiveSableCompanion) (Object) this).getAllIntersecting(gameplayLevel, aabb));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    // чанки кораблей лежат в верфи, поэтому при поиске из обычного мира добираем саб-уровень из индекса верфи
    @Inject(method = "getContaining(Lnet/minecraft/world/level/Level;II)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$fallbackToShipyard(Level level, int chunkX, int chunkZ, CallbackInfoReturnable<SubLevel> cir) {
        if (cir.getReturnValue() != null) {
            return;
        }

        if (level instanceof ServerLevel serverLevel && serverLevel.getServer() != null) {
            ServerSubLevel ship = ShipyardManager.getShipForChunk(chunkX, chunkZ);
            if (ship != null && !ship.isRemoved()) {
                cir.setReturnValue(ship);
                return;
            }
            ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(serverLevel.getServer());
            if (shipyardContainer != null && shipyardContainer.inBounds(chunkX, chunkZ)) {
                LevelPlot plot = shipyardContainer.getPlot(chunkX, chunkZ);
                if (plot != null && plot.getSubLevel() != null && !plot.getSubLevel().isRemoved()) {
                    cir.setReturnValue(plot.getSubLevel());
                    return;
                }
            }
        } else if (level != null && level.isClientSide()) {
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container != null) {
                if (container.inBounds(chunkX, chunkZ)) {
                    LevelPlot plot = container.getPlot(chunkX, chunkZ);
                    if (plot != null && plot.getSubLevel() != null && !plot.getSubLevel().isRemoved()) {
                        cir.setReturnValue(plot.getSubLevel());
                        return;
                    }
                }
                for (SubLevel s : container.getAllSubLevels()) {
                    if (s != null && !s.isRemoved() && s.getPlot() != null && s.getPlot().contains(new ChunkPos(chunkX, chunkZ))) {
                        cir.setReturnValue(s);
                        return;
                    }
                }
            }
        }
    }

    // сидячие в кресле уже в мировых координатах, поэтому getVehicleSubLevel ищет субуровень корабля через привязку кресла
    @Inject(method = "getEyePositionInterpolated", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getEyePositionInterpolated(Entity entity, float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        if (entity != null && entity.getVehicle() instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            cir.setReturnValue(entity.getEyePosition(partialTicks));
        }
    }

    @Inject(method = "getVehicleSubLevel(Lnet/minecraft/world/entity/Entity;)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getVehicleSubLevel(Entity entity, CallbackInfoReturnable<SubLevel> cir) {
        if (entity != null && entity.getVehicle() instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            if (shipUuid != null) {
                if (entity.level().isClientSide()) {
                    SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
                    if (container instanceof SubLevelContainerBridge bridge) {
                        cir.setReturnValue(bridge.ad_astranautics$getSubLevel(shipUuid));
                        return;
                    }
                } else {
                    ServerSubLevel ssl = (ServerSubLevel) seat.ad_astranautics$getSubLevel();
                    if (ssl == null && entity.level() instanceof ServerLevel serverLevel) {
                        ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(serverLevel.getServer());
                        if (shipyardContainer instanceof SubLevelContainerBridge bridge) {
                            ssl = (ServerSubLevel) bridge.ad_astranautics$getSubLevel(shipUuid);
                        }
                        if (ssl == null) {
                            SubLevelContainer c = SubLevelContainer.getContainer(serverLevel);
                            if (c instanceof SubLevelContainerBridge bridge) {
                                ssl = (ServerSubLevel) bridge.ad_astranautics$getSubLevel(shipUuid);
                            }
                        }
                    }
                    if (ssl != null) {
                        cir.setReturnValue(ssl);
                        return;
                    }
                }
            }
        }
    }

    // скорость точки надо считать в реальном измерении корабля, а не в контексте верфи
    @Inject(
            method = "getVelocity(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$redirectShipyardPointVelocity(
            Level level,
            Vector3dc pos,
            Vector3d dest,
            CallbackInfoReturnable<Vector3d> cir
    ) {
        if (!ShipyardManager.isShipyardLevel(level) || pos == null) {
            return;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(level, BlockPos.containing(pos.x(), pos.y(), pos.z()));
        if (gameplayLevel != null && gameplayLevel != level && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(Sable.HELPER.getVelocity(gameplayLevel, pos, dest));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(
            method = "getVelocityRelativeToAir(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$redirectShipyardAirVelocity(
            Level level,
            Vector3dc pos,
            Vector3d dest,
            CallbackInfoReturnable<Vector3d> cir
    ) {
        if (!ShipyardManager.isShipyardLevel(level) || pos == null) {
            return;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(level, BlockPos.containing(pos.x(), pos.y(), pos.z()));
        if (gameplayLevel != null && gameplayLevel != level && ShipyardContext.enterDelegation()) {
            try {
                cir.setReturnValue(Sable.HELPER.getVelocityRelativeToAir(gameplayLevel, pos, dest));
            } finally {
                ShipyardContext.exitDelegation();
            }
        }
    }

    @Inject(
            method = "getVelocity(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/companion/SubLevelAccess;Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$redirectShipyardVelocity(
            Level level,
            SubLevelAccess subLevel,
            Vector3dc pos,
            Vector3d dest,
            CallbackInfoReturnable<Vector3d> cir
    ) {
        if (subLevel instanceof ServerSubLevel serverSubLevel) {
            ServerLevel targetLevel = serverSubLevel.getLevel();
            if (targetLevel != null && targetLevel != level) {
                cir.setReturnValue(Sable.HELPER.getVelocity(targetLevel, subLevel, pos, dest));
            }
        }
    }
}
