package com.ad_astranautics.core.mixin.core;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.space.SoftWorldEdge;
import com.ad_astranautics.core.util.SpaceUtil;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(Entity.class)
public abstract class EntityMixin {

    @Shadow public abstract Level level();
    @Shadow public abstract boolean isAlive();
    @Shadow public abstract AABB getBoundingBox();
    @Shadow protected abstract void onInsideBlock(BlockState state);

    @Inject(method = "checkBelowWorld", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelVoidDamage(CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        if (ad_astranautics$shouldImmuneToVoid(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "onBelowWorld", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$cancelOnBelowWorld(CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        if (ad_astranautics$shouldImmuneToVoid(entity)) {
            ci.cancel();
        }
    }

    // без этого в безчанковом космосе у сущностей встаёт физика и движение
    @Inject(method = "touchingUnloadedChunk", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$notTouchingUnloadedInSpace(CallbackInfoReturnable<Boolean> cir) {
        Entity entity = (Entity) (Object) this;
        if (ad_astranautics$shouldImmuneToVoid(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canAddPassenger", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$allowPassengerOutsideWorld(Entity passenger, CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (ad_astranautics$shouldImmuneToVoid(self) || ad_astranautics$shouldImmuneToVoid(passenger)) {
            if (self.getPassengers().isEmpty()) {
                cir.setReturnValue(true);
            }
        }
    }

    @Unique
    private static boolean ad_astranautics$shouldImmuneToVoid(Entity entity) {
        if (entity == null) return false;
        if (SpaceUtil.isSpaceLevel(entity.level())) return true;
        if (entity instanceof ShipSeatExtension) return true;
        if (entity.getVehicle() instanceof ShipSeatExtension) return true;
        if (entity.getRootVehicle() instanceof ShipSeatExtension) return true;
        if (Sable.HELPER.getTrackingSubLevel(entity) != null) return true;
        if (entity.getVehicle() != null && Sable.HELPER.getTrackingSubLevel(entity.getVehicle()) != null) return true;
        // выше 319 блоков страхуем пассажиров и транспорт при взлёте и входе в атмосферу
        if (entity.getY() > 319.0 && (entity.isPassenger() || entity.isVehicle())) {
            return true;
        }
        return false;
    }

    // на сервере крутим вектор взгляда по ориентации корабля, чтобы лучи совпадали с наклонённой камерой
    @Inject(method = "getViewVector(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getSeatedViewVector(float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        if (self.level().isClientSide()) return;
        Entity vehicle = self.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            if (shipUuid != null) {
                ServerSubLevel ssl = seat.ad_astranautics$getSubLevel() instanceof ServerSubLevel s ? s : null;
                if (ssl == null && self.getServer() != null) {
                    ssl = ShipyardManager.getShip(shipUuid);
                }
                if (ssl != null) {
                    Quaterniondc orientation = ssl.logicalPose().orientation();
                    float xRot = self.getViewXRot(partialTicks);
                    float yRot = self.getViewYRot(partialTicks);
                    float f = xRot * (float) (Math.PI / 180.0);
                    float g = -yRot * (float) (Math.PI / 180.0);
                    float h = Mth.cos(g);
                    float i = Mth.sin(g);
                    float j = Mth.cos(f);
                    float k = Mth.sin(f);
                    Vector3d rotated = orientation.transform(new Vector3d((double)(i * j), (double)(-k), (double)(h * j)), new Vector3d());
                    cir.setReturnValue(new Vec3(rotated.x, rotated.y, rotated.z));
                }
            }
        }
    }

    @Inject(method = "getEyePosition()Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getSeatedEyePositionZeroArg(CallbackInfoReturnable<Vec3> cir) {
        ad_astranautics$getSeatedEyePosition(1.0F, cir);
    }

    // на сервере пересчитываем позицию глаз от локальной точки сиденья через позу корабля
    @Inject(method = "getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$getSeatedEyePosition(float partialTicks, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        if (self.level().isClientSide()) return;
        Entity vehicle = self.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            UUID shipUuid = seat.ad_astranautics$getShipUuid();
            BlockPos plotPos = seat.ad_astranautics$getPlotBlockPos();
            if (shipUuid != null && plotPos != null) {
                ServerSubLevel ssl = seat.ad_astranautics$getSubLevel() instanceof ServerSubLevel s ? s : null;
                if (ssl == null && self.getServer() != null) {
                    ssl = ShipyardManager.getShip(shipUuid);
                }
                if (ssl != null) {
                    Pose3dc pose = ssl.logicalPose();
                    double heightOffset = (vehicle.getPassengerRidingPosition(self).y - vehicle.getY()) - self.getVehicleAttachmentPoint(vehicle).y;
                    double localYOffset = 1.0 / 16.0 + heightOffset + SeatEntity.getCustomEntitySeatOffset(self);

                    Vec3 localSittingPos = new Vec3(plotPos.getX() + 0.5, plotPos.getY() + localYOffset, plotPos.getZ() + 0.5);
                    Vec3 worldSittingPos = pose.transformPosition(localSittingPos);

                    float eyeHeight = self.getEyeHeight();
                    Vector3d rotatedEye = pose.orientation().transform(new Vector3d(0.0, eyeHeight, 0.0), new Vector3d());
                    cir.setReturnValue(worldSittingPos.add(rotatedEye.x, rotatedEye.y, rotatedEye.z));
                }
            }
        }
    }

    // режем смещение до шага move, чтобы торможение у границы шло через предсказание, а не рывками отката
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 ad_astranautics$softWorldEdge(Vec3 move, MoverType type) {
        if (type != MoverType.SELF && type != MoverType.PLAYER) return move;
        return SoftWorldEdge.filterMove((Entity) (Object) this, move);
    }

    @Inject(method = "checkInsideBlocks", at = @At("TAIL"))
    private void ad_astranautics$checkInsideShipBlocks(CallbackInfo ci) {
        if (!this.isAlive()) {
            return;
        }
        Level currentLevel = this.level();
        if (currentLevel == null || currentLevel.isClientSide() || ShipyardManager.isShipyardLevel(currentLevel)) {
            return;
        }
        if (!(currentLevel instanceof ServerLevel serverLevel) || serverLevel.getServer() == null) {
            return;
        }
        ServerLevel shipyard = ShipyardManager.getShipyardLevel(serverLevel.getServer());
        if (shipyard == null) {
            return;
        }

        Entity self = (Entity) (Object) this;
        AABB worldBox = this.getBoundingBox();
        BoundingBox3d scratchBox = new BoundingBox3d(worldBox);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (SubLevel sub : Sable.HELPER.getAllIntersecting(currentLevel, new BoundingBox3d(worldBox))) {
            if (!(sub instanceof ServerSubLevel ssl) || ssl.isRemoved()) {
                continue;
            }
            // переводим мировой хитбокс в локальные координаты плота, чтобы дёрнуть entityInside на верфи
            scratchBox.set(worldBox);
            scratchBox.transformInverse(ssl.logicalPose(), scratchBox);
            BlockPos minPos = BlockPos.containing(scratchBox.minX + 1.0E-7, scratchBox.minY + 1.0E-7, scratchBox.minZ + 1.0E-7);
            BlockPos maxPos = BlockPos.containing(scratchBox.maxX - 1.0E-7, scratchBox.maxY - 1.0E-7, scratchBox.maxZ - 1.0E-7);
            if (!shipyard.hasChunksAt(minPos, maxPos)) {
                continue;
            }
            ShipyardContext.withShip(ssl, () -> {
                for (int x = minPos.getX(); x <= maxPos.getX(); x++) {
                    for (int y = minPos.getY(); y <= maxPos.getY(); y++) {
                        for (int z = minPos.getZ(); z <= maxPos.getZ(); z++) {
                            if (!this.isAlive()) {
                                return;
                            }
                            cursor.set(x, y, z);
                            BlockState state = shipyard.getBlockState(cursor);
                            if (!state.isAir()) {
                                state.entityInside(shipyard, cursor, self);
                                this.onInsideBlock(state);
                            }
                        }
                    }
                }
            });
        }
    }
}
