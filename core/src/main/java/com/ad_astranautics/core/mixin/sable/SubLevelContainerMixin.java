package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.sable.plot.DirectPlotMigrator;
import com.ad_astranautics.core.sable.plot.SharedPlotOccupancy;
import com.ad_astranautics.core.util.SafeLog;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mixin(value = SubLevelContainer.class, remap = false)
public abstract class SubLevelContainerMixin implements SubLevelContainerBridge {

    @Shadow private Level level;
    @Shadow protected SubLevel[] subLevels;
    @Shadow private List<SubLevel> allSubLevels;
    @Shadow private Map<UUID, SubLevel> subLevelsByUUID;
    @Shadow private BitSet occupancy;

    @Shadow private int logSideLength;
    @Shadow private int logPlotSize;
    @Shadow private int originX;
    @Shadow private int originZ;

    @Shadow public abstract int getIndex(int x, int z);
    @Shadow private LevelPlot getLocalPlot(int x, int z) { return null; }

    // при выборе свободного слота учитываем глобальную карту занятости всех измерений
    @WrapOperation(
            method = "getFirstEmptyPlot",
            at = @At(value = "INVOKE", target = "Ljava/util/BitSet;get(I)Z")
    )
    private boolean ad_astranautics$checkGlobalOccupancyOnAllocate(
            BitSet localOccupancy,
            int index,
            Operation<Boolean> original
    ) {
        boolean localUsed = original.call(localOccupancy, index);
        if (localUsed) {
            return true;
        }
        if (this.level != null && !this.level.isClientSide()) {
            return SharedPlotOccupancy.isOccupied(index);
        }
        return false;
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
        }

        int sideLength = 1 << this.logSideLength;
        int safeX = (x >= 0 && x < sideLength) ? x : Math.floorMod(x >= 0 ? x : x + this.originX, sideLength);
        int safeZ = (z >= 0 && z < sideLength) ? z : Math.floorMod(z >= 0 ? z : z + this.originZ, sideLength);

        int targetIndex = this.getIndex(safeX, safeZ);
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
                // на клиенте слот менять нельзя, т.к. пакеты привязаны к координатам, поэтому вытесняем старую запись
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
                boolean found = false;
                for (int px = 0; px < sideLength; px++) {
                    for (int pz = 0; pz < sideLength; pz++) {
                        int idx = this.getIndex(px, pz);
                        if (!this.occupancy.get(idx)
                                && !SharedPlotOccupancy.isOccupied(idx)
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

    @Inject(
            method = "allocateSubLevel(Ljava/util/UUID;IILdev/ryanhcode/sable/companion/math/Pose3d;)Ldev/ryanhcode/sable/sublevel/SubLevel;",
            at = @At("RETURN")
    )
    private void ad_astranautics$markGlobalOccupancyOnAllocate(
            UUID uuid, int x, int z, Pose3d pose,
            CallbackInfoReturnable<SubLevel> cir
    ) {
        if (this.level instanceof ServerLevel sl && sl.getServer() != null && cir.getReturnValue() != null) {
            int sideLength = 1 << this.logSideLength;
            if (x >= 0 && x < sideLength && z >= 0 && z < sideLength) {
                SharedPlotOccupancy.markOccupied(sl.getServer(), this.getIndex(x, z));
            }
        }
    }

    // при удалении для межмерной миграции не чистим глобальный слот, корабль остается на нем в целевом мире
    @WrapOperation(
            method = "removeSubLevel(IILdev/ryanhcode/sable/sublevel/storage/SubLevelRemovalReason;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/BitSet;clear(I)V")
    )
    private void ad_astranautics$syncGlobalOccupancyOnRemove(
            BitSet localOccupancy,
            int index,
            Operation<Void> original,
            int x,
            int z,
            SubLevelRemovalReason reason,
            @com.llamalad7.mixinextras.sugar.Local SubLevel removedSubLevel
    ) {
        original.call(localOccupancy, index);
        if (this.level instanceof ServerLevel sl && sl.getServer() != null) {
            boolean migrating = removedSubLevel instanceof ServerSubLevel ssl && DirectPlotMigrator.isMigratingRemoval(ssl);
            if (!migrating) {
                SharedPlotOccupancy.clearOccupied(sl.getServer(), index);
            }
        }
    }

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

    // возвращаем true только для реально занятых кораблями чанков, чтобы в космосе не триггерить пустые чанки
    @Inject(method = "inBounds(II)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$smartInBounds(int x, int z, CallbackInfoReturnable<Boolean> cir) {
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
                LevelPlot plot = s != null ? s.getPlot() : null;
                if (plot != null && plot.plotPos != null && plot instanceof LevelPlotAccessor plotAccessor) {
                    int logSize = plotAccessor.ad_astranautics$getLogSize();
                    if ((x >> logSize) == plot.plotPos.x && (z >> logSize) == plot.plotPos.z) {
                        cir.setReturnValue(true);
                        return;
                    }
                }
            }
        }

        cir.setReturnValue(false);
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

    // не удаляем активный корабль при переходной ошибке массы во время миграции/сборки
    @WrapOperation(
            method = "processSubLevelRemovals",
            at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/mass/MassData;isInvalid()Z")
    )
    private boolean ad_astranautics$guardInvalidMassRemoval(
            MassData massData,
            Operation<Boolean> original,
            @com.llamalad7.mixinextras.sugar.Local SubLevel subLevel
    ) {
        boolean invalid = original.call(massData);
        if (invalid && subLevel instanceof ServerSubLevel ssl && DirectPlotMigrator.isMigratingRemoval(ssl)) {
            return false;
        }
        return invalid;
    }
}
