package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.server.ShipTeleportHandler;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import com.ad_astranautics.core.util.SpaceUtil;

@Mixin(value = ServerSubLevelContainer.class, remap = false)
public abstract class ServerSubLevelContainerMixin {

    private static final long ARRIVAL_FORCE_LOAD_TICKS = 200L;

    // в космосе держим все корабли загруженными, а на планетах держим 200 тиков после прилета чтобы не словить Plot already exists
    @Inject(method = "collectForceLoadedSubLevels", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$forceLoadSpaceSubLevels(CallbackInfoReturnable<Collection<ServerSubLevel>> cir) {
        ServerSubLevelContainer container = (ServerSubLevelContainer) (Object) this;
        ServerLevel level = container.getLevel();
        if (SpaceUtil.isSpaceLevel(level)) {
            Collection<ServerSubLevel> original = cir.getReturnValue();
            ObjectOpenHashSet<ServerSubLevel> set = new ObjectOpenHashSet<>(original);
            set.addAll(container.getAllSubLevels());
            cir.setReturnValue(set);
            return;
        }

        ObjectOpenHashSet<ServerSubLevel> extra = null;
        long now = level.getGameTime();
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl.isRemoved()) continue;
            boolean keep = ShipTeleportHandler.isRecentlyTeleported(ssl.getUniqueId(), now, ARRIVAL_FORCE_LOAD_TICKS);
            if (!keep) {
                for (ServerPlayer sp : level.players()) {
                    if (ShipTeleportHandler.isPlayerOnShip(sp, ssl)) { keep = true; break; }
                }
            }
            if (keep) {
                if (extra == null) extra = new ObjectOpenHashSet<>(cir.getReturnValue());
                extra.add(ssl);
            }
        }
        if (extra != null) cir.setReturnValue(extra);
    }
}
