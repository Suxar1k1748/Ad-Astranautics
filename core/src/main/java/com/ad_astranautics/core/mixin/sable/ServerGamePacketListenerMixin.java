// Паттерны межмерных пакетов адаптированы из Immersive Portals, Copyright qouteall, Apache License 2.0
package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.util.SpaceUtil;
import java.util.UUID;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMixin {

    @Shadow public ServerPlayer player;

    // на быстрых кораблях в космосе серверная проверка коллизий ложно откидывает игрока назад
    @Inject(
            method = "isPlayerCollidingWithAnythingNew",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$noCollisionInSpace(
            LevelReader levelReader,
            AABB aabb,
            double x,
            double y,
            double z,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (this.player != null && SpaceUtil.isSpaceLevel(this.player.serverLevel())) {
            cir.setReturnValue(false);
        }
    }

    @WrapOperation(
            method = "handlePlayerAction",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayerGameMode;handleBlockBreakAction(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V"
            )
    )
    private void ad_astranautics$wrapHandleBlockBreakAction(
            ServerPlayerGameMode instance,
            BlockPos pos,
            ServerboundPlayerActionPacket.Action action,
            Direction dir,
            int maxBuildHeight,
            int seq,
            Operation<Void> original
    ) {
        if (ShipyardManager.isShipyardPlot(pos)) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(this.player.server);
            if (shipyard != null) {
                ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(this.player.server, pos);
                ShipyardContext.withShipRedirect(shipyard, ship, null, () -> {
                    original.call(instance, pos, action, dir, shipyard.getMaxBuildHeight(), seq);
                });
                return;
            }
        }
        original.call(instance, pos, action, dir, maxBuildHeight, seq);
    }

    @WrapOperation(
            method = "handleUseItemOn",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"
            )
    )
    private boolean ad_astranautics$wrapCanInteractInUseItemOn(ServerPlayer player, BlockPos pos, double dist, Operation<Boolean> original) {
        if (ShipyardManager.isShipyardPlot(pos) || SpaceUtil.isSablePlotChunk(player.level(), pos)) {
            return player.canInteractWithBlock(pos, dist);
        }
        if (SpaceUtil.isSpaceLevel(player.level())) {
            // в космосе вне плота строить нельзя
            return false;
        }
        return original.call(player, pos, dist);
    }

    @WrapOperation(
            method = "handleUseItemOn",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItemOn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"
            )
    )
    private InteractionResult ad_astranautics$wrapUseItemOn(
            ServerPlayerGameMode instance,
            ServerPlayer player,
            Level level,
            ItemStack stack,
            InteractionHand hand,
            BlockHitResult hitResult,
            Operation<InteractionResult> original
    ) {
        BlockPos pos = hitResult.getBlockPos();
        if (ShipyardManager.isShipyardPlot(pos)) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(this.player.server);
            if (shipyard != null) {
                ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(this.player.server, pos);
                return ShipyardContext.withShipRedirect(shipyard, ship, hitResult, () -> {
                    InteractionResult result = original.call(instance, player, shipyard, stack, hand, hitResult);
                    Direction dir = hitResult.getDirection();
                    BlockPos placedPos = pos.relative(dir);

                    // вручную досылаем апдейты кликнутого и нового блока, ваниль сама в верфь не синхронизирует
                    ClientboundBlockUpdatePacket packetPos = new ClientboundBlockUpdatePacket(shipyard, pos);
                    player.connection.send(packetPos);
                    BlockEntity bePos = shipyard.getBlockEntity(pos);
                    Packet<?> pktPos = bePos != null ? bePos.getUpdatePacket() : null;
                    if (pktPos != null) player.connection.send(pktPos);

                    ClientboundBlockUpdatePacket packetPlaced = null;
                    Packet<?> pktPlaced = null;
                    if (placedPos.getY() >= shipyard.getMinBuildHeight() && placedPos.getY() < shipyard.getMaxBuildHeight()) {
                        packetPlaced = new ClientboundBlockUpdatePacket(shipyard, placedPos);
                        player.connection.send(packetPlaced);
                        BlockEntity bePlaced = shipyard.getBlockEntity(placedPos);
                        if (bePlaced != null) {
                            pktPlaced = bePlaced.getUpdatePacket();
                            if (pktPlaced != null) player.connection.send(pktPlaced);
                        }
                        if (result.consumesAction()) {
                            shipyard.updateNeighborsAt(placedPos, shipyard.getBlockState(placedPos).getBlock());
                        }
                    }
                    if (result.consumesAction()) {
                        shipyard.updateNeighborsAt(pos, shipyard.getBlockState(pos).getBlock());
                    }

                    if (ship != null) {
                        for (UUID uuid : ship.getTrackingPlayers()) {
                            if (!uuid.equals(this.player.getGameProfile().getId())) {
                                ServerPlayer other = this.player.server.getPlayerList().getPlayer(uuid);
                                if (other != null) {
                                    other.connection.send(packetPos);
                                    if (pktPos != null) other.connection.send(pktPos);
                                    if (packetPlaced != null) {
                                        other.connection.send(packetPlaced);
                                        if (pktPlaced != null) other.connection.send(pktPlaced);
                                    }
                                }
                            }
                        }
                    }
                    return result;
                });
            }
        }
        return original.call(instance, player, level, stack, hand, hitResult);
    }
}
