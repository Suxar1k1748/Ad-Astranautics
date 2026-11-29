package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.fixes.client.ClientPoseHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.entities.launched_plunger.LaunchedPlungerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.world.level.ChunkPos;

@Mixin(LaunchedPlungerEntity.class)
public abstract class LaunchedPlungerEntityMixin extends ThrowableProjectile {

    @Shadow public abstract boolean isPlunged();

    @Unique
    private Vec3 ad_astranautics$localPlotPos = null;

    @Unique
    private boolean ad_astranautics$isPlotPos(BlockPos pos) {
        if (pos == null) return false;
        return this.level().isClientSide()
                ? ShipyardConstants.isPlotGridBlock(pos.getX(), pos.getZ())
                : ShipyardManager.isShipyardPlot(pos);
    }

    protected LaunchedPlungerEntityMixin(EntityType<? extends ThrowableProjectile> pEntityType, Level pLevel) {
        super(pEntityType, pLevel);
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "physicsTick",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/physics/constraint/PhysicsConstraintHandle;setMotor(Ldev/ryanhcode/sable/api/physics/constraint/ConstraintJointAxis;DDDZD)V"
            ),
            remap = false
    )
    private void ad_astranautics$safeSetPlungerMotor(
            PhysicsConstraintHandle instance,
            ConstraintJointAxis axis,
            double target,
            double stiffness,
            double damping,
            boolean isVelocity,
            double maxForce,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original
    ) {
        if (instance != null) {
            original.call(instance, axis, target, stiffness, damping, isVelocity, maxForce);
        }
    }

    @Inject(method = "onHitBlock", at = @At("TAIL"))
    private void ad_astranautics$keepWorldPositionOnHit(@NotNull BlockHitResult blockHitResult, CallbackInfo ci) {
        BlockPos hitBlockPos = blockHitResult.getBlockPos();
        Direction dir = blockHitResult.getDirection();
        LaunchedPlungerEntity self = (LaunchedPlungerEntity) (Object) this;

        if (ad_astranautics$isPlotPos(hitBlockPos)) {
            Vec3 facePlotPos = Vec3.atCenterOf(hitBlockPos).add(Vec3.atLowerCornerOf(dir.getNormal()).scale(0.5));
            this.ad_astranautics$localPlotPos = facePlotPos;

            if (this.level() instanceof ServerLevel serverLevel) {
                ServerSubLevel subLevel = ShipyardManager.getSubLevelForPlot(serverLevel.getServer(), hitBlockPos);
                if (subLevel == null) {
                    subLevel = ShipyardManager.getShipForChunk(hitBlockPos.getX() >> 4, hitBlockPos.getZ() >> 4);
                }
                if (subLevel != null && !subLevel.isRemoved()) {
                    Vec3 worldPos = subLevel.logicalPose().transformPosition(facePlotPos);
                    this.setPos(worldPos.x, worldPos.y, worldPos.z);
                    this.xo = worldPos.x;
                    this.yo = worldPos.y;
                    this.zo = worldPos.z;
                }
            }
        } else {
            SubLevel containing = Sable.HELPER.getContaining(this.level(), blockHitResult.getLocation());
            if (containing == null) {
                containing = Sable.HELPER.getContaining(this.level(), hitBlockPos);
            }
            if (containing instanceof ServerSubLevel serverSubLevel && !serverSubLevel.isRemoved()) {
                Vec3 plotLoc = serverSubLevel.logicalPose().transformPositionInverse(blockHitResult.getLocation());
                BlockPos plotPos = BlockPos.containing(plotLoc.x, plotLoc.y, plotLoc.z);
                self.setData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS, plotPos);
                this.ad_astranautics$localPlotPos = plotLoc;
            }
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void ad_astranautics$syncWorldPositionWithShip(CallbackInfo ci) {
        if (!this.isPlunged()) return;
        LaunchedPlungerEntity self = (LaunchedPlungerEntity) (Object) this;
        BlockPos plungedPos = self.getData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS);

        if (ad_astranautics$isPlotPos(plungedPos)) {
            Direction dir = self.getData(LaunchedPlungerEntity.PLUNGED_DIRECTION);
            Vec3 facePlotPos = Vec3.atCenterOf(plungedPos).add(Vec3.atLowerCornerOf(dir.getNormal()).scale(0.5));
            this.ad_astranautics$localPlotPos = facePlotPos;

            if (this.level() instanceof ServerLevel serverLevel) {
                ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(serverLevel, plungedPos);
                if (subLevel != null && !subLevel.isRemoved()) {
                    Vec3 currentWorldPos = subLevel.logicalPose().transformPosition(facePlotPos);
                    this.xo = this.getX();
                    this.yo = this.getY();
                    this.zo = this.getZ();
                    this.setPos(currentWorldPos.x, currentWorldPos.y, currentWorldPos.z);
                }
            } else if (this.level().isClientSide() && FMLEnvironment.dist.isClient()) {
                Vec3 currentWorldPos = ClientPoseHelper.transformPlotPosOnClient(plungedPos, facePlotPos, 1.0f);
                if (currentWorldPos != null) {
                    this.xo = this.getX();
                    this.yo = this.getY();
                    this.zo = this.getZ();
                    this.setPos(currentWorldPos.x, currentWorldPos.y, currentWorldPos.z);
                }
            }
        }
    }

    @Unique
    private Vec3 ad_astranautics$resolvePlungedAttachmentPos() {
        LaunchedPlungerEntity self = (LaunchedPlungerEntity) (Object) this;
        BlockPos plungedPos = self.getData(LaunchedPlungerEntity.PLUNGED_BLOCK_POS);
        if (!ad_astranautics$isPlotPos(plungedPos)) {
            return null;
        }
        Direction dir = self.getData(LaunchedPlungerEntity.PLUNGED_DIRECTION);
        Vec3 base = (this.ad_astranautics$localPlotPos != null)
                ? this.ad_astranautics$localPlotPos
                : Vec3.atCenterOf(plungedPos).add(Vec3.atLowerCornerOf(dir.getNormal()).scale(0.5));
        Vec3 attach = base.add(Vec3.atLowerCornerOf(dir.getNormal()).scale(0.05));

        if (this.level() instanceof ServerLevel serverLevel) {
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(serverLevel, plungedPos);
            if (subLevel != null && subLevel.getPlot() != null) {
                LevelPlot plot = subLevel.getPlot();
                ChunkPos chunkMin = plot.getChunkMin();
                ChunkPos chunkMax = plot.getChunkMax();
                double minX = (double) chunkMin.getMinBlockX() + 0.05;
                double maxX = (double) chunkMax.getMaxBlockX() + 0.95;
                double minZ = (double) chunkMin.getMinBlockZ() + 0.05;
                double maxZ = (double) chunkMax.getMaxBlockZ() + 0.95;
                return new Vec3(Math.max(minX, Math.min(maxX, attach.x)), attach.y, Math.max(minZ, Math.min(maxZ, attach.z)));
            }
        }
        return attach;
    }

    @Inject(method = "getAttachmentPos()Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$returnLocalAttachmentPosIfPlunged(CallbackInfoReturnable<Vec3> cir) {
        if (this.isPlunged()) {
            Vec3 pos = ad_astranautics$resolvePlungedAttachmentPos();
            if (pos != null) {
                cir.setReturnValue(pos);
            }
        }
    }

    @Inject(method = "getAttachmentPos(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$returnLocalAttachmentPosIfPlungedPartial(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        if (this.isPlunged()) {
            Vec3 pos = ad_astranautics$resolvePlungedAttachmentPos();
            if (pos != null) {
                cir.setReturnValue(pos);
            }
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void ad_astranautics$saveLocalPos(CompoundTag tag, CallbackInfo ci) {
        if (this.ad_astranautics$localPlotPos != null) {
            tag.putDouble("AALocalX", this.ad_astranautics$localPlotPos.x);
            tag.putDouble("AALocalY", this.ad_astranautics$localPlotPos.y);
            tag.putDouble("AALocalZ", this.ad_astranautics$localPlotPos.z);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void ad_astranautics$loadLocalPos(CompoundTag tag, CallbackInfo ci) {
        if (tag.contains("AALocalX")) {
            this.ad_astranautics$localPlotPos = new Vec3(
                    tag.getDouble("AALocalX"),
                    tag.getDouble("AALocalY"),
                    tag.getDouble("AALocalZ")
            );
        }
    }
}
