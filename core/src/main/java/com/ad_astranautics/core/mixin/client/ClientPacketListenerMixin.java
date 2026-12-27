package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.ClientAtmosphereEvents;
import com.ad_astranautics.core.client.ShipSeatCameraState;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.simulated_team.simulated.SimulatedClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {

    @Inject(method = "handleRespawn", at = @At("HEAD"))
    private void ad_astranautics$onRespawn(ClientboundRespawnPacket pPacket, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return;
        ClientLevel level = mc.level;
        if (level == null) return;
        ResourceKey<Level> from = level.dimension();
        ResourceKey<Level> to = pPacket.commonPlayerSpawnInfo().dimension();
        boolean fromSpace = SpaceUtil.SPACE.equals(from);
        boolean toSpace = SpaceUtil.SPACE.equals(to);
        // перелет в космос или обратно делаем бесшовным, без экрана загрузки и скачка камеры
        boolean seamless = !from.equals(to) && (fromSpace || toSpace);
        ClientAtmosphereEvents.isSeamlessTransition = seamless;
        if (!from.equals(to)) {
            ShipSeatCameraState.beginDimensionTransition();
            if (SimulatedClient.PHYSICS_STAFF_CLIENT_HANDLER != null) {
                ((PhysicsStaffClientHandlerAccessor) (Object) SimulatedClient.PHYSICS_STAFF_CLIENT_HANDLER).ad_astranautics$reset();
            }
        }
    }

    // снимаем заморозку от sable, иначе после смены измерения игрок может остаться залоченным
    @Inject(method = "handleRespawn", at = @At("TAIL"))
    private void ad_astranautics$onRespawnTail(ClientboundRespawnPacket pPacket, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return;
        ClientAtmosphereEvents.isSeamlessTransition = false;
        LocalPlayer player = mc.player;
        if (player instanceof PlayerFreezeExtension freezeExt) {
            freezeExt.sable$freezeTo(null, null);
        }
    }

    // свет для плотов sable прогоняем сразу, иначе меш корабля пересоберется до обновления слоев
    @WrapOperation(
            method = "handleLightUpdatePacket",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/ClientLevel;queueLightUpdate(Ljava/lang/Runnable;)V"
            )
    )
    private void ad_astranautics$applyPlotLightUpdateImmediately(
            ClientLevel clientLevel,
            Runnable task,
            Operation<Void> original,
            @Local(argsOnly = true) ClientboundLightUpdatePacket packet
    ) {
        if (clientLevel != null && packet != null) {
            ClientSubLevelContainer container = SubLevelContainer.getContainer(clientLevel);
            if (container != null && container.inBounds(packet.getX(), packet.getZ())) {
                task.run();
                clientLevel.getLightEngine().runLightUpdates();
                return;
            }
        }
        original.call(clientLevel, task);
    }
}
