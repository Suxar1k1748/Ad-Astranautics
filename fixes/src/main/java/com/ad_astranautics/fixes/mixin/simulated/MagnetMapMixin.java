package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.redstone_magnet.MagnetConsumer;
import dev.simulated_team.simulated.content.blocks.redstone_magnet.MagnetMap;
import dev.simulated_team.simulated.content.blocks.redstone_magnet.MagnetPair;
import dev.simulated_team.simulated.content.blocks.redstone_magnet.MagnetPairIdentifier;
import dev.simulated_team.simulated.content.blocks.redstone_magnet.SimMagnet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import dev.simulated_team.simulated.util.SimMovementContext;
import java.util.ArrayList;
import java.util.List;

@Mixin(value = MagnetMap.class, remap = false)
public abstract class MagnetMapMixin<T extends BlockEntity & SimMagnet> {

    @Shadow @Final public Map<LevelAccessor, Map<SectionPos, HashSet<BlockPos>>> magnetMap;
    @Shadow @Final public Map<LevelAccessor, Map<MagnetPairIdentifier, MagnetPair<T>>> pairMap;

    @Unique
    private static LevelAccessor ad_astranautics$resolveEffectiveLevel(LevelAccessor level, BlockPos pos) {
        if (level instanceof ServerLevel serverLevel && ShipyardManager.isShipyardLevel(serverLevel)) {
            ServerSubLevel subLevel = ShipyardManager.getSubLevelForPlot(serverLevel.getServer(), pos);
            if (subLevel == null) {
                subLevel = ShipyardManager.getShipForChunk(pos.getX() >> 4, pos.getZ() >> 4);
            }
            if (subLevel != null && subLevel.getLevel() != null) {
                return subLevel.getLevel();
            }
        }
        return level;
    }

    @Inject(method = "addMagnet", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$canonicalizeAddMagnet(LevelAccessor level, SectionPos sectionPos, BlockPos pos, CallbackInfo ci) {
        LevelAccessor canonical = ad_astranautics$resolveEffectiveLevel(level, pos);
        if (canonical != level) {
            this.magnetMap.putIfAbsent(canonical, new HashMap<>());
            Map<SectionPos, HashSet<BlockPos>> levelMap = this.magnetMap.get(canonical);
            levelMap.putIfAbsent(sectionPos, new HashSet<>());
            levelMap.get(sectionPos).add(pos);
            ci.cancel();
        }
    }

    @Inject(method = "removeMagnet", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$canonicalizeRemoveMagnet(LevelAccessor level, SectionPos sectionPos, BlockPos pos, CallbackInfo ci) {
        LevelAccessor canonical = ad_astranautics$resolveEffectiveLevel(level, pos);
        if (canonical != level) {
            boolean removed = ad_astranautics$removeFromLevelMap(canonical, sectionPos, pos);
            if (!removed) {
                for (LevelAccessor key : new ArrayList<>(this.magnetMap.keySet())) {
                    if (key != canonical && ad_astranautics$removeFromLevelMap(key, sectionPos, pos)) {
                        break;
                    }
                }
            }
            ci.cancel();
        }
    }

    @Unique
    private boolean ad_astranautics$removeFromLevelMap(LevelAccessor key, SectionPos sectionPos, BlockPos pos) {
        Map<SectionPos, HashSet<BlockPos>> levelMap = this.magnetMap.get(key);
        if (levelMap == null) return false;
        HashSet<BlockPos> posSet = levelMap.get(sectionPos);
        if (posSet == null || !posSet.remove(pos)) return false;
        if (posSet.isEmpty()) {
            levelMap.remove(sectionPos);
            if (levelMap.isEmpty()) {
                this.magnetMap.remove(key);
            }
        }
        return true;
    }

    @Inject(method = "tryAddPair", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$canonicalizeTryAddPair(Level level, BlockPos pos1, BlockPos pos2, MagnetConsumer<T> consumer, CallbackInfoReturnable<MagnetPair<T>> cir) {
        LevelAccessor canonical = ad_astranautics$resolveEffectiveLevel(level, pos1);
        if (canonical instanceof Level canonicalLevel && canonicalLevel != level) {
            this.pairMap.putIfAbsent(canonicalLevel, new HashMap<>());
            Map<MagnetPairIdentifier, MagnetPair<T>> levelMap = this.pairMap.get(canonicalLevel);
            MagnetPairIdentifier id = new MagnetPairIdentifier(pos1, pos2);
            MagnetPair<T> currentPair = levelMap.get(id);
            if (currentPair == null) {
                currentPair = consumer.apply(canonicalLevel, pos1, pos2);
                levelMap.put(id, currentPair);
            } else {
                currentPair.alive = true;
            }
            cir.setReturnValue(currentPair);
        }
    }

    @Inject(method = "getPair", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$canonicalizeGetPair(Level level, BlockPos pos1, BlockPos pos2, CallbackInfoReturnable<MagnetPair<T>> cir) {
        LevelAccessor canonical = ad_astranautics$resolveEffectiveLevel(level, pos1);
        if (canonical instanceof Level canonicalLevel && canonicalLevel != level) {
            Map<MagnetPairIdentifier, MagnetPair<T>> levelMap = this.pairMap.get(canonicalLevel);
            cir.setReturnValue(levelMap == null ? null : levelMap.get(new MagnetPairIdentifier(pos1, pos2)));
        }
    }

    @Inject(method = "findNearby", at = @At("HEAD"), cancellable = true, remap = false)
    private void ad_astranautics$findNearbyGlobal(SimMovementContext context, CallbackInfoReturnable<List<SimMovementContext>> cir) {
        if (context == null || context.level() == null) {
            cir.setReturnValue(List.of());
            return;
        }
        Map<SectionPos, HashSet<BlockPos>> sectionMap = this.magnetMap.get(context.level());
        if (sectionMap == null || sectionMap.isEmpty()) {
            cir.setReturnValue(List.of());
            return;
        }

        Vec3 myGlobal = context.globalPosition();
        List<SimMovementContext> contexts = new ArrayList<>();

        for (HashSet<BlockPos> posSet : sectionMap.values()) {
            if (posSet == null) continue;
            for (BlockPos blockPos : posSet) {
                if (blockPos.equals(context.localBlockPos())) continue;
                SimMovementContext otherContext = SimMovementContext.getMovementContext(context.level(), Vec3.atCenterOf(blockPos));
                if (otherContext != null) {
                    Vec3 otherGlobal = otherContext.globalPosition();
                    if (Math.abs(myGlobal.x - otherGlobal.x) <= 8.0 &&
                        Math.abs(myGlobal.y - otherGlobal.y) <= 8.0 &&
                        Math.abs(myGlobal.z - otherGlobal.z) <= 8.0) {
                        contexts.add(otherContext);
                    }
                }
            }
        }
        cir.setReturnValue(contexts);
    }
}
