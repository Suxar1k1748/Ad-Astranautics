package com.ad_astranautics.core.mixin.core;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.ad_astranautics.core.sable.ShipVolumeTracker;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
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
                    ssl = PlotLifecycleHelper.getShip(self.getServer(), shipUuid);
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
                    ssl = PlotLifecycleHelper.getShip(self.getServer(), shipUuid);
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

    @Unique
    private Vec3 ad_astranautics$lastMoveReq;
    @Unique
    private Vec3 ad_astranautics$lastMoveActual;

    @WrapOperation(
            method = "move",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;collide(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"
            )
    )
    private Vec3 ad_astranautics$captureMoveCollide(Entity self, Vec3 movement, Operation<Vec3> original) {
        Vec3 actual = original.call(self, movement);
        this.ad_astranautics$lastMoveReq = movement;
        this.ad_astranautics$lastMoveActual = actual;
        return actual;
    }

    @WrapOperation(
            method = "move",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(DDD)V"
            )
    )
    private void ad_astranautics$preserveRotatedWallSlide(Entity self, double x, double y, double z, Operation<Void> original) {
        Vec3 req = this.ad_astranautics$lastMoveReq;
        Vec3 actual = this.ad_astranautics$lastMoveActual;
        this.ad_astranautics$lastMoveReq = null;
        this.ad_astranautics$lastMoveActual = null;
        if (req != null && actual != null) {
            Vec3 slide = ShipVolumeTracker.computeRotatedShipSlideVelocity(self, req, actual, y);
            if (slide != null) {
                original.call(self, slide.x, slide.y, slide.z);
                return;
            }
        }
        original.call(self, x, y, z);
    }

    @Inject(method = "move", at = @At("RETURN"))
    private void ad_astranautics$clearMoveCapture(MoverType type, Vec3 move, CallbackInfo ci) {
        this.ad_astranautics$lastMoveReq = null;
        this.ad_astranautics$lastMoveActual = null;
    }

    // режем смещение до шага move, чтобы торможение у границы шло через предсказание, а не рывками отката
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 ad_astranautics$softWorldEdge(Vec3 move, MoverType type) {
        if (type != MoverType.SELF && type != MoverType.PLAYER) return move;
        return SoftWorldEdge.filterMove((Entity) (Object) this, move);
    }

    // в пустом космосе не крутим Cursor3D по тысячам пустых чанков на 2000+ б/с,
    // а при переносе кораблём не даём случайным мировым блокам на пути срывать игрока сквозь корпус
    @Inject(method = "collide", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$fastEmptySpaceCollide(Vec3 vec, CallbackInfoReturnable<Vec3> cir) {
        if (vec == null) {
            return;
        }
        Entity self = (Entity) (Object) this;
        Vec3 filteredCarry = ShipVolumeTracker.tryFilterShipCarryWorldCollide(self, vec);
        if (filteredCarry != null) {
            cir.setReturnValue(filteredCarry);
            return;
        }
        if (vec.lengthSqr() <= 4.0) {
            return;
        }
        Level level = self.level();
        if (level == null || !SpaceUtil.isSpaceLevel(level)) {
            return;
        }
        AABB box = this.getBoundingBox();
        AABB swept = box.expandTowards(vec);
        if (PlotGridConstants.intersectsPlotZone(swept.minX, swept.minZ, swept.maxX, swept.maxZ)) {
            return;
        }
        int minCx = Mth.floor(swept.minX) >> 4;
        int maxCx = Mth.floor(swept.maxX) >> 4;
        int minCz = Mth.floor(swept.minZ) >> 4;
        int maxCz = Mth.floor(swept.maxZ) >> 4;
        long spanX = (long) maxCx - minCx + 1L;
        long spanZ = (long) maxCz - minCz + 1L;
        var chunkSource = level.getChunkSource();
        if (spanX * spanZ <= 64L) {
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    var chunk = chunkSource.getChunkNow(cx, cz);
                    if (chunk != null && !(chunk instanceof net.minecraft.world.level.chunk.EmptyLevelChunk)) {
                        return;
                    }
                }
            }
        } else {
            if (box.getXsize() > 8.0 || box.getZsize() > 8.0) {
                return;
            }
            double len = vec.length();
            int steps = Math.max(1, (int) Math.ceil(len / 8.0));
            if (steps > 4096) {
                return;
            }
            Vec3 center = box.getCenter();
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                int baseCx = Mth.floor(center.x + vec.x * t) >> 4;
                int baseCz = Mth.floor(center.z + vec.z * t) >> 4;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        var chunk = chunkSource.getChunkNow(baseCx + dx, baseCz + dz);
                        if (chunk != null && !(chunk instanceof net.minecraft.world.level.chunk.EmptyLevelChunk)) {
                            return;
                        }
                    }
                }
            }
        }
        if (level.getEntityCollisions(self, swept).isEmpty()) {
            cir.setReturnValue(vec);
        }
    }
}
