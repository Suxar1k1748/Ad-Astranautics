package com.ad_astranautics.core.sable.shipyard;

import com.ad_astranautics.core.mixin.sable.ServerSubLevelAccessor;
import com.ad_astranautics.core.mixin.sable.SubLevelTrackingSystemAccessor;
import com.ad_astranautics.core.sable.bridge.SubLevelContainerBridge;
import com.ad_astranautics.core.sable.bridge.SubLevelExtension;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundChangeBoundsSubLevelPacket;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.platform.SableAssemblyPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector2i;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.List;
import com.ad_astranautics.core.diagnostics.SpaceDiagnostics;
import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.bridge.HeatMapManagerExtension;
import com.ad_astranautics.core.util.SafeLog;
import com.ad_astranautics.core.util.SpaceUtil;
import com.simibubi.create.content.kinetics.RotationPropagator;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;

public final class ShipyardAssemblyPipeline {

    public record CapturedBlock(
            BlockPos sourcePos,
            BlockPos targetPos,
            BlockState originalState,
            BlockState targetState,
            CompoundTag tileTag,
            BlockSubLevelAssemblyListener listener) {
    }

    private ShipyardAssemblyPipeline() {
    }

    public static ServerSubLevel assemble(
            ServerLevel level,
            BlockPos anchor,
            Iterable<BlockPos> blocks,
            BoundingBox3ic bounds) {
        ServerLevel shipyardLevel = ShipyardManager.getShipyardLevel(level.getServer());
        if (shipyardLevel == null || level == shipyardLevel) {
            return null;
        }

        ServerSubLevelContainer shipyardContainer = ShipyardManager.getShipyardContainer(level.getServer());
        ServerSubLevelContainer gameplayContainer = ServerSubLevelContainer.getContainer(level);
        if (shipyardContainer == null || gameplayContainer == null) {
            return null;
        }

        SubLevelPhysicsSystem physicsSystem = gameplayContainer.physicsSystem();
        SubLevel containingSubLevel = Sable.HELPER.getContaining((Level) level, (Vec3i) anchor);
        if (containingSubLevel == null) {
            containingSubLevel = ShipyardManager.getShipForChunk(anchor.getX() >> 4, anchor.getZ() >> 4);
        }

        Pose3d pose = new Pose3d();
        pose.position().set((double) anchor.getX() + 0.5, (double) anchor.getY() + 0.5, (double) anchor.getZ() + 0.5);

        Vector3d containingAngularVelocity = new Vector3d();
        Vector3d containingLinearVelocity = new Vector3d();
        Pose3d containingPose;

        if (containingSubLevel != null) {
            if (containingSubLevel.isRemoved()) {
                throw new RuntimeException("Sub-level assembly attempted inside plot of already removed sub-level");
            }
            containingPose = new Pose3d((Pose3dc) containingSubLevel.logicalPose());
            containingPose.transformPosition(pose.position());
            pose.orientation().set((Quaterniondc) containingPose.orientation());
            if (containingSubLevel instanceof ServerSubLevel parentForPhysics) {
                RigidBodyHandle containingHandle = physicsSystem.getPhysicsHandle(parentForPhysics);
                if (containingHandle != null) {
                    containingHandle.getLinearVelocity(containingLinearVelocity);
                    containingHandle.getAngularVelocity(containingAngularVelocity);
                }
            }
        } else {
            containingPose = null;
        }

        ServerSubLevel subLevel = ShipyardManager.allocateAvailableShipyardSubLevel(
                level.getServer(), shipyardContainer, pose);
        ServerLevelPlot plot = subLevel.getPlot();
        plot.newEmptyChunk(plot.getCenterChunk());
        BlockPos plotAnchor = plot.getCenterBlock();

        ShipyardManager.registerShip(subLevel);
        ShipyardManager.ensureShipChunksLoaded(level.getServer(), subLevel);

        boolean containingInShipyard = containingSubLevel != null
                && ShipyardManager.hasShipyardChunk(containingSubLevel.getPlot());
        ServerLevel sourceLevel = containingInShipyard ? shipyardLevel : level;
        SubLevelAssemblyHelper.AssemblyTransform transform = new SubLevelAssemblyHelper.AssemblyTransform(anchor,
                plotAnchor, 0, Rotation.NONE, shipyardLevel);

        for (BlockPos block : blocks) {
            BlockPos targetPos = transform.apply(block);
            ChunkPos chunkPos = new ChunkPos(targetPos);
            ChunkPos local = plot.toLocal(chunkPos);
            if (plot.getChunkHolder(local) == null) {
                plot.newEmptyChunk(chunkPos);
            }
        }

        List<CapturedBlock> captured = new ObjectArrayList<>();
        for (BlockPos block : blocks) {
            BlockState state = sourceLevel.getBlockState(block);
            BlockPos targetPos = transform.apply(block);
            BlockState targetState = transform.apply(state);
            Block blockType = state.getBlock();
            BlockSubLevelAssemblyListener listener = (blockType instanceof BlockSubLevelAssemblyListener l) ? l : null;
            if (listener != null) {
                listener.beforeMove(sourceLevel, shipyardLevel, state, block, targetPos);
            }

            BlockEntity be = sourceLevel.getBlockEntity(block);
            CompoundTag tag = null;
            if (be != null) {
                tag = be.saveWithFullMetadata(sourceLevel.registryAccess());
                tag.putInt("x", targetPos.getX());
                tag.putInt("y", targetPos.getY());
                tag.putInt("z", targetPos.getZ());
                if (be instanceof RandomizableContainer rand) {
                    rand.setLootTable(null);
                }
                Clearable.tryClear(be);
                sourceLevel.removeBlockEntity(block);
            }
            captured.add(new CapturedBlock(block, targetPos, state, targetState, tag, listener));
        }

        SubLevelAssemblyHelper.moveOtherStuff(sourceLevel, transform, blocks, bounds);

        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace((Level) shipyardLevel, true);
        try {
            for (CapturedBlock cb : captured) {
                LevelChunk chunk = shipyardLevel.getChunk(SectionPos.blockToSectionCoord(cb.targetPos.getX()),
                        SectionPos.blockToSectionCoord(cb.targetPos.getZ()));
                chunk.setBlockState(cb.targetPos, cb.targetState, true);
                if (!cb.targetState.isAir()) {
                    PlotChunkHolder targetHolder = plot.getChunkHolder(plot.toLocal(chunk.getPos()));
                    if (targetHolder != null && targetHolder.getBoundingBox() == null) {
                        targetHolder.handleBlockChange(
                                cb.targetPos.getX() & 15, cb.targetPos.getY(), cb.targetPos.getZ() & 15,
                                Blocks.AIR.defaultBlockState(), cb.targetState);
                    }
                    plot.onBlockChange(cb.targetPos, cb.targetState);
                }
                if (cb.tileTag != null) {
                    BlockEntity newBe = shipyardLevel.getBlockEntity(cb.targetPos);
                    if (newBe != null) {
                        newBe.loadWithComponents(cb.tileTag, sourceLevel.registryAccess());
                        // переподключаем кинетику Create к сети уже на верфи
                        if (newBe instanceof KineticBlockEntity kinetic) {
                            try {
                                kinetic.detachKinetics();
                                kinetic.removeSource();
                                RotationPropagator.handleAdded(shipyardLevel,
                                        cb.targetPos, kinetic);
                            } catch (RuntimeException e) {
                                SafeLog.caught("ShipyardAssemblyPipeline:kinetics", e);
                            }
                        }
                    }
                }
                // setBlockState с notify=true сам дергает миксин Sable для heatMapManager и plot, пока subLevel в shipyardContainer
                if (cb.listener != null) {
                    cb.listener.afterMove(sourceLevel, shipyardLevel, cb.originalState, cb.sourcePos, cb.targetPos);
                }
            }
        } finally {
            SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace((Level) shipyardLevel, false);
        }
        for (CapturedBlock cb : captured) {
            shipyardLevel.sendBlockUpdated(cb.targetPos, Blocks.AIR.defaultBlockState(), cb.targetState, 3);
        }

        BlockState airState = Blocks.AIR.defaultBlockState();
        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace((Level) sourceLevel, true);
        try {
            for (CapturedBlock cb : captured) {
                LevelChunk chunk = sourceLevel.getChunk(SectionPos.blockToSectionCoord(cb.sourcePos.getX()),
                        SectionPos.blockToSectionCoord(cb.sourcePos.getZ()));
                sourceLevel.onBlockStateChange(cb.sourcePos, cb.originalState, airState);
                chunk.setBlockState(cb.sourcePos, airState, true);
            }
        } finally {
            SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace((Level) sourceLevel, false);
        }

        if (containingSubLevel instanceof ServerSubLevel parentSubLevel) {
            ServerLevelPlot parentPlot = parentSubLevel.getPlot();
            for (CapturedBlock cb : captured) {
                parentPlot.onBlockChange(cb.sourcePos, airState);
                if (!parentSubLevel.isRemoved()) {
                    SectionPos sp = SectionPos.of(cb.sourcePos);
                    LevelChunk srcChunk = sourceLevel.getChunk(sp.x(), sp.z());
                    int secIdx = srcChunk.getSectionIndex(cb.sourcePos.getY());
                    if (secIdx >= 0 && secIdx < srcChunk.getSectionsCount()) {
                        physicsSystem.getPipeline().handleBlockChange(
                                sp,
                                srcChunk.getSection(secIdx),
                                cb.sourcePos.getX() & 15,
                                cb.sourcePos.getY() & 15,
                                cb.sourcePos.getZ() & 15,
                                cb.originalState,
                                airState);
                    }
                }
            }
            parentPlot.updateBoundingBox();
            parentSubLevel.buildMassTracker();
            ShipyardLifecycleHelper.updateMassSafe(parentSubLevel, "ShipyardAssemblyPipeline.parentMass");

            boolean parentEmpty = parentSubLevel.isRemoved()
                    || parentPlot.getBoundingBox() == BoundingBox3i.EMPTY
                    || parentPlot.getBoundingBox().volume() <= 0
                    || parentSubLevel.getSelfMassTracker().getMass() <= 0.0;
            if (parentEmpty) {
                ShipyardLifecycleHelper.fullyRemoveSubLevel(parentSubLevel, level);
            } else {
                // пересобираем компоненты связности, так как setBlockState дергает onSolidRemoved уже после перестройки теплокарты в split
                ((HeatMapManagerExtension) parentSubLevel.getHeatMapManager())
                        .ad_astranautics$finalizeStructureComponents();
                physicsSystem.getPipeline().onStatsChanged(parentSubLevel);
                parentSubLevel.updateBoundingBox();
                parentSubLevel.forceUpdateGlobalBounds();
                long parentCoord = SubLevelTrackingSystemAccessor.invokeGetSubLevelLong(parentSubLevel,
                        gameplayContainer);
                ClientboundCustomPayloadPacket boundsPacket = new ClientboundCustomPayloadPacket(
                        new ClientboundChangeBoundsSubLevelPacket(parentCoord, parentPlot.getBoundingBox()));
                for (UUID uuid : parentSubLevel.getTrackingPlayers()) {
                    ServerPlayer player = level.getServer().getPlayerList().getPlayer(uuid);
                    if (player != null) {
                        player.connection.send(boundsPacket);
                    }
                }
            }
        }

        plot.updateBoundingBox();
        ((HeatMapManagerExtension) subLevel.getHeatMapManager())
                .ad_astranautics$finalizeStructureComponents();
        subLevel.buildMassTracker();
        ShipyardLifecycleHelper.updateMassSafe(subLevel, "ShipyardAssemblyPipeline.childMass");

        Vector3dc centerOfMass = subLevel.getMassTracker().getCenterOfMass();
        if (centerOfMass == null && subLevel.getSelfMassTracker() != null) {
            centerOfMass = subLevel.getSelfMassTracker().getCenterOfMass();
        }
        if (centerOfMass == null) {
            centerOfMass = new Vector3d((double) plotAnchor.getX() + 0.5, (double) plotAnchor.getY() + 0.5,
                    (double) plotAnchor.getZ() + 0.5);
        }

        // worldPos = center + R на вектор от rotationPoint, так что при сдвиге на centerOfMass воксели встают 1 к 1
        Vec3 localSubLevelCenter = Vec3.atCenterOf((Vec3i) anchor)
                .subtract(Vec3.atCenterOf((Vec3i) plotAnchor))
                .add(centerOfMass.x(), centerOfMass.y(), centerOfMass.z());
        Pose3d splitFromLocalPose = null;
        if (containingPose != null) {
            splitFromLocalPose = new Pose3d();
            splitFromLocalPose.position().set(localSubLevelCenter.x, localSubLevelCenter.y, localSubLevelCenter.z);
            splitFromLocalPose.rotationPoint().set(centerOfMass);
        }
        Vec3 subLevelCenter = containingPose != null ? containingPose.transformPosition(localSubLevelCenter)
                : localSubLevelCenter;

        subLevel.logicalPose().rotationPoint().set(centerOfMass);
        subLevel.logicalPose().position().set(subLevelCenter.x, subLevelCenter.y, subLevelCenter.z);
        if (containingPose != null) {
            subLevel.logicalPose().orientation().set((Quaterniondc) containingPose.orientation());
        } else {
            subLevel.logicalPose().orientation().identity();
        }
        subLevel.updateLastPose();
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.updateBoundingBox();
        subLevel.forceUpdateGlobalBounds();
        subLevel.lastNetworkedBoundingBox().set(plot.getBoundingBox());

        // сохраняем исходный якорь для точной обратной разборки
        CompoundTag userTag = subLevel.getUserDataTag();
        if (userTag == null) {
            userTag = new CompoundTag();
            subLevel.setUserDataTag(userTag);
        }
        userTag.putInt("ad_astranautics$home_x", anchor.getX());
        userTag.putInt("ad_astranautics$home_y", anchor.getY());
        userTag.putInt("ad_astranautics$home_z", anchor.getZ());

        // отцепляем от верфи, но слот оставляем занятым чтобы другие плоты не налезли
        ShipyardLifecycleHelper.transferSubLevelToContainer(
                level, shipyardContainer, gameplayContainer, subLevel, true);

        // insertSubLevel уже добавил тело в физику, тикаем пайплайн до секций чтобы сбросить старый кеш ускорения
        PhysicsPipeline pipeline = physicsSystem.getPipeline();
        if (!SubLevelPhysicsSystem.IN_PHYSICS_STEP) {
            pipeline.tick();
        }
        ShipyardLifecycleHelper.submitPlotSections(plot, pipeline);

        BoundingBox3ic plotBounds = plot.getBoundingBox();
        BoundingBox3dc shipGlobalBounds = subLevel.boundingBox();
        if (plotBounds != null && plotBounds != BoundingBox3i.EMPTY
                && plotBounds.minX() <= plotBounds.maxX()
                && plotBounds.minY() <= plotBounds.maxY()
                && plotBounds.minZ() <= plotBounds.maxZ()
                && shipGlobalBounds != null
                && Double.isFinite(shipGlobalBounds.minX()) && Double.isFinite(shipGlobalBounds.maxX())
                && Double.isFinite(shipGlobalBounds.minY()) && Double.isFinite(shipGlobalBounds.maxY())
                && Double.isFinite(shipGlobalBounds.minZ()) && Double.isFinite(shipGlobalBounds.maxZ())
                && shipGlobalBounds.minX() <= shipGlobalBounds.maxX()
                && shipGlobalBounds.minY() <= shipGlobalBounds.maxY()
                && shipGlobalBounds.minZ() <= shipGlobalBounds.maxZ()) {
            BoundingBox3d terrainQuery = new BoundingBox3d(shipGlobalBounds);
            terrainQuery.expand(2.0, terrainQuery);
            BoundingBox3i rawChunkBounds = terrainQuery.chunkBoundsFrom();
            int minCx = rawChunkBounds.minX();
            int maxCx = rawChunkBounds.maxX();
            int minCz = rawChunkBounds.minZ();
            int maxCz = rawChunkBounds.maxZ();
            int spanX = maxCx - minCx;
            int spanZ = maxCz - minCz;
            if (spanX > 128 || spanZ > 128) {
                Vector3dc shipPos = subLevel.logicalPose().position();
                int centerCx = SectionPos.blockToSectionCoord(Math.floor(shipPos.x()));
                int centerCz = SectionPos.blockToSectionCoord(Math.floor(shipPos.z()));
                SpaceDiagnostics.warn("ASSEMBLY",
                        "Clamped oversized terrainChunkBounds [" + minCx + ".." + maxCx + ", " + minCz + ".." + maxCz + "] around (" + centerCx + "," + centerCz + ")");
                minCx = Math.max(minCx, centerCx - 64);
                maxCx = Math.min(maxCx, centerCx + 64);
                minCz = Math.max(minCz, centerCz - 64);
                maxCz = Math.min(maxCz, centerCz + 64);
            }
            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    if (!level.hasChunk(cx, cz))
                        continue;
                    LevelChunk terrainChunk = level.getChunk(cx, cz);
                    for (int cy = rawChunkBounds.minY(); cy <= rawChunkBounds.maxY(); cy++) {
                        int sectionIdx = level.getSectionIndexFromSectionY(cy);
                        if (sectionIdx >= 0 && sectionIdx < terrainChunk.getSectionsCount()) {
                            LevelChunkSection section = terrainChunk.getSections()[sectionIdx];
                            if (section != null && !section.hasOnlyAir()) {
                                SectionPos secPos = SectionPos.of(cx, cy, cz);
                                physicsSystem.getTicketManager().addSectionIfNotTracked(level, section, secPos, pipeline);
                            }
                        }
                    }
                }
            }
        }

        if (!subLevel.isRemoved()) {
            pipeline.onStatsChanged(subLevel);
            pipeline.teleport(subLevel, (Vector3dc) subLevel.logicalPose().position(),
                    (Quaterniondc) subLevel.logicalPose().orientation());
        }

        if (containingSubLevel == null) {
            pipeline.resetVelocity(subLevel);
            subLevel.latestLinearVelocity.zero();
            subLevel.latestAngularVelocity.zero();
        } else {
            Vector3d inheritedLinear = new Vector3d(containingLinearVelocity);
            if (containingPose != null && containingAngularVelocity.lengthSquared() > 1.0e-12) {
                Vector3d leverArm = new Vector3d(subLevel.logicalPose().position()).sub(containingPose.position());
                Vector3d tangential = new Vector3d(containingAngularVelocity).cross(leverArm);
                inheritedLinear.add(tangential);
            }
            pipeline.resetVelocity(subLevel);
            pipeline.addLinearAndAngularVelocity(subLevel, inheritedLinear, containingAngularVelocity);
            subLevel.latestLinearVelocity.set(inheritedLinear);
            subLevel.latestAngularVelocity.set(containingAngularVelocity);
            if (containingSubLevel instanceof ServerSubLevel parentSubLevel && splitFromLocalPose != null) {
                subLevel.setSplitFrom(parentSubLevel, splitFromLocalPose);
            }
        }
        subLevel.updateLastPose();
        subLevel.lastNetworkedPose().set((Pose3dc) subLevel.logicalPose());
        subLevel.setLastNetworkedStopped(containingSubLevel == null);

        SubLevelAssemblyHelper.moveTrackingPoints(sourceLevel, bounds, subLevel, transform);

        ShipyardManager.registerShip(subLevel);
        ShipyardManager.ensureShipChunksLoaded(level.getServer(), subLevel);
        PlotLightingHelper.registerHoldersInChunkMap(level, plot);
        PlotLightingHelper.relightPlot(plot);

        if (SpaceUtil.isSpaceLevel(level)) {
            SpaceShipSavedData.get(level).recordShip(subLevel);
            SpacePhysicsManager.getInstance().registerShip(
                    subLevel,
                    containingSubLevel != null ? new Vector3d(subLevel.latestLinearVelocity)
                            : new Vector3d(),
                    containingSubLevel != null ? new Vector3d(subLevel.latestAngularVelocity)
                            : new Vector3d());
        }

        ShipyardLifecycleHelper.syncNewSubLevelImmediately(level, subLevel, blocks, containingSubLevel);

        return subLevel;
    }
}
