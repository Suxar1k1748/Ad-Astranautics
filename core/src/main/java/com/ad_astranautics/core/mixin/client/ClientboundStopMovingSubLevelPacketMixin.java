package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStopMovingSubLevelPacket;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientboundStopMovingSubLevelPacket.class, remap = false)
public abstract class ClientboundStopMovingSubLevelPacketMixin {

    // пакет остановки может прийти до появления или после удаления суб-уровня на клиенте
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$preventCrashOnMissingSubLevel(@Coerce Object context, CallbackInfo ci) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            ci.cancel();
            return;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            ci.cancel();
            return;
        }
        ClientboundStopMovingSubLevelPacket packet = (ClientboundStopMovingSubLevelPacket) (Object) this;
        SubLevel subLevel = container.getSubLevel(ChunkPos.getX(packet.plotCoordinate()), ChunkPos.getZ(packet.plotCoordinate()));
        if (subLevel == null) {
            ci.cancel();
        }
    }
}
