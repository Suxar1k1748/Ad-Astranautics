package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.List;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;

@Mixin(value = Player.class, priority = 900)
public abstract class PlayerSableFixMixin {

    @Shadow
    public abstract double blockInteractionRange();

    @Shadow
    public abstract double entityInteractionRange();

    // обход бага sable$fixRidingBoundingBox, иногда раздувает AABB сиденья до миллионов блоков и вешает сервер
    @WrapOperation(
        method = "aiStep",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;")
    )
    private List<Entity> ad_astranautics$fixRidingAABB(Level level, Entity player, AABB aabb, Operation<List<Entity>> original) {
        if (aabb.getXsize() > 500.0 || aabb.getYsize() > 500.0 || aabb.getZsize() > 500.0) {
            Entity vehicle = player.getVehicle();
            if (vehicle != null) {
                aabb = player.getBoundingBox().minmax(vehicle.getBoundingBox()).inflate(1.0, 0.0, 1.0);
            } else {
                aabb = player.getBoundingBox().inflate(1.0, 0.0, 1.0);
            }
        }
        return original.call(level, player, aabb);
    }

    // проверяем дотяжку до блоков верфи в локальных координатах плота, а не до координат в другом измерении
    @Inject(method = "canInteractWithBlock", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$crossDimensionCanInteract(BlockPos pos, double dist, CallbackInfoReturnable<Boolean> cir) {
        if (pos == null) return;
        Player player = (Player) (Object) this;
        if (ShipyardManager.isShipyardPlot(pos) || SpaceUtil.isSablePlotChunk(player.level(), pos)) {
            SubLevel subLevel = null;
            if (player.getServer() != null) {
                subLevel = ShipyardManager.getSubLevelForPlot(player.getServer(), pos);
                if (subLevel == null) {
                    subLevel = ShipyardManager.getShipForChunk(pos.getX() >> 4, pos.getZ() >> 4);
                }
                if (subLevel == null) {
                    subLevel = Sable.HELPER.getContaining(player.level(), pos);
                }
            } else if (player.level().isClientSide()) {
                SubLevelContainer container = SubLevelContainer.getContainer(player.level());
                if (container != null) {
                    ChunkPos chunkPos = new ChunkPos(pos);
                    for (SubLevel s : container.getAllSubLevels()) {
                        if (s.getPlot() != null && s.getPlot().contains(chunkPos)) {
                            subLevel = s;
                            break;
                        }
                    }
                }
                if (subLevel == null) {
                    subLevel = Sable.HELPER.getContainingClient(pos);
                }
            }

            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() == player.level()) {
                double reach = this.blockInteractionRange() + dist;

                // для сидящего в кресле берём локальную позицию сидушки, работает на любой скорости
                if (player.getVehicle() instanceof ShipSeatExtension seat
                        && seat.ad_astranautics$isBoundToShip()
                        && subLevel.getUniqueId().equals(seat.ad_astranautics$getShipUuid())) {
                    BlockPos seatPlotPos = seat.ad_astranautics$getPlotBlockPos();
                    if (seatPlotPos != null) {
                        Vec3 localEye = new Vec3(
                                seatPlotPos.getX() + 0.5,
                                seatPlotPos.getY() + 0.25 + player.getEyeHeight(),
                                seatPlotPos.getZ() + 0.5
                        );
                        if (new AABB(pos).distanceToSqr(localEye) <= (reach + 1.5) * (reach + 1.5)) {
                            cir.setReturnValue(true);
                            return;
                        }
                    }
                }

                Vec3 eyePos = subLevel.logicalPose().transformPositionInverse(player.getEyePosition());
                double speedPadding = 1.5;
                if (subLevel instanceof ServerSubLevel ssl) {
                    double speedPerTick = ssl.latestLinearVelocity.length() * 0.05;
                    if (SpaceUtil.isSpaceLevel(player.level())) {
                        double spaceSpeed = SpacePhysicsManager.getInstance().getLinearVelocity(ssl).length() * 0.05;
                        if (spaceSpeed > speedPerTick) speedPerTick = spaceSpeed;
                    }
                    speedPadding += Math.min(128.0, speedPerTick * 3.0);
                } else {
                    double step = subLevel.logicalPose().position().distance(subLevel.lastPose().position());
                    speedPadding += Math.min(128.0, step * 3.0);
                }
                double effectiveReach = reach + speedPadding;
                boolean closeEnough = new AABB(pos).distanceToSqr(eyePos) <= effectiveReach * effectiveReach;
                cir.setReturnValue(closeEnough);
            }
        }
    }

    // миксин player_standup в Sable часто цепляется за палубу под креслом и не даёт встать по Shift
    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$allowDismountFromSeat(Pose pose, CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (pose == Pose.STANDING && player.getVehicle() instanceof ShipSeatExtension) {
            cir.setReturnValue(true);
        }
    }

    // проверяем дистанцию в локальных координатах по обеим позам с запасом под смещение корабля за тик
    @Inject(method = "canInteractWithEntity(Lnet/minecraft/world/phys/AABB;D)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$shipEntityInteractionReach(AABB boundingBox, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (boundingBox == null) {
            return;
        }
        Player self = (Player) (Object) this;
        SubLevel sub = Sable.HELPER.getContaining(self.level(), boundingBox.getBottomCenter());
        if (sub == null || sub.isRemoved()) {
            return;
        }
        double displacement = Math.sqrt(sub.logicalPose().position().distanceSquared(sub.lastPose().position()));
        double reach = this.entityInteractionRange() + distance + Math.min(32.0, displacement + 2.0);
        double reachSq = reach * reach;
        Vec3 localEye = sub.logicalPose().transformPositionInverse(self.getEyePosition());
        if (boundingBox.distanceToSqr(localEye) < reachSq) {
            cir.setReturnValue(true);
            return;
        }
        Vec3 lastLocalEye = sub.lastPose().transformPositionInverse(self.getEyePosition());
        if (boundingBox.distanceToSqr(lastLocalEye) < reachSq) {
            cir.setReturnValue(true);
        }
    }
}
