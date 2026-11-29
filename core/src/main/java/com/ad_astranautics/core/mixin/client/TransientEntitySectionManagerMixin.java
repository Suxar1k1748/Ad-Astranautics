package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.space.ChunklessEntities;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TransientEntitySectionManager.class)
public abstract class TransientEntitySectionManagerMixin implements ChunklessEntities.ClientManager {

    @Shadow @Final @Mutable private LongSet tickingChunks;

    // в космосе держим все секции тикающими даже без загруженных чанков, чтобы не ломалась анимация
    @Override
    public void ad_astranautics$tickWithoutChunks() {
        this.tickingChunks = new ChunklessEntities.AllChunks();
    }

    @Inject(method = "stopTicking", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$keepTickingInSpace(ChunkPos pos, CallbackInfo ci) {
        if (this.tickingChunks instanceof ChunklessEntities.AllChunks) ci.cancel();
    }
}
