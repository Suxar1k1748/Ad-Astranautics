package com.ad_astranautics.core.mixin.adastra;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.EntityStickExtension;
import dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.packet_mixin.PacketActuallyInSubLevelExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import earth.terrarium.adastra.common.entities.vehicles.Lander;
import earth.terrarium.adastra.common.entities.vehicles.Vehicle;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Lander.class, remap = false)
public abstract class LanderMixin extends Vehicle {

    @Shadow
    private float speed;

    @Shadow
    private float angle;

    protected LanderMixin(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Learth/terrarium/adastra/common/entities/vehicles/Vehicle;tick()V",
                    shift = At.Shift.AFTER
            )
    )
    private void ad_astranautics$afterVehicleTick(CallbackInfo ci) {
        if (!this.isVehicle()
                && Sable.HELPER.getContaining(this) != null
                && !this.level().getBlockState(net.minecraft.core.BlockPos.containing(this.getX(), this.getY() - 0.15, this.getZ())).isAir()) {
            this.setOnGround(true);
            this.setDeltaMovement(Vec3.ZERO);
            this.speed = 0.0F;
            this.angle = 0.0F;
            return;
        }
        if (this.level().isClientSide()) {
            if (!this.isControlledByLocalInstance()
                    && Sable.HELPER.getContaining(this) == null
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
        if (this.onGround()) {
            this.speed = 0.0F;
            this.angle = 0.0F;
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void ad_astranautics$retainLanderInSubLevel(CallbackInfo ci) {
        if (!(this.level() instanceof ServerLevel serverLevel) || !this.isAlive()) {
            return;
        }

        SubLevel containing = Sable.HELPER.getContaining(this);
        if (containing != null) {
            if (containing.isRemoved() || !ad_astranautics$isWithinPlot(containing, this.position())) {
                EntitySubLevelUtil.kickEntity(containing, this);
                ad_astranautics$broadcastTeleport(serverLevel, false);
            }
            return;
        }

        // ждём пару тиков после спавна, чтобы клиент успел получить AddEntityPacket в мировых координатах
        if (this.tickCount < 2 || this.passengerHasSpaceDown()) {
            return;
        }
        if (!this.onGround() && !this.verticalCollisionBelow) {
            return;
        }

        SubLevel tracking = Sable.HELPER.getTrackingSubLevel(this);
        if (tracking == null && this instanceof EntityMovementExtension ext) {
            SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
            if (info != null) {
                tracking = info.trackingSubLevel;
            }
        }
        if (tracking == null || tracking.isRemoved() || tracking.getLevel() != this.level()) {
            return;
        }

        Vec3 plotPos = tracking.logicalPose().transformPositionInverse(this.position());
        if (!ad_astranautics$isWithinPlot(tracking, plotPos)) {
            return;
        }
        if (Sable.HELPER.getContaining(this.level(), plotPos) != tracking) {
            return;
        }

        Vec3 look = this.getLookAngle();
        Vector3d localLook = tracking.logicalPose().orientation()
                .invert(new Quaterniond())
                .transform(new Vector3d(look.x, look.y, look.z));
        float plotYaw = (localLook.x * localLook.x + localLook.z * localLook.z) > 1.0E-6
                ? (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(-localLook.x, localLook.z)))
                : this.getYRot();

        if (this instanceof EntityMovementExtension ext) {
            ext.sable$setTrackingSubLevel(null);
        }
        this.setDeltaMovement(Vec3.ZERO);
        this.moveTo(plotPos.x, plotPos.y, plotPos.z, plotYaw, this.getXRot());
        this.setOnGround(true);
        ad_astranautics$broadcastTeleport(serverLevel, true);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide()
                && amount >= 0.0F
                && !this.isInvulnerableTo(source)
                && source.getEntity() instanceof Player player
                && player.getAbilities().instabuild
                && (player.getVehicle() == null || !player.getVehicle().equals(this))
                && !this.inventory().isEmpty()) {
            // в креативе Ad Astra пропускает Vehicle.drop(), докидываем содержимое грузового отсека вручную
            Containers.dropContents(this.level(), this.blockPosition(), this.inventory());
        }
        return super.hurt(source, amount);
    }

    @Unique
    private void ad_astranautics$broadcastTeleport(ServerLevel serverLevel, boolean actuallyInSubLevel) {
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
}
