package com.ad_astranautics.core.compat;

import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.flag.AdAstraFlagSupport;
import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.oxygen.OxygenFieldManager;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.api.events.AdAstraEvents;
import earth.terrarium.adastra.api.systems.OxygenApi;
import earth.terrarium.adastra.common.config.MachineConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class AdAstraCompat {

    public static void registerEvents() {
        MachineConfig.distributionRefreshRate = 60;
        AdAstraFlagSupport.registerServerLookup();

        AdAstraEvents.EntityOxygenEvent.register((entity, hasOxygen) -> {
            if (hasOxygen) return true;
            if (OxygenFieldManager.hasOxygenForEntity(entity)) return true;

            SubLevelAccess sublevel = CorePhysicsBridge.getCachedSubLevel(entity);
            if (sublevel instanceof ServerSubLevel sl) {
                for (BlockPos pos : CorePhysicsBridge.getEntityLocalBlocks(entity, sl)) {
                    if (OxygenApi.API.hasOxygen(sl.getLevel(), pos)) {
                        return true;
                    }
                }
            }

            for (SubLevel sl : CorePhysicsBridge.getNearbyShipsDynamically(entity)) {
                if (sl == sublevel) continue;
                if (sl instanceof ServerSubLevel ssl) {
                    for (BlockPos pos : CorePhysicsBridge.getEntityLocalBlocks(entity, ssl)) {
                        if (OxygenApi.API.hasOxygen(ssl.getLevel(), pos)) {
                            return true;
                        }
                    }
                }
            }

            return hasOxygen;
        });

        AdAstraEvents.EntityGravityEvent.register((entity, gravity) ->
                GravityFieldManager.getGravityForEntity(entity, gravity));

        AdAstraEvents.AcidRainTickEvent.register((level, entity) -> {
            if (OxygenFieldManager.hasOxygenForEntity(entity)) {
                return false;
            }
            return !isShelteredByShip(entity);
        });
    }

    private static final double SHELTER_REACH = 48.0;

    public static boolean isShelteredByShip(Entity entity) {
        Level level = entity.level();
        Vec3 eye = entity.getEyePosition();
        if (PlotGridConstants.isPlotGridBlock(eye.x, eye.z)) {
            return false;
        }
        BoundingBox3d column = new BoundingBox3d(eye.x - 0.5, eye.y, eye.z - 0.5, eye.x + 0.5, eye.y + SHELTER_REACH, eye.z + 0.5);
        for (SubLevel sl : Sable.HELPER.getAllIntersecting(level, column)) {
            if (sl == null || sl.isRemoved()) continue;
            for (double d = 0.5; d <= SHELTER_REACH; d += 1.0) {
                Vec3 plot = sl.logicalPose().transformPositionInverse(new Vec3(eye.x, eye.y + d, eye.z));
                BlockPos pos = BlockPos.containing(plot);
                BlockState state = getShipBlockState(sl, pos);
                if (state == null) continue;
                if (!state.isAir() && (state.blocksMotion() || !state.getFluidState().isEmpty())) return true;
            }
        }
        return false;
    }

    @Nullable
    private static BlockState getShipBlockState(SubLevel sl, BlockPos pos) {
        Level subLevel = sl.getLevel();
        if (subLevel != null && subLevel.hasChunkAt(pos)) {
            return subLevel.getBlockState(pos);
        }
        return null;
    }
}
