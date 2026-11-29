package com.ad_astranautics.core.mixin.network;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.neoforged.neoforge.network.handling.ServerPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Supplier;

/**
 * Пробрасывает активный ShipyardContext из сетевого потока обработки CustomPacketPayload в основной поток сервера.
 */
@Mixin(value = ServerPayloadContext.class, remap = false)
public class ServerPayloadContextMixin {

    @ModifyVariable(
            method = "enqueueWork(Ljava/lang/Runnable;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Runnable ad_astranautics$wrapEnqueuedRunnable(Runnable task) {
        ShipyardContext.Context capturedContext = ShipyardContext.get();
        ServerSubLevel capturedShip = ShipyardContext.getActiveShip();
        if (capturedContext == null && capturedShip == null) {
            return task;
        }
        return () -> ShipyardContext.withCapturedContext(capturedContext, capturedShip, task);
    }

    @ModifyVariable(
            method = "enqueueWork(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"),
            argsOnly = true
    )
    private <T> Supplier<T> ad_astranautics$wrapEnqueuedSupplier(Supplier<T> task) {
        ShipyardContext.Context capturedContext = ShipyardContext.get();
        ServerSubLevel capturedShip = ShipyardContext.getActiveShip();
        if (capturedContext == null && capturedShip == null) {
            return task;
        }
        return () -> ShipyardContext.withCapturedContext(capturedContext, capturedShip, task);
    }
}
