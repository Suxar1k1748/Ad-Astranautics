package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SafeLog;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.storage.SubLevelOccupancySavedData;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Collection;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SubLevelContainer.class, remap = false)
public abstract class SubLevelContainerMixin implements SubLevelContainerBridge {

    @Shadow private Level level;
    @Shadow protected SubLevel[] subLevels;
    @Shadow private List<SubLevel> allSubLevels;
    @Shadow private Map<UUID, SubLevel> subLevelsByUUID;
    @Shadow private BitSet occupancy;
    @Shadow private List<SubLevelObserver> observers;

    @Shadow private int logSideLength;
    @Shadow private int logPlotSize;
    @Shadow private int originX;
    @Shadow private int originZ;

    @Shadow public abstract int getIndex(int x, int z);
    @Shadow private LevelPlot getLocalPlot(int x, int z) { return null; }

    // переводим глобальные координаты плота в локальный индекс сетки, иначе removeSubLevel промахнется
    @Inject(
            method = "removeSubLevel(Ldev/ryanhcode/sable/sublevel/SubLevel;Ldev/ryanhcode/sable/sublevel/storage/SubLevelRemovalReason;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$safeRemoveSubLevel(SubLevel subLevel, SubLevelRemovalReason reason, CallbackInfo ci) {
        if (subLevel != null && subLevel.getPlot() != null && subLevel.getPlot().plotPos != null) {
            int px = subLevel.getPlot().plotPos.x;
            int pz = subLevel.getPlot().plotPos.z;
            int lx = px >= this.originX ? px - this.originX : px;
            int lz = pz >= this.originZ ? pz - this.originZ : pz;
            int sideLength = 1 << this.logSideLength;
            if (lx >= 0 && lx < sideLength && lz >= 0 && lz < sideLength) {
                ((SubLevelContainer) (Object) this).removeSubLevel(lx, lz, reason);
                ci.cancel();
            }
        }
    }

    @Inject(
            method = "allocateSubLevel(Ljava/util/UUID;IILdev/ryanhcode/sable/companion/math/Pose3d;)Ldev/ryanhcode/sable/sublevel/SubLevel;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void ad_astranautics$safeAllocateSubLevel(
            UUID uuid, int x, int z, Pose3d pose,
            CallbackInfoReturnable<SubLevel> cir
    ) {
        if (uuid != null && this.subLevelsByUUID != null) {
            SubLevel existing = this.subLevelsByUUID.get(uuid);
            if (existing != null) {
                if (pose != null) {
                    existing.logicalPose().set((Pose3dc) pose);
                    existing.updateLastPose();
                }
                cir.setReturnValue(existing);
                return;
            }
            if (this.level != null && !this.level.isClientSide()) {
                ServerSubLevel liveOther = ShipyardManager.getShip(uuid);
                if (liveOther != null && !liveOther.isRemoved() && liveOther.getLevel() != this.level) {
                    cir.setReturnValue(liveOther);
                    return;
                }
            }
        }

        int sideLength = 1 << this.logSideLength;
        int safeX = (x >= 0 && x < sideLength) ? x : Math.floorMod(x >= 0 ? x : x + this.originX, sideLength);
        int safeZ = (z >= 0 && z < sideLength) ? z : Math.floorMod(z >= 0 ? z : z + this.originZ, sideLength);

        int targetIndex = this.getIndex(safeX, safeZ);
        // При десериализации с диска бит occupancy уже выставлен в savedData — проверяем только живые плоты в памяти
        boolean slotOccupied = (targetIndex >= 0 && targetIndex < this.subLevels.length
                && this.subLevels[targetIndex] != null)
                || this.getLocalPlot(safeX, safeZ) != null;
        if (slotOccupied) {
            SubLevel occupied = (targetIndex >= 0 && targetIndex < this.subLevels.length) ? this.subLevels[targetIndex] : null;
            if (occupied != null && occupied.getUniqueId().equals(uuid)) {
                if (pose != null) {
                    occupied.logicalPose().set((Pose3dc) pose);
                    occupied.updateLastPose();
                }
                cir.setReturnValue(occupied);
                return;
            }
            if (this.level != null && this.level.isClientSide()) {
                // на клиенте слот менять нельзя, пакеты завязаны на эти координаты, вытесняем старую запись
                try {
                    ((SubLevelContainer) (Object) this).removeSubLevel(safeX, safeZ, SubLevelRemovalReason.UNLOADED);
                } catch (RuntimeException e) {
                    SafeLog.caught("SubLevelContainer.evictClient", e);
                    if (targetIndex >= 0 && targetIndex < this.subLevels.length) {
                        this.subLevels[targetIndex] = null;
                        this.occupancy.clear(targetIndex);
                    }
                    if (occupied != null) {
                        this.allSubLevels.remove(occupied);
                        this.subLevelsByUUID.remove(occupied.getUniqueId());
                    }
                }
            } else {
                // на сервере при коллизии (включая делегированные плоты верфи) ищем первый реально свободный слот
                boolean found = false;
                for (int px = 0; px < sideLength; px++) {
                    for (int pz = 0; pz < sideLength; pz++) {
                        int idx = this.getIndex(px, pz);
                        if (!this.occupancy.get(idx)
                                && (idx >= this.subLevels.length || this.subLevels[idx] == null)
                                && this.getLocalPlot(px, pz) == null) {
                            safeX = px;
                            safeZ = pz;
                            found = true;
                            break;
                        }
                    }
                    if (found) break;
                }
            }
        }

        if (safeX != x || safeZ != z) {
            try {
                SubLevel subLevel = ((SubLevelContainer) (Object) this).allocateSubLevel(uuid, safeX, safeZ, pose);
                cir.setReturnValue(subLevel);
            } catch (RuntimeException e) {
                Sable.LOGGER.warn("Caught exception in safe allocateSubLevel: {}", e.getMessage());
            }
        }
    }

