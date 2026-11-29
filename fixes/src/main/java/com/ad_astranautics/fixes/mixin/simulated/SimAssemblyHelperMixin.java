package com.ad_astranautics.fixes.mixin.simulated;

import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.sable.shipyard.ShipyardLifecycleHelper;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.ryanhcode.sable.util.SubLevelInclusiveLevelEntityGetter;
import dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity;
import dev.simulated_team.simulated.index.SimSoundEvents;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import com.ad_astranautics.core.mixin.core.EntityAccessor;
import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.core.util.SafeLog;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = SimAssemblyHelper.class, remap = false)
public abstract class SimAssemblyHelperMixin {

    @Invoker(value = "disassembleAndAddCreateContraptions", remap = false)
    public static void ad_astranautics$disassembleAndAddCreateContraptions(Level level, BoundingBox3ic assemblyBounds, Collection<BlockPos> blocks, boolean passGluesBack, List<AABB> collectedGlues) {
        throw new AssertionError();
    }

    @Inject(method = "disassembleSubLevel", at = @At("HEAD"), cancellable = true)
    private static void ad_astranautics$disassembleFromShipyard(
            Level level,
            SubLevel toDisassemble,
            BlockPos subLevelAnchor,
            BlockPos disassemblyGoal,
            Rotation rotation,
            boolean playSound,
            CallbackInfo ci
    ) {
        if (level.getServer() == null) {
            return;
        }

        ServerLevel shipyard = ShipyardManager.getShipyardLevel(level.getServer());
        if (shipyard == null || toDisassemble == null || !ShipyardManager.hasShipyardChunk(toDisassemble.getPlot())) {
            return;
        }

        ShipyardLifecycleHelper.markDisassembling(toDisassemble);
        try {
            BlockPos finalDisassemblyGoal = disassemblyGoal;
            Rotation finalRotation = rotation;

            if (rotation == Rotation.NONE && toDisassemble instanceof ServerSubLevel ssl && ssl.getUserDataTag() != null) {
                CompoundTag userTag = ssl.getUserDataTag();
                if (userTag.contains("ad_astranautics$home_x")) {
                    BlockPos homePlotCenter = new BlockPos(
                            userTag.getInt("ad_astranautics$home_x"),
                            userTag.getInt("ad_astranautics$home_y"),
                            userTag.getInt("ad_astranautics$home_z")
                    );
                    BlockPos plotCenter = toDisassemble.getPlot().getCenterBlock();
                    BlockPos expectedHomeForAnchor = homePlotCenter.offset(subLevelAnchor.subtract(plotCenter));
                    Vec3 currentWorldAnchor = toDisassemble.logicalPose().transformPosition(Vec3.atCenterOf((Vec3i) subLevelAnchor));
                    if (currentWorldAnchor.distanceToSqr(Vec3.atCenterOf(expectedHomeForAnchor)) < 0.25) {
                        finalDisassemblyGoal = expectedHomeForAnchor;
                        finalRotation = Rotation.NONE;
                    }
                }
            }

            boolean goalIsInShipyardPlot = ShipyardManager.isShipyardPlotOrCoordinates(finalDisassemblyGoal);
            ServerLevel destLevel = goalIsInShipyardPlot
                    ? shipyard
                    : ((level == shipyard) ? (ServerLevel) toDisassemble.getLevel() : (ServerLevel) level);
            if (destLevel == null) {
                return;
            }
            ServerLevel ownerLevel = (toDisassemble.getLevel() instanceof ServerLevel sl) ? sl : destLevel;

            if (playSound) {
                destLevel.playSound(null, finalDisassemblyGoal, SimSoundEvents.SIMULATED_CONTRAPTION_STOPS.event(), SoundSource.BLOCKS, 1.0f, 1.0f);
            }

            BoundingBox3i plotBounds = new BoundingBox3i(toDisassemble.getPlot().getBoundingBox());
            SubLevelAssemblyHelper.AssemblyTransform transform = new SubLevelAssemblyHelper.AssemblyTransform(
                    subLevelAnchor,
                    finalDisassemblyGoal,
                    finalRotation == Rotation.NONE ? 0 : 4 - finalRotation.ordinal(),
                    finalRotation,
                    destLevel
            );

            ObjectArrayList<BlockPos> blocks = new ObjectArrayList<>();
            LevelPlot plot = toDisassemble.getPlot();
            for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
                BoundingBox3ic localChunkBounds = chunk.getBoundingBox();
                if (localChunkBounds == null || localChunkBounds == BoundingBox3i.EMPTY) {
                    continue;
                }
                for (int x = localChunkBounds.minX(); x <= localChunkBounds.maxX(); ++x) {
                    for (int y = localChunkBounds.minY(); y <= localChunkBounds.maxY(); ++y) {
                        for (int z = localChunkBounds.minZ(); z <= localChunkBounds.maxZ(); ++z) {
                            BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
                            BlockState state = shipyard.getBlockState(pos);
                            if (state.isAir()) {
                                continue;
                            }
                            blocks.add(pos);
                        }
                    }
                }
            }

            try {
                ad_astranautics$disassembleAndAddCreateContraptions(shipyard, plot.getBoundingBox(), blocks, false, null);
            } catch (RuntimeException e) {
                SafeLog.caught("SimAssemblyHelper.disassembleContraptions", e);
            }

            AABB plotAABB = new AABB(plotBounds.minX(), plotBounds.minY(), plotBounds.minZ(), plotBounds.maxX() + 1, plotBounds.maxY() + 1, plotBounds.maxZ() + 1);
            List<Entity> entities = new ObjectArrayList<>();
            if (shipyard.getEntities() instanceof SubLevelInclusiveLevelEntityGetter<?> inclusiveGetter) {
                @SuppressWarnings("unchecked")
                SubLevelInclusiveLevelEntityGetter<Entity> typed = (SubLevelInclusiveLevelEntityGetter<Entity>) inclusiveGetter;
                typed.getIgnoringSubLevels(plotAABB.inflate(16.0), entities::add);
            } else {
                entities.addAll(shipyard.getEntities((Entity) null, plotAABB.inflate(16.0)));
            }
            for (Entity entity : entities) {
                if (entity == null || entity.isRemoved() || entity.level() != shipyard || entity instanceof Player) continue;
                try {
                    AABB box = entity.getBoundingBox();
                    box = new AABB(
                            transform.apply(new Vec3(box.minX, box.minY, box.minZ)),
                            transform.apply(new Vec3(box.maxX, box.maxY, box.maxZ))
                    );
                    if (entity instanceof SuperGlueEntity) {
                        entity.remove(Entity.RemovalReason.KILLED);
                        destLevel.addFreshEntity(new SuperGlueEntity(destLevel, box));
                        continue;
                    }
                    if (entity instanceof HoneyGlueEntity) {
                        entity.remove(Entity.RemovalReason.KILLED);
                        HoneyGlueEntity newHoneyGlue = new HoneyGlueEntity(destLevel, box);
                        destLevel.addFreshEntity(newHoneyGlue);
                        newHoneyGlue.setBoundsAndSync(box);
                        continue;
                    }
                    Vec3 newPos = transform.apply(entity.position());
                    entity.teleportTo(destLevel, newPos.x, newPos.y, newPos.z, Set.of(), entity.rotate(transform.getRotation()), entity.getXRot());
                } catch (RuntimeException e) {
                    SafeLog.caught("SimAssemblyHelper.disassembleEntity", e);
                }
            }

            if (!blocks.isEmpty()) {
                if (toDisassemble.getPlot() instanceof ServerLevelPlot serverPlot) {
                    serverPlot.kickAllEntities();
                }
                SubLevelAssemblyHelper.moveBlocks(shipyard, transform, blocks);
            }
            SubLevelAssemblyHelper.moveTrackingPoints(destLevel, plotBounds, null, transform);

            for (Entity entity : ownerLevel.getAllEntities()) {
                if (entity.getVehicle() instanceof ShipSeatExtension seat
                        && toDisassemble.getUniqueId().equals(seat.ad_astranautics$getShipUuid())) {
                    entity.stopRiding();
                }
                if (entity instanceof EntityMovementExtension ext && ext.sable$getTrackingSubLevel() == toDisassemble) {
                    ext.sable$setTrackingSubLevel(null);
                }
            }
            if (toDisassemble instanceof ServerSubLevel serverSubLevel) {
                ShipyardLifecycleHelper.fullyRemoveSubLevel(serverSubLevel, ownerLevel);
            }
        } finally {
            ShipyardLifecycleHelper.unmarkDisassembling(toDisassemble);
        }

        ci.cancel();
    }

    @Redirect(
            method = "assembleFromSingleBlock",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"
            )
    )
    private static boolean ad_astranautics$redirectGlueToShipyard(Level level, Entity entity) {
        if (level.getServer() != null) {
            ServerLevel shipyard = ShipyardManager.getShipyardLevel(level.getServer());
            if (shipyard != null && level != shipyard) {

                if (ShipyardConstants.isPlotGridBlock(entity.getX(), entity.getZ())) {
                    if (entity instanceof SuperGlueEntity glue) {
                        return shipyard.addFreshEntity(new SuperGlueEntity(shipyard, glue.getBoundingBox()));
                    }
                    if (entity instanceof HoneyGlueEntity honey) {
                        HoneyGlueEntity newHoney = new HoneyGlueEntity(shipyard, honey.getBoundingBox());
                        boolean res = shipyard.addFreshEntity(newHoney);
                        newHoney.setBoundsAndSync(honey.getBoundingBox());
                        return res;
                    }
                    ((EntityAccessor) entity).ad_astranautics$setLevel(shipyard);
                    return shipyard.addFreshEntity(entity);
                }
            }
        }
        return level.addFreshEntity(entity);
    }
}
