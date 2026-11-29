package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Mixin(value = ChunkMap.class, priority = 900)
public abstract class ChunkMapPlayersMixin {

    @Shadow @Final ServerLevel level;

    // приоритет 900 чтобы опередить Sable и отдавать игроков из мира корабля, иначе пакеты блоков и света в верфи потеряются
    @Inject(method = "getPlayers", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$resolveShipyardTrackingPlayers(ChunkPos pos, boolean boundaryOnly, CallbackInfoReturnable<List<ServerPlayer>> cir) {
        if (!ShipyardManager.isShipyardLevel(this.level)) {
            return;
        }
        cir.setReturnValue(ad_astranautics$collectTrackingPlayers(this.level, pos));
    }

    @Unique
    private static List<ServerPlayer> ad_astranautics$collectTrackingPlayers(ServerLevel shipyard, ChunkPos pos) {
        MinecraftServer server = shipyard.getServer();
        if (server == null) {
            return List.of();
        }
        ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(server, pos.getWorldPosition());
        if (ship == null) {
            ship = ShipyardManager.getShipForChunk(pos.x, pos.z);
        }
        if (ship == null || ship.isRemoved()) {
            return List.of();
        }
        var trackingIds = ship.getTrackingPlayers();
        if (trackingIds.isEmpty()) {
            return List.of();
        }
        List<ServerPlayer> result = new ArrayList<>(trackingIds.size());
        for (UUID uuid : trackingIds) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null && !player.isRemoved() && player.level() == ship.getLevel()) {
                result.add(player);
            }
        }
        return result;
    }
}
