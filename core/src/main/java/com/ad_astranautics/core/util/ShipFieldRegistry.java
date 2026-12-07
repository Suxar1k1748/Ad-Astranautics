package com.ad_astranautics.core.util;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

public final class ShipFieldRegistry<T extends BlockEntity> {

    public record FieldHit<T extends BlockEntity>(T machine, @Nullable SubLevel subLevel) {}

    private final Map<ResourceKey<Level>, Set<T>> serverByDimension = new ConcurrentHashMap<>();
    private final Map<ResourceKey<Level>, Set<T>> clientByDimension = new ConcurrentHashMap<>();

    private Map<ResourceKey<Level>, Set<T>> registry(Level level) {
        return level.isClientSide() ? clientByDimension : serverByDimension;
    }

    public void register(@Nullable T entity) {
        if (entity == null || entity.getLevel() == null || entity.isRemoved()) return;
        ResourceKey<Level> dim = entity.getLevel().dimension();
        registry(entity.getLevel())
                .computeIfAbsent(dim, k -> Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>())))
                .add(entity);
    }

    public void unregister(@Nullable T entity) {
        if (entity == null || entity.getLevel() == null) return;
        ResourceKey<Level> dim = entity.getLevel().dimension();
        Map<ResourceKey<Level>, Set<T>> map = registry(entity.getLevel());
        Set<T> set = map.get(dim);
        if (set == null) return;
        set.remove(entity);
        if (set.isEmpty()) {
            map.remove(dim, set);
        }
    }

    public void onLevelUnload(@Nullable Level level) {
        if (level != null) {
            registry(level).remove(level.dimension());
        }
    }

    public void cleanUpServer() {
        serverByDimension.clear();
    }

    public void cleanUpClient() {
        clientByDimension.clear();
    }

    @Nullable
    public static ServerSubLevel resolveServerMachineShip(
            @Nullable MinecraftServer server,
            @Nullable BlockEntity machine
    ) {
        if (server == null || machine == null) return null;
        BlockPos pos = machine.getBlockPos();
        if (machine.getLevel() instanceof ServerLevel ml) {
            SubLevel containing = Sable.HELPER.getContaining(ml, (Vec3i) pos);
            if (containing instanceof ServerSubLevel ssl) {
                return ssl;
            }
        }
        return PlotLifecycleHelper.resolveSubLevel(server, pos);
    }

    public void forEachServerCandidate(Level level, BiConsumer<T, @Nullable ServerSubLevel> visitor) {
        MinecraftServer server = level.getServer();
        if (server == null) return;
        for (Set<T> pool : collectServerPools(level)) {
            synchronized (pool) {
                pool.removeIf(BlockEntity::isRemoved);
                for (T machine : pool) {
                    ServerSubLevel ship = resolveServerMachineShip(server, machine);
                    if (ship != null) {
                        if (ship.getLevel() == level) {
                            visitor.accept(machine, ship);
                        }
                    } else if (isGroundMachineInLevel(level, machine)) {
                        visitor.accept(machine, null);
                    }
                }
            }
        }
    }

    @Nullable
    public T findInPlot(
            Level level,
            BlockPos plotPos,
            @Nullable SubLevel ship,
            Function<T, Set<BlockPos>> blocksFn
    ) {
        if (level.isClientSide()) {
            Set<T> clientMachines = registry(level).get(level.dimension());
            Predicate<T> filter = ship != null
                    ? machine -> Sable.HELPER.getContaining(level, (Vec3i) machine.getBlockPos()) == ship
                    : machine -> isGroundClientMachine(level, machine);
            return findMatching(clientMachines, plotPos, null, blocksFn, filter);
        }
        if (ship instanceof ServerSubLevel ssl) {
            return findOnShip(level, ssl, plotPos, null, blocksFn);
        }
        return null;
    }

    @Nullable
    public FieldHit<T> findAtWorldPos(
            Level level,
            Vec3 worldPos,
            Function<T, Set<BlockPos>> blocksFn
    ) {
        if (!hasAnyMachines(level)) {
            return null;
        }

        BlockPos worldBlockPos = BlockPos.containing(worldPos);
        if (!PlotGridConstants.isPlotGridBlock(worldBlockPos.getX(), worldBlockPos.getZ())) {
            T direct = findGroundMatch(level, worldBlockPos, blocksFn);
            if (direct != null) {
                return new FieldHit<>(direct, null);
            }
        }

        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return null;

        for (SubLevel sub : container.getAllSubLevels()) {
            if (!isWorldPosNearSubLevel(sub, worldPos)) continue;
            BlockPos plotPos = BlockPos.containing(sub.logicalPose().transformPositionInverse(worldPos));
            T match = findInPlot(level, plotPos, sub, blocksFn);
            if (match != null) {
                return new FieldHit<>(match, sub);
            }
        }
        return null;
    }

    @Nullable
    public T findOnShip(
            Level level,
            ServerSubLevel ssl,
            BlockPos plotPosA,
            @Nullable BlockPos plotPosB,
            Function<T, Set<BlockPos>> blocksFn
    ) {
        MinecraftServer server = level.getServer();
        if (server == null) return null;
        for (Set<T> pool : collectServerPools(level)) {
            T match = findMatching(
                    pool,
                    plotPosA,
                    plotPosB,
                    blocksFn,
                    machine -> resolveServerMachineShip(server, machine) == ssl
            );
            if (match != null) {
                return match;
            }
        }
        return null;
    }

    @Nullable
    private T findGroundMatch(Level level, BlockPos worldPos, Function<T, Set<BlockPos>> blocksFn) {
        Set<T> levelMachines = registry(level).get(level.dimension());
        if (levelMachines == null || levelMachines.isEmpty()) return null;
        if (level.isClientSide()) {
            return findMatching(levelMachines, worldPos, null, blocksFn, m -> isGroundClientMachine(level, m));
        }
        MinecraftServer server = level.getServer();
        if (server == null) return null;
        return findMatching(
                levelMachines,
                worldPos,
                null,
                blocksFn,
                m -> resolveServerMachineShip(server, m) == null && isGroundMachineInLevel(level, m)
        );
    }

    private List<Set<T>> collectServerPools(Level level) {
        Set<T> own = registry(level).get(level.dimension());
        return own != null && !own.isEmpty() ? List.of(own) : List.of();
    }

    private boolean hasAnyMachines(Level level) {
        Set<T> own = registry(level).get(level.dimension());
        return own != null && !own.isEmpty();
    }

    private static boolean isGroundMachineInLevel(Level level, BlockEntity machine) {
        BlockPos pos = machine.getBlockPos();
        return machine.getLevel() == level && !PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ());
    }

    private static boolean isGroundClientMachine(Level level, BlockEntity machine) {
        BlockPos pos = machine.getBlockPos();
        return !PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())
                && Sable.HELPER.getContaining(level, (Vec3i) pos) == null;
    }

    @Nullable
    private static <T extends BlockEntity> T findMatching(
            @Nullable Set<T> machines,
            BlockPos posA,
            @Nullable BlockPos posB,
            Function<T, Set<BlockPos>> blocksFn,
            @Nullable Predicate<T> filter
    ) {
        if (machines == null || machines.isEmpty()) return null;
        synchronized (machines) {
            machines.removeIf(BlockEntity::isRemoved);
            for (T machine : machines) {
                if (filter != null && !filter.test(machine)) continue;
                Set<BlockPos> distributed = blocksFn.apply(machine);
                if (distributed == null) continue;
                if (distributed.contains(posA) || (posB != null && distributed.contains(posB))) {
                    return machine;
                }
            }
        }
        return null;
    }

    private static boolean isWorldPosNearSubLevel(@Nullable SubLevel sub, Vec3 worldPos) {
        if (sub == null || sub.isRemoved()) return false;
        BoundingBox3dc bb = sub.boundingBox();
        double maxDim = 0.0;
        if (bb != null && Double.isFinite(bb.minX()) && Double.isFinite(bb.maxX())
                && bb.maxX() >= bb.minX() && bb.maxY() >= bb.minY() && bb.maxZ() >= bb.minZ()) {
            maxDim = Math.max(bb.width(), Math.max(bb.height(), bb.length()));
            if (maxDim > 0.0 && isWithinRange(worldPos, bb.center(), maxDim + 64.0)) {
                return true;
            }
        }
        return isWithinRange(worldPos, sub.logicalPose().position(), Math.max(maxDim + 128.0, 256.0));
    }

    private static boolean isWithinRange(Vec3 worldPos, Vector3d center, double range) {
        double dx = worldPos.x - center.x;
        double dy = worldPos.y - center.y;
        double dz = worldPos.z - center.z;
        return dx * dx + dy * dy + dz * dz <= range * range;
    }
}
