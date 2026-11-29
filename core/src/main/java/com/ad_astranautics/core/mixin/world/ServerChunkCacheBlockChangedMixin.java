package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerChunkCache.class, priority = 900)
public abstract class ServerChunkCacheBlockChangedMixin {

    @Shadow
    @Final
    ServerLevel level;

    // Приоритет 900 нужен чтобы перехватить вызов раньше Sable на 1000 и не словить UnsupportedOperationException на пустом плоту
    @Inject(method = "blockChanged", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$safeBlockChanged(BlockPos blockPos, CallbackInfo ci) {
        if (blockPos == null) {
            return;
        }
        int chunkX = blockPos.getX() >> 4;
        int chunkZ = blockPos.getZ() >> 4;
        if (ShipyardManager.isStoredInShipyard(this.level, chunkX, chunkZ)
                && this.level.getServer() != null && !ShipyardManager.isShipyardLevel(this.level)) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(this.level.getServer());
            if (shipyard != null && shipyard != this.level) {
                shipyard.getChunkSource().blockChanged(blockPos);
                ci.cancel();
                return;
            }
        }
        SubLevelContainer container = SubLevelContainer.getContainer(this.level);
        if (container != null && container.inBounds(chunkX, chunkZ)
                && container.getChunkHolder(new ChunkPos(chunkX, chunkZ)) == null) {
            ci.cancel();
        }
    }
}
