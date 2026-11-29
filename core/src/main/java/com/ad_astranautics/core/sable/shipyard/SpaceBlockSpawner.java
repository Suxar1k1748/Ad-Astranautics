package com.ad_astranautics.core.sable.shipyard;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.platform.SableAssemblyPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import com.ad_astranautics.core.util.SafeLog;

public final class SpaceBlockSpawner {

    private SpaceBlockSpawner() {
    }

    public static ServerSubLevel spawnPhysicsBlock(ServerPlayer player, BlockState blockState) {
        if (player == null) {
            return null;
        }
        Vec3 spawnPos = player.getEyePosition().add(player.getLookAngle().scale(3.0));
        return spawnPhysicsBlock(player.serverLevel(), spawnPos, blockState);
    }

    public static ServerSubLevel spawnPhysicsBlock(ServerLevel gameplayLevel, Vec3 spawnPos, BlockState blockState) {
        if (gameplayLevel == null || spawnPos == null || blockState == null || blockState.isAir()) {
            return null;
        }

        ServerLevel shipyardLevel = ShipyardManager.getShipyardLevel(gameplayLevel.getServer());
        if (shipyardLevel == null) {
            return null;
        }

        ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(gameplayLevel.getServer());
        ServerSubLevelContainer gameplayContainer = ServerSubLevelContainer.getContainer(gameplayLevel);
        if (shipyardContainer == null || gameplayContainer == null) {
            return null;
        }

        Pose3d initialPose = new Pose3d();
        initialPose.position().set(spawnPos.x, spawnPos.y, spawnPos.z);

        ServerSubLevel subLevel = ShipyardManager.allocateAvailableShipyardSubLevel(
                gameplayLevel.getServer(), shipyardContainer, initialPose);
        subLevel.setName("SpaceBlock-" + subLevel.getUniqueId().toString().substring(0, 8));
        ServerLevelPlot plot = subLevel.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        BlockPos plotAnchor = plot.getCenterBlock();

        ShipyardManager.registerShip(subLevel);
        ShipyardManager.ensureShipChunksLoaded(gameplayLevel.getServer(), subLevel);

        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace((Level) shipyardLevel, true);
        try {
            LevelChunk chunk = shipyardLevel.getChunk(SectionPos.blockToSectionCoord(plotAnchor.getX()),
                    SectionPos.blockToSectionCoord(plotAnchor.getZ()));
            // notify=true нужен чтобы сработали SableCommonEvents и plot.onBlockChange
            chunk.setBlockState(plotAnchor, blockState, true);
        } finally {
            SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace((Level) shipyardLevel, false);
        }
        shipyardLevel.sendBlockUpdated(plotAnchor, Blocks.AIR.defaultBlockState(), blockState, 3);

        plot.updateBoundingBox();
        ((HeatMapManagerExtension) subLevel.getHeatMapManager())
                .ad_astranautics$finalizeStructureComponents();
        subLevel.buildMassTracker();
        ShipyardLifecycleHelper.updateMassSafe(subLevel, "SpaceBlockSpawner.spawnMass");

        Vector3d blockCenter = new Vector3d(
                (double) plotAnchor.getX() + 0.5,
                (double) plotAnchor.getY() + 0.5,
                (double) plotAnchor.getZ() + 0.5
        );
        return ShipyardStructureSpawner.deployToGameplayContainer(
                gameplayLevel,
                shipyardContainer,
                gameplayContainer,
                subLevel,
                spawnPos,
                blockCenter
        );
    }
}
