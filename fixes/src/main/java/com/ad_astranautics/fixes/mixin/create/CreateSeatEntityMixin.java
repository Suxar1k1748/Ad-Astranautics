package com.ad_astranautics.fixes.mixin.create;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.ShipPoseUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.server.PlayerTeleportHandler;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

@Mixin(value = SeatEntity.class, remap = false)
public abstract class CreateSeatEntityMixin extends Entity implements ShipSeatExtension {

    @Unique
    private static final EntityDataAccessor<Optional<UUID>> ad_astranautics$SHIP_UUID =
            SynchedEntityData.defineId(SeatEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    @Unique
    private static final EntityDataAccessor<BlockPos> ad_astranautics$PLOT_POS =
            SynchedEntityData.defineId(SeatEntity.class, EntityDataSerializers.BLOCK_POS);

    public CreateSeatEntityMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void ad_astranautics$defineShipSeatData(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(ad_astranautics$SHIP_UUID, Optional.empty());
        builder.define(ad_astranautics$PLOT_POS, BlockPos.ZERO);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void ad_astranautics$saveShipSeatData(CompoundTag compound, CallbackInfo ci) {
        UUID shipUuid = this.ad_astranautics$getShipUuid();
        if (shipUuid != null) {
            compound.putUUID("ad_astranautics$ShipUUID", shipUuid);
        }
        BlockPos plotPos = this.ad_astranautics$getPlotBlockPos();
        if (plotPos != null && !plotPos.equals(BlockPos.ZERO)) {
            compound.putInt("ad_astranautics$PlotX", plotPos.getX());
            compound.putInt("ad_astranautics$PlotY", plotPos.getY());
            compound.putInt("ad_astranautics$PlotZ", plotPos.getZ());
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void ad_astranautics$readShipSeatData(CompoundTag compound, CallbackInfo ci) {
        if (compound.hasUUID("ad_astranautics$ShipUUID")) {
            UUID shipUuid = compound.getUUID("ad_astranautics$ShipUUID");
            this.entityData.set(ad_astranautics$SHIP_UUID, Optional.of(shipUuid));
        }
        if (compound.contains("ad_astranautics$PlotX")) {
            BlockPos plotPos = new BlockPos(
                    compound.getInt("ad_astranautics$PlotX"),
                    compound.getInt("ad_astranautics$PlotY"),
                    compound.getInt("ad_astranautics$PlotZ")
            );
            this.ad_astranautics$plotBlockPos = plotPos;
            this.entityData.set(ad_astranautics$PLOT_POS, plotPos);
        }
    }

    @Unique
    private ServerSubLevel ad_astranautics$subLevel;

    @Unique
    private BlockPos ad_astranautics$plotBlockPos;

    @Override
    public void ad_astranautics$bindToSubLevel(ServerSubLevel subLevel, BlockPos plotBlockPos) {
        this.ad_astranautics$subLevel = subLevel;
        this.ad_astranautics$plotBlockPos = plotBlockPos;
        this.entityData.set(ad_astranautics$SHIP_UUID, Optional.of(subLevel.getUniqueId()));
        this.entityData.set(ad_astranautics$PLOT_POS, plotBlockPos);
    }

    @Override
    @Nullable
    public ServerSubLevel ad_astranautics$getSubLevel() {
        return this.ad_astranautics$subLevel;
    }

    @Override
    @Nullable
    public UUID ad_astranautics$getShipUuid() {
        return this.entityData.get(ad_astranautics$SHIP_UUID).orElse(null);
    }

    @Override
    @Nullable
    public BlockPos ad_astranautics$getPlotBlockPos() {
        if (this.ad_astranautics$plotBlockPos != null && !this.ad_astranautics$plotBlockPos.equals(BlockPos.ZERO)) {
            return this.ad_astranautics$plotBlockPos;
        }
        BlockPos synched = this.entityData.get(ad_astranautics$PLOT_POS);
        if (synched != null && !synched.equals(BlockPos.ZERO)) {
            return synched;
        }
        return this.ad_astranautics$plotBlockPos;
    }

    @Override
    public boolean ad_astranautics$isBoundToShip() {
        return this.entityData.get(ad_astranautics$SHIP_UUID).isPresent();
    }

    @Override
    public boolean isAlwaysTicking() {
        return this.level().isClientSide() || this.ad_astranautics$isBoundToShip() || super.isAlwaysTicking();
    }

    @Unique
    @Nullable
    private SubLevel ad_astranautics$resolveShip() {
        UUID shipUuid = this.ad_astranautics$getShipUuid();
        if (shipUuid == null) return null;

        if (this.level().isClientSide()) {
            SubLevelContainer container = SubLevelContainer.getContainer(this.level());
            return container instanceof SubLevelContainerBridge bridge
                    ? bridge.ad_astranautics$getSubLevel(shipUuid)
                    : (container != null ? container.getSubLevel(shipUuid) : null);
        } else {
            if (this.ad_astranautics$subLevel != null && !this.ad_astranautics$subLevel.isRemoved()
                    && this.ad_astranautics$subLevel.getLevel() == this.level()) {
                return this.ad_astranautics$subLevel;
            }
            if (this.getServer() != null) {
                ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(this.getServer());
                if (shipyardContainer instanceof SubLevelContainerBridge bridge) {
                    ServerSubLevel ssl = (ServerSubLevel) bridge.ad_astranautics$getSubLevel(shipUuid);
                    if (ssl != null && !ssl.isRemoved() && ssl.getLevel() == this.level()) {
                        this.ad_astranautics$subLevel = ssl;
                        return ssl;
                    }
                }
                for (ServerSubLevel ssl : ShipyardManager.getRegisteredShips()) {
                    if (ssl.getUniqueId().equals(shipUuid) && !ssl.isRemoved() && ssl.getLevel() == this.level()) {
                        this.ad_astranautics$subLevel = ssl;
                        return ssl;
                    }
                }
            }
            return null;
        }
    }

    @Unique
    private int ad_astranautics$emptyTicks = 0;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$onTick(CallbackInfo ci) {
        Optional<UUID> shipUuid = this.entityData.get(ad_astranautics$SHIP_UUID);
        if (shipUuid.isEmpty()) {
            return;
        }

        BlockPos plotPos = this.entityData.get(ad_astranautics$PLOT_POS);
        Vec3 localCenter = Vec3.atBottomCenterOf(plotPos);

        if (this.level().isClientSide()) {

            SubLevel ship = ad_astranautics$resolveShip();
            if (ship != null && !ship.isRemoved()) {
                ShipPoseUtil.ensureRotationPoint(ship);
                Vec3 worldPos = ship.logicalPose().transformPosition(localCenter);
                boolean isSpace = SpaceUtil.isSpaceLevel(this.level());
                if (Double.isFinite(worldPos.x) && (isSpace || Math.abs(worldPos.x) <= 30_000_000.0) && Double.isFinite(worldPos.z) && (isSpace || Math.abs(worldPos.z) <= 30_000_000.0)) {
                    this.xo = this.getX();
                    this.yo = this.getY();
                    this.zo = this.getZ();
                    this.setPos(worldPos.x, worldPos.y, worldPos.z);
                }
                for (Entity passenger : new ArrayList<>(this.getPassengers())) {
                    if (passenger.getVehicle() != this) {
                        if (passenger.getVehicle() == null) {
                            passenger.startRiding(this, true);
                        } else {
                            this.removePassenger(passenger);
                            continue;
                        }
                    }
                    passenger.xo = passenger.getX();
                    passenger.yo = passenger.getY();
                    passenger.zo = passenger.getZ();
                    this.positionRider(passenger, Entity::setPos);
                }
            }
            ci.cancel();
            return;
        }

        ServerLevel serverLevel = (ServerLevel) this.level();
        ServerSubLevel subLevel = (ServerSubLevel) ad_astranautics$resolveShip();

        if (subLevel == null || subLevel.isRemoved()) {

            if (++this.ad_astranautics$emptyTicks > 600) {
                this.discard();
            }
            ci.cancel();
            return;
        }

        if (subLevel.getPlot() != null) {
            ChunkPos localChunk = subLevel.getPlot().toLocal(new ChunkPos(plotPos));
            PlotChunkHolder holder = subLevel.getPlot().getChunkHolder(localChunk);
            if (holder != null && holder.getChunk() != null) {
                if (!(holder.getChunk().getBlockState(plotPos).getBlock() instanceof SeatBlock)) {
                    this.discard();
                    ci.cancel();
                    return;
                }
            }
        }

        ShipPoseUtil.ensureRotationPoint(subLevel);

        Vec3 worldPos = subLevel.logicalPose().transformPosition(localCenter);
        boolean isSpaceServer = SpaceUtil.isSpaceLevel(serverLevel);
        if (Double.isFinite(worldPos.x) && (isSpaceServer || Math.abs(worldPos.x) <= 30_000_000.0) && Double.isFinite(worldPos.z) && (isSpaceServer || Math.abs(worldPos.z) <= 30_000_000.0)) {
            this.setPos(worldPos.x, worldPos.y, worldPos.z);
            this.xo = worldPos.x;
            this.yo = worldPos.y;
            this.zo = worldPos.z;
        }

        if (!this.isVehicle()) {
            if (++this.ad_astranautics$emptyTicks > 600) {
                this.discard();
            }
            ci.cancel();
            return;
        }
        this.ad_astranautics$emptyTicks = 0;

        for (Entity passenger : new ArrayList<>(this.getPassengers())) {
            if (passenger.getVehicle() != this) {
                this.removePassenger(passenger);
                continue;
            }
            this.positionRider(passenger, Entity::setPos);
            passenger.xo = passenger.getX();
            passenger.yo = passenger.getY();
            passenger.zo = passenger.getZ();
            passenger.setDeltaMovement(Vec3.ZERO);
        }

        if (SpaceUtil.isSpaceLevel(serverLevel)) {
            SpacePhysicsManager.getInstance().wakeUp(subLevel);
        }
        ci.cancel();
    }

    @Inject(method = "onPassengerTurned", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$noTurnSyncOnShip(Entity entity, CallbackInfo ci) {
        if (this.ad_astranautics$isBoundToShip()) {
            ci.cancel();
        }
    }

    @Inject(method = "positionRider", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$positionRiderOnShip(Entity passenger, Entity.MoveFunction callback, CallbackInfo ci) {
        if (!this.ad_astranautics$isBoundToShip()) {
            return;
        }

        BlockPos plotPos = this.entityData.get(ad_astranautics$PLOT_POS);
        SubLevel ship = ad_astranautics$resolveShip();
        if (ship == null || ship.isRemoved()) {
            return;
        }

        ShipPoseUtil.ensureRotationPoint(ship);

        double heightOffset = (this.getPassengerRidingPosition(passenger).y - this.getY()) - passenger.getVehicleAttachmentPoint(this).y;
        double localYOffset = 1.0 / 16.0 + heightOffset + SeatEntity.getCustomEntitySeatOffset(passenger);

        Vec3 localSittingPos = new Vec3(plotPos.getX() + 0.5, plotPos.getY() + localYOffset, plotPos.getZ() + 0.5);
        Vec3 worldSittingPos = ship.logicalPose().transformPosition(localSittingPos);
        boolean isSpaceLevel = SpaceUtil.isSpaceLevel(this.level());

        if (Double.isFinite(worldSittingPos.x) && (isSpaceLevel || Math.abs(worldSittingPos.x) <= 30_000_000.0) && Double.isFinite(worldSittingPos.z) && (isSpaceLevel || Math.abs(worldSittingPos.z) <= 30_000_000.0)) {
            callback.accept(passenger, worldSittingPos.x, worldSittingPos.y, worldSittingPos.z);
        } else {
            callback.accept(passenger, this.getX(), this.getY() + localYOffset, this.getZ());
        }
        ci.cancel();
    }

    @Inject(method = "getDismountLocationForPassenger", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$onDismount(LivingEntity passenger, CallbackInfoReturnable<Vec3> cir) {
        if (this.ad_astranautics$isBoundToShip()) {
            BlockPos plotPos = this.entityData.get(ad_astranautics$PLOT_POS);
            SubLevel ship = ad_astranautics$resolveShip();
            boolean isSpace = SpaceUtil.isSpaceLevel(this.level());

            if (ship != null && !ship.isRemoved()) {
                ShipPoseUtil.ensureRotationPoint(ship);

                Vec3 localDismount = Vec3.atBottomCenterOf(plotPos).add(0.0, 1.0, 0.0);
                Vec3 worldDismount = ship.logicalPose().transformPosition(localDismount);
                if (Double.isFinite(worldDismount.x) && (isSpace || Math.abs(worldDismount.x) <= 30_000_000.0) && Double.isFinite(worldDismount.z) && (isSpace || Math.abs(worldDismount.z) <= 30_000_000.0)) {
                    if (worldDismount.distanceToSqr(this.position()) <= 400.0) {
                        if (passenger instanceof ServerPlayer sp) {
                            PlayerTeleportHandler.cancelPendingRide(sp);
                        }
                        if (SpaceDiagnostics.isEnabled()) {
                            SpaceDiagnostics.logSeatAction("DISMOUNT", passenger.getScoreboardName(), this.getId(), this.ad_astranautics$getShipUuid(), "dismountPos=" + worldDismount);
                        }
                        cir.setReturnValue(worldDismount);
                        return;
                    }
                }
            }

            Vec3 fallback = this.position().add(0.0, 1.0, 0.0);
            if (!Double.isFinite(fallback.x) || (!isSpace && Math.abs(fallback.x) > 30_000_000.0) || !Double.isFinite(fallback.z) || (!isSpace && Math.abs(fallback.z) > 30_000_000.0)) {
                fallback = passenger.position().add(0.0, 0.1, 0.0);
            }
            if (passenger instanceof ServerPlayer sp) {
                PlayerTeleportHandler.cancelPendingRide(sp);
            }
            if (SpaceDiagnostics.isEnabled()) {
                SpaceDiagnostics.logSeatAction("DISMOUNT", passenger.getScoreboardName(), this.getId(), this.ad_astranautics$getShipUuid(), "dismountPos=" + fallback);
            }
            cir.setReturnValue(fallback);
        }
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (this.level().isClientSide() && this.ad_astranautics$isBoundToShip() && SpaceDiagnostics.isEnabled()) {
            SpaceDiagnostics.logSeatAction("CLIENT_ADD_PASSENGER", passenger.getScoreboardName(), this.getId(), this.ad_astranautics$getShipUuid(), "seatPos=" + this.position());
        }
    }

    @Inject(method = "removePassenger", at = @At("TAIL"))
    private void ad_astranautics$afterRemovePassenger(Entity passenger, CallbackInfo ci) {
        if (!this.ad_astranautics$isBoundToShip()) return;
        SubLevel ship = ad_astranautics$resolveShip();
        boolean shipUsable = ship != null && !ship.isRemoved() && ship.getLevel() == passenger.level();

        if (this.level().isClientSide()) {
            if (shipUsable && passenger instanceof Player p && p.isLocalPlayer()) {
                ((EntityMovementExtension) passenger).sable$setTrackingSubLevel(ship);
                passenger.setDeltaMovement(Vec3.ZERO);
                BlockPos plotPos = this.entityData.get(ad_astranautics$PLOT_POS);
                if (plotPos != null && !plotPos.equals(BlockPos.ZERO) && passenger.isAlive()) {
                    ShipPoseUtil.ensureRotationPoint(ship);

                    Vec3 feet = ship.logicalPose().transformPosition(
                            new Vec3(plotPos.getX() + 0.5, plotPos.getY() + 0.5 + 1.0E-3, plotPos.getZ() + 0.5));
                    if (Double.isFinite(feet.x) && Double.isFinite(feet.y) && Double.isFinite(feet.z)) {
                        passenger.setPos(feet.x, feet.y, feet.z);
                    }
                }
            }
            if (SpaceDiagnostics.isEnabled()) {
                SpaceDiagnostics.logSeatAction("CLIENT_REMOVE_PASSENGER", passenger.getScoreboardName(), this.getId(), this.ad_astranautics$getShipUuid(), "seatPos=" + this.position());
            }
            return;
        }
        if (passenger instanceof ServerPlayer sp) {

            sp.connection.send(new ClientboundSetPassengersPacket(this));
            if (shipUsable) {
                ((EntityMovementExtension) sp).sable$setTrackingSubLevel(ship);
            }
            sp.setDeltaMovement(Vec3.ZERO);
            if (SpaceDiagnostics.isEnabled()) {
                SpaceDiagnostics.logSeatAction("DISMOUNT_IN_SHIP_FRAME", sp.getScoreboardName(), this.getId(), this.ad_astranautics$getShipUuid(), "tracking=" + shipUsable);
            }
        }
    }
}