    // в игровых мирах возвращаем true только для занятых кораблями чанков, чтобы не ломать ванильную генерацию
    @Inject(method = "inBounds(II)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$smartInBounds(int x, int z, CallbackInfoReturnable<Boolean> cir) {
        if (ShipyardManager.isShipyardLevel(this.level)) {
            int plotX = (x >> this.logPlotSize) - this.originX;
            int plotZ = (z >> this.logPlotSize) - this.originZ;
            int sideLength = 1 << this.logSideLength;
            cir.setReturnValue(plotX >= 0 && plotX < sideLength && plotZ >= 0 && plotZ < sideLength);
            return;
        }

        // клиенту глобальный индекс верфи не светим
        if (this.level != null && !this.level.isClientSide() && ShipyardManager.isShipyardPlot(x, z)) {
            cir.setReturnValue(true);
            return;
        }

        int plotX = (x >> this.logPlotSize) - this.originX;
        int plotZ = (z >> this.logPlotSize) - this.originZ;
        int sideLength = 1 << this.logSideLength;
        if (plotX >= 0 && plotX < sideLength && plotZ >= 0 && plotZ < sideLength) {
            int index = this.getIndex(plotX, plotZ);
            if (index >= 0 && index < this.subLevels.length && this.subLevels[index] != null) {
                cir.setReturnValue(true);
                return;
            }
        }

        if (this.allSubLevels != null) {
            for (int i = 0; i < this.allSubLevels.size(); i++) {
                SubLevel s = this.allSubLevels.get(i);
                if (s != null && s.getPlot() != null && s.getPlot().contains(new ChunkPos(x, z))) {
                    cir.setReturnValue(true);
                    return;
                }
            }
        }

        cir.setReturnValue(false);
    }

