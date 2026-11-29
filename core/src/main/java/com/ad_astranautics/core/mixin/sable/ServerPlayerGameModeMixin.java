// Паттерны работы с блоками между измерениями адаптированы из Immersive Portals, Copyright qouteall, Apache License 2.0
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.UUID;

@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {

    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;
    @Shadow private boolean hasDelayedDestroy;
    @Shadow private boolean isDestroyingBlock;

    // запоминаем уровень верфи на время ломания блока между тиками
    @Unique
    private ServerLevel ad_astranautics$destroyPosLevel;

    @Unique
    private ServerLevel ad_astranautics$getActualLevel() {
        ServerLevel redirected = ShipyardContext.getActualLevel();
        if (redirected != null) {
            return redirected;
        }
        if ((this.isDestroyingBlock || this.hasDelayedDestroy) && this.ad_astranautics$destroyPosLevel != null) {
            return this.ad_astranautics$destroyPosLevel;
        }
        return this.level;
    }

    @Redirect(
            method = {
                    "incrementDestroyProgress",
                    "handleBlockBreakAction",
                    "destroyAndAck",
                    "destroyBlock",
                    "removeBlock"
            },
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/server/level/ServerPlayerGameMode;level:Lnet/minecraft/server/level/ServerLevel;"
            )
    )
    private ServerLevel ad_astranautics$redirectGetLevel(ServerPlayerGameMode instance) {
        return ad_astranautics$getActualLevel();
    }

    @Redirect(
            method = {
                    "incrementDestroyProgress",
                    "handleBlockBreakAction"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;level()Lnet/minecraft/world/level/Level;"
            )
    )
    private Level ad_astranautics$redirectPlayerLevel(ServerPlayer instance) {
        return ad_astranautics$getActualLevel();
    }

    @Redirect(
            method = "useItemOn",
            at = @At(
                    value = "NEW",
                    target = "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/item/context/UseOnContext;"
            )
    )
    private UseOnContext ad_astranautics$redirectNewUseOnContext(Player player, InteractionHand hand, BlockHitResult hitResult) {
        return new UseOnContext(
                ad_astranautics$getActualLevel(),
                player,
                hand,
                player.getItemInHand(hand),
                hitResult
        );
    }

    @WrapOperation(
            method = "handleBlockBreakAction",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerPlayer;canInteractWithBlock(Lnet/minecraft/core/BlockPos;D)Z"
            )
    )
    private boolean ad_astranautics$validateReachInBreak(ServerPlayer instance, BlockPos pos, double dist, Operation<Boolean> original) {
        if (ShipyardContext.getActualLevel() != null || ShipyardManager.isShipyardPlot(pos)) {
            return instance.canInteractWithBlock(pos, dist);
        }
        return original.call(instance, pos, dist);
    }

    @Inject(
            method = "handleBlockBreakAction",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.PUTFIELD,
                    target = "Lnet/minecraft/server/level/ServerPlayerGameMode;destroyPos:Lnet/minecraft/core/BlockPos;"
            )
    )
    private void ad_astranautics$onSetDestroyPos(BlockPos pos, ServerboundPlayerActionPacket.Action action, Direction face, int maxBuildHeight, int sequence, CallbackInfo ci) {
        this.ad_astranautics$destroyPosLevel = ad_astranautics$getActualLevel();
    }

    @Inject(
            method = "handleBlockBreakAction",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.PUTFIELD,
                    target = "Lnet/minecraft/server/level/ServerPlayerGameMode;delayedDestroyPos:Lnet/minecraft/core/BlockPos;"
            )
    )
    private void ad_astranautics$onSetDelayedDestroyPos(BlockPos pos, ServerboundPlayerActionPacket.Action action, Direction face, int maxBuildHeight, int sequence, CallbackInfo ci) {
        this.ad_astranautics$destroyPosLevel = ad_astranautics$getActualLevel();
    }

    @Redirect(
            method = "tick",
            at = @At(
                    value = "FIELD",
                    opcode = Opcodes.GETFIELD,
                    target = "Lnet/minecraft/server/level/ServerPlayerGameMode;level:Lnet/minecraft/server/level/ServerLevel;"
            )
    )
    private ServerLevel ad_astranautics$redirectLevelOnTick(ServerPlayerGameMode instance) {
        if (this.ad_astranautics$destroyPosLevel != null) {
            return this.ad_astranautics$destroyPosLevel;
        }
        return this.level;
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void ad_astranautics$onTickEnd(CallbackInfo ci) {
        if (!this.hasDelayedDestroy && !this.isDestroyingBlock) {
            this.ad_astranautics$destroyPosLevel = null;
        }
    }

    // шлем апдейт сломанного блока всем наблюдателям корабля, иначе на клиентах остаются призраки
    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void ad_astranautics$syncShipyardBlockUpdate(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && ShipyardManager.isShipyardPlot(pos)) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(this.player.server);
            if (shipyard != null) {
                ClientboundBlockUpdatePacket packet = new ClientboundBlockUpdatePacket(shipyard, pos);
                this.player.connection.send(packet);
                ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(this.player.server, pos);
                if (ship != null) {
                    for (UUID uuid : ship.getTrackingPlayers()) {
                        if (!uuid.equals(this.player.getGameProfile().getId())) {
                            ServerPlayer otherPlayer = this.player.server.getPlayerList().getPlayer(uuid);
                            if (otherPlayer != null) {
                                otherPlayer.connection.send(packet);
                            }
                        }
                    }
                }
            }
        }
    }
}
