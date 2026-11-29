package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.core.sable.shipyard.ShipyardContext;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import dev.ryanhcode.sable.util.SubLevelInclusiveLevelEntityGetter;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.entity.LevelEntityGetter;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Unique;

@Mixin(value = SubLevelInclusiveLevelEntityGetter.class, remap = false)
public abstract class SubLevelInclusiveLevelEntityGetterMixin<T extends EntityAccess> {

    @Shadow
    @Final
    private Level level;

    @Shadow
    @Final
    private LevelEntityGetter<T> delegate;

    // в верфи добираем сущностей ещё и из игрового мира корабля, переводя AABB по logicalPose
    @Inject(method = "get(Lnet/minecraft/world/phys/AABB;Ljava/util/function/Consumer;)V", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$bypassForGameplayWorlds(AABB aABB, Consumer<T> consumer, CallbackInfo ci) {
        if (aABB.getSize() > SubLevelInclusiveLevelEntityGetter.MAX_GET_SIDE_LENGTH) {
            ci.cancel();
            return;
        }
        if (!ShipyardManager.isShipyardLevel(this.level)) {
            return;
        }
        this.delegate.get(aABB, consumer);
        ad_astranautics$collectFromGameplayLevel(aABB, candidate -> consumer.accept(candidate));
        ci.cancel();
    }

    @Unique
    @SuppressWarnings("unchecked")
    private ServerSubLevel ad_astranautics$resolveShipForPlotAabb(AABB plotAabb) {
        if (!(this.level instanceof ServerLevel shipyard) || shipyard.getServer() == null) {
            return null;
        }
        BlockPos center = BlockPos.containing(plotAabb.getCenter());
        ServerSubLevel ship = ShipyardManager.getSubLevelForPlot(shipyard.getServer(), center);
        if (ship == null) {
            ship = ShipyardManager.getShipForChunk(center.getX() >> 4, center.getZ() >> 4);
        }
        if (ship == null || ship.isRemoved() || !(ship.getLevel() instanceof ServerLevel gameplayLevel) || gameplayLevel == shipyard) {
            return null;
        }
        return ship;
    }

    @Unique
    private static boolean ad_astranautics$intersectsInPlotSpace(EntityAccess entity, Pose3dc pose, AABB plotAabb) {
        AABB entBox = entity.getBoundingBox();
        return entBox != null && new BoundingBox3d(entBox).transformInverse(pose).toMojang().intersects(plotAabb);
    }

    @Unique
    @SuppressWarnings("unchecked")
    private void ad_astranautics$collectFromGameplayLevel(AABB plotAabb, Consumer<T> consumer) {
        ServerSubLevel ship = ad_astranautics$resolveShipForPlotAabb(plotAabb);
        if (ship == null || !(ship.getLevel() instanceof ServerLevel gameplayLevel)) {
            ad_astranautics$collectWorldAabbFromActiveGameplay(plotAabb, consumer);
            return;
        }
        Set<T> seen = new HashSet<>();
        Pose3dc pose = ship.logicalPose();
        AABB worldAabb = new BoundingBox3d(plotAabb).transform(pose).toMojang();
        if (gameplayLevel.getEntities() instanceof SubLevelInclusiveLevelEntityGetter<?> inclusiveGetter) {
            SubLevelInclusiveLevelEntityGetter<T> typed = (SubLevelInclusiveLevelEntityGetter<T>) inclusiveGetter;
            typed.getIgnoringSubLevels(worldAabb, entity -> {
                if (ad_astranautics$intersectsInPlotSpace(entity, pose, plotAabb) && seen.add(entity)) {
                    consumer.accept(entity);
                }
            });
            // рамки, картины, стойки и клей лежат в gameplayLevel прямо в координатах плота, ищем их без трансформации
            typed.getIgnoringSubLevels(plotAabb, entity -> {
                AABB entBox = entity.getBoundingBox();
                if (entBox != null && entBox.intersects(plotAabb) && seen.add(entity)) {
                    consumer.accept(entity);
                }
            });
        }
    }

    @Inject(method = "get(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings("unchecked")
    private <U extends T> void ad_astranautics$bypassForGameplayWorldsTest(EntityTypeTest<T, U> entityTypeTest, AABB aABB, AbortableIterationConsumer<U> abortableIterationConsumer, CallbackInfo ci) {
        if (aABB.getSize() > SubLevelInclusiveLevelEntityGetter.MAX_GET_SIDE_LENGTH) {
            ci.cancel();
            return;
        }
        if (!ShipyardManager.isShipyardLevel(this.level)) {
            return;
        }
        boolean[] aborted = {false};
        this.delegate.get(entityTypeTest, aABB, entity -> {
            AbortableIterationConsumer.Continuation cont = abortableIterationConsumer.accept(entity);
            if (cont.shouldAbort()) {
                aborted[0] = true;
            }
            return cont;
        });
        if (aborted[0]) {
            ci.cancel();
            return;
        }
        ServerSubLevel ship = ad_astranautics$resolveShipForPlotAabb(aABB);
        if (ship != null && ship.getLevel() instanceof ServerLevel gameplayLevel
                && gameplayLevel.getEntities() instanceof SubLevelInclusiveLevelEntityGetter<?> inclusiveGetter) {
            SubLevelInclusiveLevelEntityGetter<T> typed = (SubLevelInclusiveLevelEntityGetter<T>) inclusiveGetter;
            Set<T> seen = new HashSet<>();
            Pose3dc pose = ship.logicalPose();
            AABB worldAabb = new BoundingBox3d(aABB).transform(pose).toMojang();
            typed.getIgnoringSubLevels(entityTypeTest, worldAabb, entity -> {
                if (ad_astranautics$intersectsInPlotSpace(entity, pose, aABB) && seen.add(entity)) {
                    AbortableIterationConsumer.Continuation cont = abortableIterationConsumer.accept(entity);
                    if (cont.shouldAbort()) {
                        aborted[0] = true;
                    }
                    return cont;
                }
                return AbortableIterationConsumer.Continuation.CONTINUE;
            });
                if (!aborted[0]) {
                typed.getIgnoringSubLevels(entityTypeTest, aABB, entity -> {
                    AABB entBox = entity.getBoundingBox();
                    if (entBox != null && entBox.intersects(aABB) && seen.add(entity)) {
                        return abortableIterationConsumer.accept(entity);
                    }
                    return AbortableIterationConsumer.Continuation.CONTINUE;
                });
            }
        } else if (!ad_astranautics$isInsidePlotGrid(aABB)) {
            ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(this.level, null);
            if (gameplayLevel != null && gameplayLevel != this.level
                    && gameplayLevel.getEntities() instanceof SubLevelInclusiveLevelEntityGetter<?> inclusiveGetter
                    && ShipyardContext.enterDelegation()) {
                try {
                    SubLevelInclusiveLevelEntityGetter<T> typed = (SubLevelInclusiveLevelEntityGetter<T>) inclusiveGetter;
                    typed.get(entityTypeTest, aABB, abortableIterationConsumer);
                } finally {
                    ShipyardContext.exitDelegation();
                }
            }
        }
        ci.cancel();
    }

    @Unique
    private static boolean ad_astranautics$isInsidePlotGrid(AABB aabb) {
        return ShipyardConstants.isPlotGridBlock(Mth.floor(aabb.minX), Mth.floor(aabb.minZ))
                && ShipyardConstants.isPlotGridBlock(Mth.floor(aabb.maxX), Mth.floor(aabb.maxZ));
    }

    @Unique
    @SuppressWarnings("unchecked")
    private void ad_astranautics$collectWorldAabbFromActiveGameplay(AABB aabb, Consumer<T> consumer) {
        if (ad_astranautics$isInsidePlotGrid(aabb)) {
            return;
        }
        ServerLevel gameplayLevel = ShipyardContext.resolveGameplayLevel(this.level, null);
        if (gameplayLevel == null || gameplayLevel == this.level
                || !(gameplayLevel.getEntities() instanceof SubLevelInclusiveLevelEntityGetter<?> inclusiveGetter)
                || !ShipyardContext.enterDelegation()) {
            return;
        }
        try {
            SubLevelInclusiveLevelEntityGetter<T> typed = (SubLevelInclusiveLevelEntityGetter<T>) inclusiveGetter;
            typed.get(aabb, consumer);
        } finally {
            ShipyardContext.exitDelegation();
        }
    }
}