    @Inject(method = "getLocalPlot", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$delegateShipyardLocalPlot(int x, int z, CallbackInfoReturnable<LevelPlot> cir) {
        if (cir.getReturnValue() != null) return;
        int sideLength = 1 << this.logSideLength;
        if (x < 0 || x >= sideLength || z < 0 || z >= sideLength) return;
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            boolean isShipyard = ShipyardManager.isShipyardLevel(sl);
            int chunkX = (x + this.originX) << this.logPlotSize;
            int chunkZ = (z + this.originZ) << this.logPlotSize;
            ServerSubLevel ship = ShipyardManager.getShipForChunk(chunkX, chunkZ);
            if (ship != null && ship.getPlot() != null && (isShipyard || ship.getLevel() == sl)) {
                cir.setReturnValue(ship.getPlot());
                return;
            }
            ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(sl.getServer());
            if (shipyardContainer != null && (Object) shipyardContainer != this) {
                LevelPlot candidate = shipyardContainer.getPlot(chunkX, chunkZ);
                if (candidate != null && (isShipyard || candidate.getSubLevel() == null || candidate.getSubLevel().getLevel() == sl)) {
                    cir.setReturnValue(candidate);
                }
            }
        }
    }

    @Inject(method = "getSubLevel(II)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$delegateShipyardSubLevel(int x, int z, CallbackInfoReturnable<SubLevel> cir) {
        if (cir.getReturnValue() != null) return;
        int sideLength = 1 << this.logSideLength;
        if (x < 0 || x >= sideLength || z < 0 || z >= sideLength) return;
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            boolean isShipyard = ShipyardManager.isShipyardLevel(sl);
            int chunkX = (x + this.originX) << this.logPlotSize;
            int chunkZ = (z + this.originZ) << this.logPlotSize;
            ServerSubLevel ship = ShipyardManager.getShipForChunk(chunkX, chunkZ);
            if (ship != null && (isShipyard || ship.getLevel() == sl)) {
                cir.setReturnValue(ship);
                return;
            }
            ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(sl.getServer());
            if (shipyardContainer != null && (Object) shipyardContainer != this) {
                SubLevel candidate = shipyardContainer.getSubLevel(x, z);
                if (candidate != null && (isShipyard || candidate.getLevel() == sl)) {
                    cir.setReturnValue(candidate);
                }
            }
        }
    }

    @Inject(method = "getSubLevel(Ljava/util/UUID;)Ldev/ryanhcode/sable/sublevel/SubLevel;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$delegateShipyardSubLevelByUUID(UUID uuid, CallbackInfoReturnable<SubLevel> cir) {
        if (cir.getReturnValue() != null || uuid == null) return;
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            boolean isShipyard = ShipyardManager.isShipyardLevel(sl);
            ServerSubLevel ship = ShipyardManager.getShip(uuid);
            if (ship != null && (isShipyard || ship.getLevel() == sl)) {
                cir.setReturnValue(ship);
                return;
            }
            ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(sl.getServer());
            if (shipyardContainer != null && (Object) shipyardContainer != this) {
                SubLevel candidate = shipyardContainer.getSubLevel(uuid);
                if (candidate != null && (isShipyard || candidate.getLevel() == sl)) {
                    cir.setReturnValue(candidate);
                }
            }
        }
    }

    @Inject(method = "getChunk(Lnet/minecraft/world/level/ChunkPos;)Lnet/minecraft/world/level/chunk/LevelChunk;", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$delegateShipyardChunk(ChunkPos pos, CallbackInfoReturnable<LevelChunk> cir) {
        if (cir.getReturnValue() != null) return;
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            ServerSubLevel ship = ShipyardManager.getShipForChunk(pos.x, pos.z);
            if (ship != null && ship.getPlot() != null) {
                LevelChunk chunk = ship.getPlot().getChunk(ship.getPlot().toLocal(pos));
                if (chunk != null) {
                    cir.setReturnValue(chunk);
                    return;
                }
            }
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(sl.getServer());
            if (shipyard != null && shipyard != sl) {
                ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(sl.getServer());
                if (shipyardContainer != null && (Object) shipyardContainer != this) {
                    LevelChunk sc = shipyardContainer.getChunk(pos);
                    if (sc != null) {
                        cir.setReturnValue(sc);
                        return;
                    }
                }
                LevelChunk sc = shipyard.getChunkSource().getChunkNow(pos.x, pos.z);
                if (sc != null) {
                    cir.setReturnValue(sc);
                }
            }
        }
    }

    @Inject(method = "getChunkHolder", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$delegateShipyardChunkHolder(ChunkPos pos, CallbackInfoReturnable<PlotChunkHolder> cir) {
        if (cir.getReturnValue() != null) return;
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            boolean isShipyard = ShipyardManager.isShipyardLevel(sl);
            ServerSubLevel ship = ShipyardManager.getShipForChunk(pos.x, pos.z);
            if (ship != null && ship.getPlot() != null && (isShipyard || ship.getLevel() == sl)) {
                PlotChunkHolder holder = ship.getPlot().getChunkHolder(ship.getPlot().toLocal(pos));
                if (holder != null) {
                    cir.setReturnValue(holder);
                    return;
                }
            }
            ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(sl.getServer());
            if (shipyardContainer != null && (Object) shipyardContainer != this && isShipyard) {
                cir.setReturnValue(shipyardContainer.getChunkHolder(pos));
            }
        }
    }

    @Inject(method = "getPlayersTracking", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$delegatePlayersTracking(ChunkPos chunkPos, CallbackInfoReturnable<List<ServerPlayer>> cir) {
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            ServerSubLevel ship = ShipyardManager.getShipForChunk(chunkPos.x, chunkPos.z);
            if (ship == null) {
                ship = ShipyardManager.getSubLevelForPlot(sl.getServer(), chunkPos.getWorldPosition());
            }
            if (ship != null && !ship.isRemoved()) {
                Collection<UUID> tracking = ship.getTrackingPlayers();
                PlayerList playerList = sl.getServer().getPlayerList();
                List<ServerPlayer> players = new ObjectArrayList<>(tracking.size());
                for (UUID uuid : tracking) {
                    ServerPlayer p = playerList.getPlayer(uuid);
                    if (p != null && !p.isRemoved() && p.level() == ship.getLevel()) {
                        players.add(p);
                    }
                }
                cir.setReturnValue(players);
            }
        }
    }

    @Unique
    private void ad_astranautics$notifyObserversRemoved(SubLevel subLevel, SubLevelRemovalReason reason, String site) {
        for (SubLevelObserver observer : this.observers) {
            try {
                observer.onSubLevelRemoved(subLevel, reason);
            } catch (RuntimeException e) {
                Sable.LOGGER.warn("Caught exception in {}: {}", site, e.getMessage());
            }
        }
    }

    @Unique
    private void ad_astranautics$notifyObserversAdded(SubLevel subLevel) {
        for (SubLevelObserver observer : this.observers) {
            try {
                observer.onSubLevelAdded(subLevel);
            } catch (RuntimeException e) {
                Sable.LOGGER.warn("Caught exception in SubLevelObserver.onSubLevelAdded: {}", e.getMessage());
            }
        }
    }

    @Unique
    private void ad_astranautics$markOccupancyDirty() {
        if (this.level instanceof ServerLevel sl) {
            SubLevelOccupancySavedData.getOrLoad(sl).setDirty();
        }
    }

    @Unique
    private void ad_astranautics$clearSlotReferences(ServerSubLevel subLevel) {
        boolean changed = false;
        for (int i = 0; i < this.subLevels.length; i++) {
            if (this.subLevels[i] == subLevel) {
                this.subLevels[i] = null;
                this.occupancy.clear(i);
                changed = true;
            }
        }
        this.allSubLevels.remove(subLevel);
        this.subLevelsByUUID.remove(subLevel.getUniqueId());
        if (changed) {
            ad_astranautics$markOccupancyDirty();
        }
    }

    @Override
    public void ad_astranautics$insertSubLevel(ServerSubLevel subLevel, int localX, int localZ) {
        if (subLevel == null) return;
        int sideLength = 1 << this.logSideLength;
        int index = -1;
        if (localX >= 0 && localX < sideLength && localZ >= 0 && localZ < sideLength) {
            index = this.getIndex(localX, localZ);
        } else {
            // если вылезли за сетку 128x128, ищем пустую ячейку или хешируем
            for (int i = 0; i < this.subLevels.length; i++) {
                if (this.subLevels[i] == null || this.subLevels[i] == subLevel) {
                    index = i;
                    break;
                }
            }
            if (index == -1) {
                index = Math.floorMod(localX + (localZ << this.logSideLength), this.subLevels.length);
            }
        }

        if (index >= 0 && index < this.subLevels.length) {
            SubLevel existing = this.subLevels[index];
            if (existing != null && existing != subLevel) {
                ad_astranautics$notifyObserversRemoved(existing, SubLevelRemovalReason.UNLOADED, "evicting existing SubLevel in insertSubLevel");
                this.allSubLevels.remove(existing);
                this.subLevelsByUUID.remove(existing.getUniqueId());
            }
            this.subLevels[index] = subLevel;
            this.occupancy.set(index);
            ad_astranautics$markOccupancyDirty();
        }

        if (!this.allSubLevels.contains(subLevel)) {
            this.allSubLevels.add(subLevel);
        }
        this.subLevelsByUUID.put(subLevel.getUniqueId(), subLevel);
        ad_astranautics$notifyObserversAdded(subLevel);
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            ShipyardManager.registerShip(subLevel);
            ShipyardManager.ensureShipChunksLoaded(sl.getServer(), subLevel);
        }
    }

    @Override
    public void ad_astranautics$extractSubLevel(ServerSubLevel subLevel, int localX, int localZ) {
        if (subLevel == null) return;
        ad_astranautics$notifyObserversRemoved(subLevel, SubLevelRemovalReason.UNLOADED, "SubLevelObserver.onSubLevelRemoved");
        ad_astranautics$clearSlotReferences(subLevel);
    }

    // убираем из списков мира но оставляем занятый слот сетки для верфи при смене измерения
    @Override
    public void ad_astranautics$detachKeepingOccupancy(ServerSubLevel subLevel) {
        if (subLevel == null) return;
        ad_astranautics$notifyObserversRemoved(subLevel, SubLevelRemovalReason.UNLOADED, "SubLevelObserver.onSubLevelRemoved");
        this.allSubLevels.remove(subLevel);
        this.subLevelsByUUID.remove(subLevel.getUniqueId());
    }

    @Override
    public void ad_astranautics$removeSubLevel(ServerSubLevel subLevel, int localX, int localZ) {
        if (subLevel == null) return;
        ad_astranautics$notifyObserversRemoved(subLevel, SubLevelRemovalReason.REMOVED, "SubLevelObserver.onSubLevelRemoved");
        try {
            subLevel.onRemove();
        } catch (RuntimeException e) {
            Sable.LOGGER.warn("Caught exception during subLevel.onRemove: {}", e.getMessage());
        }
        ad_astranautics$clearSlotReferences(subLevel);
    }

    @Override
    public SubLevel ad_astranautics$getSubLevel(UUID uuid) {
        if (uuid == null) return null;
        SubLevel s = this.subLevelsByUUID.get(uuid);
        if (s != null) return s;
        if (this.allSubLevels != null) {
            for (int i = 0; i < this.allSubLevels.size(); i++) {
                SubLevel candidate = this.allSubLevels.get(i);
                if (candidate != null && uuid.equals(candidate.getUniqueId())) {
                    return candidate;
                }
            }
        }
        return null;
    }

    // не удаляем живой корабль из-за временно битой массы, пока чанки верфи догружаются
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "processSubLevelRemovals",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/mass/MassData;isInvalid()Z")
    )
    private boolean ad_astranautics$guardInvalidMassRemoval(
            MassData massData,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original,
            @com.llamalad7.mixinextras.sugar.Local SubLevel subLevel
    ) {
        boolean invalid = original.call(massData);
        if (invalid && subLevel instanceof ServerSubLevel ssl) {
            if (!ShipyardLifecycleHelper.isDisassembling(ssl)) {
                if (ShipyardManager.getRegisteredShips().contains(ssl)) {
                    return false;
                }
            }
        }
        return invalid;
    }
}
