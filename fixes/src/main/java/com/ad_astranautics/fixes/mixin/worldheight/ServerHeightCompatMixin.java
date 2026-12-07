package com.ad_astranautics.fixes.mixin.worldheight;

import com.ad_astranautics.fixes.worldheight.SpaceWorldHeightCompat;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.progress.ChunkProgressListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// хук прямо перед createLevels, т.к. Tectonic/Lithostitched меняют высоту overworld после ServerAboutToStartEvent
@Mixin(MinecraftServer.class)
public abstract class ServerHeightCompatMixin {

    @Inject(method = "createLevels", at = @At("HEAD"), require = 0)
    private void ad_astranautics$alignSpaceHeightBeforeCreateLevels(
            ChunkProgressListener chunkProgressListener,
            CallbackInfo ci
    ) {
        SpaceWorldHeightCompat.alignSpaceDimensionType((MinecraftServer) (Object) this);
    }
}
