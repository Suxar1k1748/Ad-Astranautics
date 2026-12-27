package com.ad_astranautics.core.mixin.adastra;

import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.orbit.OrbitalMissionRocket;
import com.ad_astranautics.core.orbit.OrbitalStationLaunchHelper;
import com.ad_astranautics.core.orbit.PlanetFrame;
import com.ad_astranautics.core.space.SpaceChunkStreamer;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.EntityStickExtension;
import dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.packet_mixin.PacketActuallyInSubLevelExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import earth.terrarium.adastra.common.blocks.LaunchPadBlock;
import earth.terrarium.adastra.common.config.AdAstraConfig;
import earth.terrarium.adastra.common.entities.vehicles.Rocket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(value = Rocket.class, remap = false)
public abstract class RocketMixin extends Entity implements OrbitalMissionRocket {

    @Unique
    private static final EntityDataAccessor<Boolean> AD_ASTRANAUTICS$ORBITAL_MISSION_DATA =
            SynchedEntityData.defineId(Rocket.class, EntityDataSerializers.BOOLEAN);

    @Unique
    private boolean ad_astranautics$orbitalMission;
    @Unique
    private ItemStack ad_astranautics$missionFlag = ItemStack.EMPTY;
    @Unique
    @Nullable
    private UUID ad_astranautics$missionOwnerId;
    @Unique
    private String ad_astranautics$missionOwnerName = "";
    @Unique
    private String ad_astranautics$originDimension = "minecraft:overworld";
    @Unique
    private boolean ad_astranautics$spaceArrivalPhase;
    @Unique
    private int ad_astranautics$spaceArrivalTicks;
    @Unique
    private double ad_astranautics$arrivalTargetY;
    @Unique
    private boolean ad_astranautics$subLevelSyncSent;
    @Unique
    private boolean ad_astranautics$wasBoundToSubLevelPad;
    @Unique
    @Nullable
    private ChunkPos ad_astranautics$missionTicketChunk;

    protected RocketMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void ad_astranautics$defineOrbitalMissionData(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(AD_ASTRANAUTICS$ORBITAL_MISSION_DATA, false);
    }

    @Override
    public boolean ad_astranautics$isOrbitalMission() {
        return this.ad_astranautics$orbitalMission || this.entityData.get(AD_ASTRANAUTICS$ORBITAL_MISSION_DATA);
    }

    @Override
    public void ad_astranautics$startOrbitalMission(
            ItemStack flagStack,
            @Nullable UUID ownerId,
            String ownerName,
            String originDimension
    ) {
        this.ad_astranautics$orbitalMission = true;
        this.entityData.set(AD_ASTRANAUTICS$ORBITAL_MISSION_DATA, true);
        this.ad_astranautics$missionFlag = flagStack != null ? flagStack.copy() : ItemStack.EMPTY;
        this.ad_astranautics$missionOwnerId = ownerId;
        this.ad_astranautics$missionOwnerName = ownerName != null ? ownerName : "";
        this.ad_astranautics$originDimension = originDimension != null ? originDimension : "minecraft:overworld";
        this.ad_astranautics$spaceArrivalPhase = false;
        this.ad_astranautics$spaceArrivalTicks = 0;
        this.setNoGravity(true);
    }

    @Override
    public ItemStack ad_astranautics$getMissionFlag() {
        return ad_astranautics$missionFlag;
    }

    @Override
    @Nullable
    public UUID ad_astranautics$getMissionOwnerId() {
        return ad_astranautics$missionOwnerId;
    }

    @Override
    public String ad_astranautics$getMissionOwnerName() {
        return ad_astranautics$missionOwnerName;
    }

    @Override
    public String ad_astranautics$getOriginDimension() {
        return ad_astranautics$originDimension;
    }

    @Override
    public boolean ad_astranautics$isSpaceArrivalPhase() {
        return ad_astranautics$spaceArrivalPhase;
    }

    @Override
    public void ad_astranautics$beginSpaceArrival(double targetY, int totalTicks) {
        this.ad_astranautics$spaceArrivalPhase = true;
        this.ad_astranautics$arrivalTargetY = targetY;
        this.ad_astranautics$spaceArrivalTicks = totalTicks;
    }

