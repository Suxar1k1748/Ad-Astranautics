package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundStopTrackingSubLevelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientboundStopTrackingSubLevelPacket.class, remap = false)
public abstract class ClientboundStopTrackingSubLevelPacketMixin {

    // пакет может прилететь уже после выгрузки суб-уровня при смене измерения
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$silentIfAlreadyRemoved(@Coerce Object context, CallbackInfo ci) {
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
        ClientboundStopTrackingSubLevelPacket packet = (ClientboundStopTrackingSubLevelPacket) (Object) this;
        int chunkX = ChunkPos.getX(packet.plotCoordinate());
        int chunkZ = ChunkPos.getZ(packet.plotCoordinate());
        if (container.getSubLevel(chunkX, chunkZ) == null) {
            ci.cancel();
        }
    }
}
