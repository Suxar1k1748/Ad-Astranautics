package com.ad_astranautics.core.oxygen;

import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.mixin.adastra.OxygenDistributorBlockEntityAccessor;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.util.ShipFieldRegistry;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.common.blockentities.machines.OxygenDistributorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

public class OxygenFieldManager {

    private static final ShipFieldRegistry<OxygenDistributorBlockEntity> REGISTRY = new ShipFieldRegistry<>();

    private static Set<BlockPos> getDistributedBlocks(OxygenDistributorBlockEntity distributor) {
        return ((OxygenDistributorBlockEntityAccessor) distributor).getLastDistributedBlocks();
    }

    public static void registerDistributor(OxygenDistributorBlockEntity entity) {
        REGISTRY.register(entity);
    }

    public static void unregisterDistributor(OxygenDistributorBlockEntity entity) {
        REGISTRY.unregister(entity);
    }

    public static void onLevelUnload(Level level) {
        REGISTRY.onLevelUnload(level);
    }

    public static void cleanUp() {
        REGISTRY.cleanUpServer();
    }

    public static void cleanUpClient() {
        REGISTRY.cleanUpClient();
    }

    public static boolean hasOxygen(Level level, BlockPos pos) {
        if (level == null || pos == null) return false;

        if (PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())) {
            SubLevel sub = Sable.HELPER.getContaining(level, (Vec3i) pos);
            if (sub == null && !level.isClientSide() && level.getServer() != null) {
                sub = PlotLifecycleHelper.resolveSubLevel(level.getServer(), pos);
            }
            if (REGISTRY.findInPlot(level, pos, sub, OxygenFieldManager::getDistributedBlocks) != null) {
                return true;
            }
            if (sub != null && !sub.isRemoved()) {
                Vec3 worldVec = sub.logicalPose().transformPosition(Vec3.atCenterOf(pos));
                Level worldLevel = sub.getLevel() != null ? sub.getLevel() : level;
                return hasOxygenAt(worldLevel, worldVec);
            }
            return false;
        }

        return hasOxygenAt(level, Vec3.atCenterOf(pos));
    }

    public static boolean hasOxygenAt(Level level, Vec3 worldPos) {
        if (level == null || worldPos == null) return false;
        return REGISTRY.findAtWorldPos(level, worldPos, OxygenFieldManager::getDistributedBlocks) != null;
    }

    public static boolean hasOxygenForEntity(Entity entity) {
        if (entity == null) return false;
        Level level = entity.level();

        Vec3 eyePos = entity.getEyePosition();
        if (hasOxygenAt(level, eyePos)) return true;

        Vec3 feetPos = entity.position();
        if (!feetPos.equals(eyePos) && hasOxygenAt(level, feetPos)) return true;

        SubLevelAccess shipAccess = CorePhysicsBridge.resolveEntityShip(entity);
        if (shipAccess instanceof ServerSubLevel ssl) {
            BlockPos plotEye = BlockPos.containing(ssl.logicalPose().transformPositionInverse(eyePos));
            BlockPos plotFeet = BlockPos.containing(ssl.logicalPose().transformPositionInverse(feetPos));
            if (REGISTRY.findOnShip(level, ssl, plotEye, plotFeet, OxygenFieldManager::getDistributedBlocks) != null) {
                return true;
            }
        }

        if (PlotGridConstants.isPlotGridBlock(feetPos.x, feetPos.z)) {
            return hasOxygen(level, BlockPos.containing(feetPos)) || hasOxygen(level, BlockPos.containing(eyePos));
        }

        return false;
    }
}
