package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.ShipVolumeTracker;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.util.ShipPoseUtil;
import com.ad_astranautics.core.util.SpaceUtil;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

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
        Boolean inRange = ShipPoseUtil.isPlayerInPlotInteractionRange(
                player, new AABB(pos), pos, this.blockInteractionRange() + dist
        );
        if (inRange != null) {
            cir.setReturnValue(inRange);
        }
    }

    // миксин player_standup в Sable проверяет блоки в мировых координатах и мешает вставать или приседать на Shift на плоту в космосе;
    // проверяем реальные блоки плота в локальных координатах для STANDING и CROUCHING
    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$allowDismountFromSeat(Pose pose, CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (pose == Pose.STANDING && player.getVehicle() instanceof ShipSeatExtension) {
            cir.setReturnValue(true);
            return;
        }
        if ((pose == Pose.STANDING || pose == Pose.CROUCHING) && SpaceUtil.isSpaceLevel(player.level())) {
            SubLevel tracking = Sable.HELPER.getTrackingSubLevel(player);
            if (tracking != null) {
                cir.setReturnValue(ShipVolumeTracker.canFitPoseInShip(player, tracking, pose));
            }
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
