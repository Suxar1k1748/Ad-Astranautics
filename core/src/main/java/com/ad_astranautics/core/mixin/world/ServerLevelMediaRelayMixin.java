package com.ad_astranautics.core.mixin.world;

import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMediaRelayMixin {

    @Unique
    @Nullable
    private static ServerLevel ad_astranautics$resolveActiveWorldRelay(ServerLevel self, BlockPos pos) {
        if (ShipyardManager.isShipyardPlot(pos)) {
            return null;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(self, null);
        return gameplayLevel != self ? gameplayLevel : null;
    }

    @Inject(
            method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$relayShipyardSound(
            Player player,
            double x,
            double y,
            double z,
            Holder<SoundEvent> sound,
            SoundSource source,
            float volume,
            float pitch,
            long seed,
            CallbackInfo ci
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            BlockPos pos = BlockPos.containing(x, y, z);
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel && gameplayLevel != self) {
                Vec3 worldPos = subLevel.logicalPose().transformPosition(new Vec3(x, y, z));
                gameplayLevel.playSeededSound(player, worldPos.x, worldPos.y, worldPos.z, sound, source, volume, pitch, seed);
                ci.cancel();
                return;
            }
            ServerLevel activeGameplay = ad_astranautics$resolveActiveWorldRelay(self, pos);
            if (activeGameplay != null && ShipyardContext.enterDelegation()) {
                try {
                    activeGameplay.playSeededSound(player, x, y, z, sound, source, volume, pitch, seed);
                    ci.cancel();
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
        }
    }

    @Inject(
            method = "sendParticles(Lnet/minecraft/core/particles/ParticleOptions;DDDIDDDD)I",
            at = @At("HEAD"),
            cancellable = true
    )
    private <T extends ParticleOptions> void ad_astranautics$relayShipyardParticles(
            T type,
            double x,
            double y,
            double z,
            int count,
            double xOffset,
            double yOffset,
            double zOffset,
            double speed,
            CallbackInfoReturnable<Integer> cir
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            BlockPos pos = BlockPos.containing(x, y, z);
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel && gameplayLevel != self) {
                Vec3 worldPos = subLevel.logicalPose().transformPosition(new Vec3(x, y, z));
                double outXOff = xOffset;
                double outYOff = yOffset;
                double outZOff = zOffset;
                if (count == 0) {
                    // при count == 0 оффсет задает вектор скорости, крутим его по ориентации корабля
                    Vector3d dir = new Vector3d(xOffset, yOffset, zOffset);
                    subLevel.logicalPose().orientation().transform(dir);
                    outXOff = dir.x;
                    outYOff = dir.y;
                    outZOff = dir.z;
                }
                int sent = gameplayLevel.sendParticles(type, worldPos.x, worldPos.y, worldPos.z, count, outXOff, outYOff, outZOff, speed);
                cir.setReturnValue(sent);
                return;
            }
            ServerLevel activeGameplay = ad_astranautics$resolveActiveWorldRelay(self, pos);
            if (activeGameplay != null && ShipyardContext.enterDelegation()) {
                try {
                    cir.setReturnValue(activeGameplay.sendParticles(type, x, y, z, count, xOffset, yOffset, zOffset, speed));
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
        }
    }

    @Inject(
            method = "levelEvent(Lnet/minecraft/world/entity/player/Player;ILnet/minecraft/core/BlockPos;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$relayShipyardLevelEvent(
            Player player,
            int type,
            BlockPos pos,
            int data,
            CallbackInfo ci
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel && gameplayLevel != self) {
                Vec3 worldPos = subLevel.logicalPose().transformPosition(Vec3.atCenterOf(pos));
                gameplayLevel.levelEvent(player, type, BlockPos.containing(worldPos), data);
                ci.cancel();
                return;
            }
            ServerLevel activeGameplay = ad_astranautics$resolveActiveWorldRelay(self, pos);
            if (activeGameplay != null && ShipyardContext.enterDelegation()) {
                try {
                    activeGameplay.levelEvent(player, type, pos, data);
                    ci.cancel();
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
        }
    }

    @Inject(
            method = "sendBlockUpdated",
            at = @At("HEAD")
    )
    private void ad_astranautics$relayShipyardBlockUpdate(
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            int flags,
            CallbackInfo ci
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel) {
                ClientboundBlockUpdatePacket packet = new ClientboundBlockUpdatePacket(pos, newState);
                BlockEntity be = self.getBlockEntity(pos);
                Packet<?> bePacket = (be != null) ? be.getUpdatePacket() : null;

                Set<ServerPlayer> targetPlayers = new HashSet<>();
                MinecraftServer srv = gameplayLevel.getServer();
                if (srv == null) return;
                PlayerList playerList = srv.getPlayerList();
                if (playerList != null) {
                    for (UUID uuid : subLevel.getTrackingPlayers()) {
                        ServerPlayer p = playerList.getPlayer(uuid);
                        if (p != null && p.level() == gameplayLevel) {
                            targetPlayers.add(p);
                        }
                    }
                }
                Vec3 worldPos = subLevel.logicalPose().transformPosition(Vec3.atCenterOf(pos));
                double viewDist = (playerList != null ? playerList.getViewDistance() : 10) * 16.0 + 64.0;
                double rangeSq = viewDist * viewDist;
                for (ServerPlayer player : gameplayLevel.players()) {
                    if (player.distanceToSqr(worldPos) <= rangeSq) {
                        targetPlayers.add(player);
                    }
                }
                for (ServerPlayer player : targetPlayers) {
                    if (player.connection != null) {
                        player.connection.send(packet);
                        if (bePacket != null) {
                            player.connection.send(bePacket);
                        }
                    }
                }
            }
        }
    }

    @Inject(
            method = "blockEvent",
            at = @At("HEAD")
    )
    private void ad_astranautics$relayShipyardBlockEvent(
            BlockPos pos,
            Block block,
            int eventID,
            int eventParam,
            CallbackInfo ci
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel) {
                MinecraftServer srv = gameplayLevel.getServer();
                if (srv == null || srv.getPlayerList() == null) return;
                ClientboundBlockEventPacket packet =
                        new ClientboundBlockEventPacket(pos, block, eventID, eventParam);
                Vec3 worldPos = subLevel.logicalPose().transformPosition(Vec3.atCenterOf(pos));
                double viewDist = srv.getPlayerList().getViewDistance() * 16.0 + 64.0;
                double rangeSq = viewDist * viewDist;
                for (ServerPlayer player : gameplayLevel.players()) {
                    if (player.connection != null && (subLevel.getTrackingPlayers().contains(player.getUUID()) || player.distanceToSqr(worldPos) <= rangeSq)) {
                        player.connection.send(packet);
                    }
                }
            }
        }
    }

    private static final ThreadLocal<Boolean> IS_RELAYING_EXPLOSION = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> IS_RELAYING_GAME_EVENT = ThreadLocal.withInitial(() -> false);

    @Inject(
            method = "explode",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$relayShipyardExplosion(
            Entity source,
            DamageSource damageSource,
            ExplosionDamageCalculator damageCalculator,
            double x,
            double y,
            double z,
            float radius,
            boolean fire,
            Level.ExplosionInteraction interaction,
            ParticleOptions smallExplosionParticles,
            ParticleOptions largeExplosionParticles,
            Holder<SoundEvent> explosionSound,
            CallbackInfoReturnable<Explosion> cir
    ) {
        if (IS_RELAYING_EXPLOSION.get()) {
            return;
        }
        ServerLevel self = (ServerLevel) (Object) this;
        if (ShipyardManager.isShipyardLevel(self)) {
            BlockPos pos = BlockPos.containing(x, y, z);
            ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
            if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel && gameplayLevel != self) {
                Vec3 worldPos = subLevel.logicalPose().transformPosition(new Vec3(x, y, z));
                IS_RELAYING_EXPLOSION.set(true);
                try {
                    Explosion relayed = gameplayLevel.explode(
                            source, damageSource, damageCalculator,
                            worldPos.x, worldPos.y, worldPos.z,
                            radius, fire, interaction,
                            smallExplosionParticles, largeExplosionParticles, explosionSound
                    );
                    cir.setReturnValue(relayed);
                } finally {
                    IS_RELAYING_EXPLOSION.set(false);
                }
                return;
            }
            ServerLevel activeGameplay = ad_astranautics$resolveActiveWorldRelay(self, pos);
            if (activeGameplay != null) {
                IS_RELAYING_EXPLOSION.set(true);
                try {
                    cir.setReturnValue(activeGameplay.explode(
                            source, damageSource, damageCalculator,
                            x, y, z, radius, fire, interaction,
                            smallExplosionParticles, largeExplosionParticles, explosionSound
                    ));
                } finally {
                    IS_RELAYING_EXPLOSION.set(false);
                }
            }
        }
    }

    @Inject(
            method = "gameEvent",
            at = @At("HEAD")
    )
    private void ad_astranautics$relayShipyardGameEvent(
            Holder<GameEvent> event,
            Vec3 position,
            GameEvent.Context context,
            CallbackInfo ci
    ) {
        if (IS_RELAYING_GAME_EVENT.get()) {
            return;
        }

        IS_RELAYING_GAME_EVENT.set(true);
        try {
            ServerLevel self = (ServerLevel) (Object) this;
            if (ShipyardManager.isShipyardLevel(self)) {
                BlockPos pos = BlockPos.containing(position);
                ServerSubLevel subLevel = ShipyardManager.resolveSubLevel(self.getServer(), pos);
                if (subLevel != null && !subLevel.isRemoved() && subLevel.getLevel() instanceof ServerLevel gameplayLevel && gameplayLevel != self) {
                    Vec3 worldPos = subLevel.logicalPose().transformPosition(position);
                    gameplayLevel.gameEvent(event, worldPos, context);
                    return;
                }
                ServerLevel activeGameplay = ad_astranautics$resolveActiveWorldRelay(self, pos);
                if (activeGameplay != null) {
                    activeGameplay.gameEvent(event, position, context);
                }
            } else {
                // прокидываем вибрации обратно на верфь, чтобы скалк-сенсоры на корабле их ловили
                ServerLevel shipyard = ShipyardManager.getShipyardLevel(self.getServer());
                if (shipyard != null) {
                    for (ServerSubLevel subLevel : ShipyardManager.getRegisteredShips()) {
                        if (subLevel.getLevel() == self && !subLevel.isRemoved() && subLevel.getPlot() != null && subLevel.getPlot().getBoundingBox() != null) {
                            Vec3 localPos = subLevel.logicalPose().transformPositionInverse(position);
                            if (subLevel.getPlot().getBoundingBox().toAABB().inflate(24.0).contains(localPos)) {
                                shipyard.gameEvent(event, localPos, context);
                            }
                        }
                    }
                }
            }
        } finally {
            IS_RELAYING_GAME_EVENT.set(false);
        }
    }
}
