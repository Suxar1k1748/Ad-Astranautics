package com.ad_astranautics.fixes.mixin.c2me;

import com.ad_astranautics.fixes.c2me.C2meNoTickCompatHelper;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

@Pseudo
@Mixin(targets = "com.ishland.c2me.notickvd.common.PlayerNoTickLoader", remap = false)
public abstract class PlayerNoTickLoaderMixin {

    @Inject(method = "addSource(Lnet/minecraft/world/level/ChunkPos;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ad_astranautics$skipSpaceAddSource(ChunkPos pos, CallbackInfo ci) {
        if (C2meNoTickCompatHelper.isSpaceLoader(this)) {
            ci.cancel();
        }
    }

    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void ad_astranautics$skipSpaceTick(CallbackInfo ci) {
        if (C2meNoTickCompatHelper.isSpaceLoader(this)) {
            C2meNoTickCompatHelper.clearSpaceTicketsIfNeeded(this);
            ci.cancel();
        }
    }

    @Inject(method = "loadChunk(II)Ljava/util/concurrent/CompletableFuture;", at = @At("HEAD"), cancellable = true, require = 0)
    private void ad_astranautics$skipSpaceLoadChunk(int x, int z, CallbackInfoReturnable<CompletableFuture<Void>> cir) {
        if (C2meNoTickCompatHelper.isSpaceLoader(this)) {
            cir.setReturnValue(CompletableFuture.completedFuture(null));
        }
    }
}
