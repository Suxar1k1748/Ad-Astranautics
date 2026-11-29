package com.ad_astranautics.core.mixin.sable;

import dev.ryanhcode.sable.sublevel.SubLevel;
import com.ad_astranautics.core.sable.bridge.ShipyardMenuExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;

@Mixin(value = ServerPlayer.class, priority = 1500)
public abstract class ServerPlayerSableFixMixin {

    // сбрасываем залипшую заморозку и трекинг саб-уровня при посадке или смене мира
    @Inject(method = "tick", at = @At("HEAD"))
    private void ad_astranautics$preventSableDeltaExplosion(CallbackInfo ci) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (player instanceof PlayerFreezeExtension freezeExt) {
            if (freezeExt.sable$getFrozenToSubLevel() != null) {
                freezeExt.sable$freezeTo(null, null);
            }
        }
        if (player instanceof EntityMovementExtension ext) {
            SubLevel tracking = ext.sable$getTrackingSubLevel();
            if (tracking != null) {
                if (player.isPassenger() || tracking.isRemoved() || tracking.getLevel() != player.level()) {
                    ext.sable$setTrackingSubLevel(null);
                } else {
                    double jumpSq = tracking.logicalPose().position().distanceSquared(tracking.lastPose().position());
                    if (jumpSq > 256.0 * 256.0) {
                        // при скачке больше 256 блоков выравниваем lastPose, иначе игрока выкинет дельтой
                        tracking.updateLastPose();
                    }
                }
            }
        }
    }

    @WrapOperation(
            method = "startRiding",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(DDDFF)V"
            )
    )
    private void ad_astranautics$bypassSableRidingTeleport(
            ServerGamePacketListenerImpl connection,
            double x, double y, double z, float yaw, float pitch,
            Operation<Void> original
    ) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        Entity vehicle = player.getVehicle();
        if (vehicle instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            // глушим пакет телепорта на координаты плота, иначе клиент улетит за 20 млн блоков и повиснет
            if (SpaceDiagnostics.isEnabled()) {
                SpaceDiagnostics.logSeatAction("MOUNT_SUPPRESS_TELEPORT", player.getScoreboardName(), vehicle, seat.ad_astranautics$getShipUuid(), "Successfully suppressed disruptive teleport packet on seat mount");
            }
            return;
        }
        if (vehicle != null && !ShipyardManager.isShipyardLevel(player.level())) {
            connection.teleport(x, y, z, yaw, pitch);
            return;
        }
        original.call(connection, x, y, z, yaw, pitch);
    }

    @Inject(method = "initMenu", at = @At("TAIL"))
    private void ad_astranautics$tagShipyardMenu(AbstractContainerMenu menu, CallbackInfo ci) {
        ShipyardContext.Context ctx = ShipyardContext.get();
        if (ctx != null && ctx.hitResult() != null && menu instanceof ShipyardMenuExtension ext) {
            BlockPos pos = ctx.hitResult().getBlockPos();
            ServerPlayer player = (ServerPlayer) (Object) this;
            if (player.getServer() != null) {
                ServerSubLevel subLevel = ShipyardManager.getSubLevelForPlot(player.getServer(), pos);
                if (subLevel == null) {
                    subLevel = ShipyardManager.getShipForChunk(pos.getX() >> 4, pos.getZ() >> 4);
                }
                if (subLevel != null) {
                    ext.ad_astranautics$setShipContext(subLevel, pos);
                }
            }
        }
    }

    // ванильный stillValid проверяет дистанцию до верфи и сразу закрывает меню, проверяем через контекст корабля
    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;stillValid(Lnet/minecraft/world/entity/player/Player;)Z"
            )
    )
    private boolean ad_astranautics$wrapMenuStillValid(AbstractContainerMenu menu, Player player, Operation<Boolean> original) {
        boolean valid = original.call(menu, player);
        if (!valid && menu instanceof ShipyardMenuExtension ext) {
            ServerSubLevel subLevel = ext.ad_astranautics$getSubLevel();
            BlockPos pos = ext.ad_astranautics$getShipBlockPos();
            if (subLevel != null && !subLevel.isRemoved() && pos != null && subLevel.getLevel() == player.level() && player.getServer() != null) {
                ServerLevel shipyard = ShipyardManager.getShipyardLevel(player.getServer());
                if (shipyard != null && !shipyard.getBlockState(pos).isAir()) {
                    return player.canInteractWithBlock(pos, 4.0);
                }
            }
        }
        return valid;
    }
}