    @Override
    public int ad_astranautics$getSpaceArrivalTicks() {
        return ad_astranautics$spaceArrivalTicks;
    }

    @Override
    public void ad_astranautics$setSpaceArrivalTicks(int ticks) {
        this.ad_astranautics$spaceArrivalTicks = ticks;
    }

    @Override
    public double ad_astranautics$getArrivalTargetY() {
        return ad_astranautics$arrivalTargetY;
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$blockInteractDuringMission(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (this.ad_astranautics$isOrbitalMission()) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "addPassenger", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$blockPassengerDuringMission(Entity passenger, CallbackInfo ci) {
        if (this.ad_astranautics$isOrbitalMission()) {
            ci.cancel();
        }
    }

    @Inject(method = "explode", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$preventExplodeDuringMission(CallbackInfo ci) {
        if (this.ad_astranautics$isOrbitalMission()) {
            ci.cancel();
        }
    }

    @Inject(method = "getDismountLocationForPassenger", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$safeSubLevelDismount(LivingEntity passenger, CallbackInfoReturnable<Vec3> cir) {
        Rocket self = (Rocket) (Object) this;
        SubLevel containing = Sable.HELPER.getContaining(self);
        if (containing == null || containing.isRemoved()) {
            return;
        }
        Vec3 look = passenger.getLookAngle();
        Vec3 horiz = new Vec3(look.x, 0.0, look.z);
        if (horiz.lengthSqr() < 1e-6) {
            horiz = new Vec3(1.0, 0.0, 0.0);
        } else {
            horiz = horiz.normalize();
        }
        // высаживаем сбоку на уровне верха площадки, чтобы Sable не уронил игрока под неё
        double baseY = Math.floor(self.getY()) + 0.25;
        Vec3 candidate = new Vec3(self.getX() + horiz.x * 1.6, baseY, self.getZ() + horiz.z * 1.6);
        BlockPos feetPos = BlockPos.containing(candidate);
        if (!self.level().getBlockState(feetPos).isAir() || !self.level().getBlockState(feetPos.above()).isAir()) {
            candidate = new Vec3(self.getX(), Math.max(baseY + 1.0, self.getBoundingBox().maxY), self.getZ());
        }
        cir.setReturnValue(candidate);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ad_astranautics$syncParkedRocketOnSubLevel(CallbackInfo ci) {
        Rocket self = (Rocket) (Object) this;
        if (self.isLaunching() || self.hasLaunched() || this.ad_astranautics$isOrbitalMission()) {
            if (!this.level().isClientSide() && this.ad_astranautics$orbitalMission && this.level() instanceof ServerLevel serverLevel) {
                ad_astranautics$refreshMissionTicket(serverLevel);
            }
            return;
        }
        SubLevel containing = Sable.HELPER.getContaining(self);
        if (this.level().isClientSide()) {
            if (containing == null
                    && this instanceof EntityStickExtension stick
                    && stick.sable$getPlotPosition() != null) {
                Vec3 plotPos = stick.sable$getPlotPosition();
                SubLevel sub = Sable.HELPER.getContaining(this.level(), plotPos);
                if (sub != null && !sub.isRemoved()) {
                    this.setPos(sub.logicalPose().transformPosition(plotPos));
                    this.setDeltaMovement(Vec3.ZERO);
                }
            }
            return;
        }
        if (!(this.level() instanceof ServerLevel serverLevel) || !this.isAlive()) {
            return;
        }
        if (containing != null) {
            if (containing.isRemoved() || !ad_astranautics$isWithinPlot(containing, this.position())) {
                EntitySubLevelUtil.kickEntity(containing, self);
                ad_astranautics$broadcastRocketTeleport(serverLevel, false);
                this.ad_astranautics$subLevelSyncSent = false;
                return;
            }
            // шлём телепорт в координатах плота, чтобы клиент задал sable$plotPosition и отрисовал ракету
            if (!this.ad_astranautics$subLevelSyncSent && this.tickCount >= 2) {
                this.ad_astranautics$subLevelSyncSent = true;
                ad_astranautics$broadcastRocketTeleport(serverLevel, true);
            }
            if (this.tickCount % 5 == 0) {
                boolean hasPad = serverLevel.getBlockState(self.blockPosition()).hasProperty(LaunchPadBlock.PART)
                        || serverLevel.getBlockState(self.blockPosition().below()).hasProperty(LaunchPadBlock.PART);
                if (hasPad) {
                    this.ad_astranautics$wasBoundToSubLevelPad = true;
                } else if (this.ad_astranautics$wasBoundToSubLevelPad) {
                    self.drop();
                    self.playSound(SoundEvents.NETHERITE_BLOCK_BREAK);
                    self.discard();
                }
            }
        } else {
            this.ad_astranautics$subLevelSyncSent = false;
        }
    }

    @Unique
    private void ad_astranautics$refreshMissionTicket(ServerLevel serverLevel) {
        ChunkPos current = new ChunkPos(this.blockPosition());
        if (this.ad_astranautics$missionTicketChunk != null && !this.ad_astranautics$missionTicketChunk.equals(current)) {
            serverLevel.getChunkSource().removeRegionTicket(
                    SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, this.ad_astranautics$missionTicketChunk, 2, this.getUUID());
            this.ad_astranautics$missionTicketChunk = null;
        }
        if (this.ad_astranautics$missionTicketChunk == null || this.tickCount % 10 == 0) {
            // радиус 2 держит чанк в ENTITY_TICKING, а resetEmptyTime не даёт пустому миру заснуть
            serverLevel.getChunkSource().addRegionTicket(
                    SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, current, 2, this.getUUID());
            serverLevel.resetEmptyTime();
            OrbitalStationLaunchHelper.registerActiveMission(this.getUUID(), serverLevel.dimension());
            this.ad_astranautics$missionTicketChunk = current;
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!this.level().isClientSide() && this.level() instanceof ServerLevel serverLevel) {
            OrbitalStationLaunchHelper.unregisterActiveMission(this.getUUID());
            if (this.ad_astranautics$missionTicketChunk != null) {
                serverLevel.getChunkSource().removeRegionTicket(
                        SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, this.ad_astranautics$missionTicketChunk, 2, this.getUUID());
                this.ad_astranautics$missionTicketChunk = null;
            }
        }
        super.remove(reason);
    }

    @Unique
    private void ad_astranautics$broadcastRocketTeleport(ServerLevel serverLevel, boolean actuallyInSubLevel) {
        this.syncPacketPositionCodec(this.getX(), this.getY(), this.getZ());
        ClientboundTeleportEntityPacket packet = new ClientboundTeleportEntityPacket(this);
        if (packet instanceof PacketActuallyInSubLevelExtension ext) {
            ext.sable$setActuallyInSubLevel(actuallyInSubLevel);
        }
        serverLevel.getChunkSource().broadcast(this, packet);
    }

    @Unique
    private static boolean ad_astranautics$isWithinPlot(SubLevel subLevel, Vec3 plotPos) {
        LevelPlot plot = subLevel.getPlot();
        if (plot == null) {
            return false;
        }
        BoundingBox3ic plotBox = plot.getBoundingBox();
        if (plotBox == null || plotBox == BoundingBox3i.EMPTY || plotBox.volume() <= 0) {
            return false;
        }
        return plotBox.toAABB().inflate(1.5).contains(plotPos);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        Rocket self = (Rocket) (Object) this;
        if (this.ad_astranautics$orbitalMission || self.hasLaunched() || self.isLaunching()) {
            return distance < 4096.0 * 4096.0;
        }
        return super.shouldRenderAtSqrDistance(distance);
    }

    @Inject(method = "flightTick", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$handleOrbitalMissionFlight(CallbackInfo ci) {
        Rocket self = (Rocket) (Object) this;
        if (this.level().isClientSide()) {
            if ((this.ad_astranautics$isOrbitalMission() || (this.isNoGravity() && self.hasLaunched()))
                    && !SpaceUtil.isSpaceLevel(this.level())
                    && this.getY() >= AdAstraConfig.atmosphereLeave - 10) {
                self.spawnRocketParticles();
                ci.cancel();
            }
            return;
        }
        if (!this.ad_astranautics$orbitalMission) {
            return;
        }
        if (!this.isNoGravity()) {
            this.setNoGravity(true);
        }
        if (SpaceUtil.isSpaceLevel(this.level())) {
            if (this.ad_astranautics$spaceArrivalPhase) {
                OrbitalStationLaunchHelper.tickSpaceArrival(self, this);
                ci.cancel();
            }
            return;
        }
        OrbitManager.Planet currentPlanet = OrbitManager.getPlanet(this.level().dimension().location().toString());
        double teleportY = PlanetFrame.effectiveExitHeight(currentPlanet, this.level());
        if (this.getY() >= teleportY) {
            OrbitalStationLaunchHelper.transitionRocketToSpace(self);
            ci.cancel();
            return;
        }
        // отключаем логику Ad Astra на подлёте к atmosphereLeave (600), чтобы ракета не взрывалась и плавно ускорялась без скачка до 3000
        if (this.getY() >= AdAstraConfig.atmosphereLeave - 10) {
            double currentVy = Math.max(0.15, this.getDeltaMovement().y);
            double nextVy = Math.min(2.0, currentVy + 0.012);
            this.setDeltaMovement(0.0, nextVy, 0.0);
            self.spawnRocketParticles();
            ci.cancel();
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void ad_astranautics$saveOrbitalMission(CompoundTag tag, CallbackInfo ci) {
        if (!this.ad_astranautics$orbitalMission) return;
        tag.putBoolean("AdAstranauticsOrbitalMission", true);
        if (!this.ad_astranautics$missionFlag.isEmpty()) {
            tag.put("AdAstranauticsMissionFlag", this.ad_astranautics$missionFlag.save(this.registryAccess()));
        }
        if (this.ad_astranautics$missionOwnerId != null) {
            tag.putUUID("AdAstranauticsMissionOwnerId", this.ad_astranautics$missionOwnerId);
        }
        tag.putString("AdAstranauticsMissionOwnerName", this.ad_astranautics$missionOwnerName);
        tag.putString("AdAstranauticsOriginDim", this.ad_astranautics$originDimension);
        tag.putBoolean("AdAstranauticsSpaceArrival", this.ad_astranautics$spaceArrivalPhase);
        tag.putInt("AdAstranauticsSpaceArrivalTicks", this.ad_astranautics$spaceArrivalTicks);
        tag.putDouble("AdAstranauticsArrivalTargetY", this.ad_astranautics$arrivalTargetY);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void ad_astranautics$loadOrbitalMission(CompoundTag tag, CallbackInfo ci) {
        this.ad_astranautics$orbitalMission = tag.getBoolean("AdAstranauticsOrbitalMission");
        if (!this.ad_astranautics$orbitalMission) return;
        this.entityData.set(AD_ASTRANAUTICS$ORBITAL_MISSION_DATA, true);
        if (tag.contains("AdAstranauticsMissionFlag")) {
            this.ad_astranautics$missionFlag = ItemStack.parseOptional(this.registryAccess(), tag.getCompound("AdAstranauticsMissionFlag"));
        }
        if (tag.hasUUID("AdAstranauticsMissionOwnerId")) {
            this.ad_astranautics$missionOwnerId = tag.getUUID("AdAstranauticsMissionOwnerId");
        }
        this.ad_astranautics$missionOwnerName = tag.getString("AdAstranauticsMissionOwnerName");
        this.ad_astranautics$originDimension = tag.getString("AdAstranauticsOriginDim");
        this.ad_astranautics$spaceArrivalPhase = tag.getBoolean("AdAstranauticsSpaceArrival");
        this.ad_astranautics$spaceArrivalTicks = tag.getInt("AdAstranauticsSpaceArrivalTicks");
        this.ad_astranautics$arrivalTargetY = tag.getDouble("AdAstranauticsArrivalTargetY");
    }
}
