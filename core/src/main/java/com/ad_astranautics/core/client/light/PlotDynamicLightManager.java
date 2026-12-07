package com.ad_astranautics.core.client.light;

import com.ad_astranautics.core.util.SpaceUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public final class PlotDynamicLightManager {

    @FunctionalInterface
    public interface LightSink {
        void emit(Vec3 worldPos, int lightLevel);
    }

    @FunctionalInterface
    public interface LightSourceProvider {
        void collectLights(ClientLevel level, LightSink sink);
    }

    private record DynamicLightPoint(double x, double y, double z, int lightLevel) {}

    private static final double MAX_QUERY_RANGE_SQ = 48.0 * 48.0;
    private static final int MAX_ACTIVE_WORLD_LIGHTS = 128;
    private static final int CLIENT_LIGHT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Direction[] NEIGHBORS = new Direction[]{
            Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN
    };

    private static final List<LightSourceProvider> PROVIDERS = new CopyOnWriteArrayList<>();
    private static final Map<BlockPos, Integer> ACTIVE_WORLD_LIGHTS = new HashMap<>();
    private static final List<DynamicLightPoint> ACTIVE_DYNAMIC_EMITTERS = new ArrayList<>();
    private static final Map<BlockPos, Integer> DESIRED_LIGHTS_SCRATCH = new HashMap<>();
    private static final List<DynamicLightPoint> DYNAMIC_POINTS_SCRATCH = new ArrayList<>();

    private PlotDynamicLightManager() {}

    public static void registerProvider(LightSourceProvider provider) {
        if (provider != null && !PROVIDERS.contains(provider)) {
            PROVIDERS.add(provider);
        }
    }

    public static void tick(ClientLevel level) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) {
            return;
        }
        if (level == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            clearAll();
            return;
        }

        boolean inSpace = SpaceUtil.isSpaceLevel(level);
        if (inSpace && !ACTIVE_WORLD_LIGHTS.isEmpty()) {
            clearWorldLightBlocks(level);
        }

        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        final Map<BlockPos, Integer> desiredLights = inSpace ? null : DESIRED_LIGHTS_SCRATCH;
        if (desiredLights != null) {
            desiredLights.clear();
        }
        List<DynamicLightPoint> dynamicPoints = DYNAMIC_POINTS_SCRATCH;
        dynamicPoints.clear();

        if (!PROVIDERS.isEmpty()) {
            LightSink sink = (worldPos, lightLevel) -> {
                if (worldPos != null && lightLevel > 0) {
                    int clamped = Mth.clamp(lightLevel, 1, 15);
                    if (worldPos.distanceToSqr(camPos) <= MAX_QUERY_RANGE_SQ) {
                        dynamicPoints.add(new DynamicLightPoint(worldPos.x, worldPos.y, worldPos.z, clamped));
                    }
                    if (desiredLights != null) {
                        addLightSample(level, worldPos, clamped, desiredLights);
                    }
                }
            };
            for (LightSourceProvider provider : PROVIDERS) {
                provider.collectLights(level, sink);
            }
        }

        ACTIVE_DYNAMIC_EMITTERS.clear();
        ACTIVE_DYNAMIC_EMITTERS.addAll(dynamicPoints);

        if (desiredLights != null) {
            // режем лишние источники по дистанции от камеры чтобы не просаживать fps
            if (desiredLights.size() > MAX_ACTIVE_WORLD_LIGHTS) {
                pruneToNearest(desiredLights, camPos, MAX_ACTIVE_WORLD_LIGHTS);
            }

            applyDiff(level, desiredLights);
        }
    }

    // считаем блочный свет в точке напрямую, нужно для сущностей и в космосе где блоки света не ставятся
    public static int getDynamicBlockLight(ClientLevel level, Vec3 worldPos) {
        if (level == null || worldPos == null || ACTIVE_DYNAMIC_EMITTERS.isEmpty()) {
            return 0;
        }
        int best = 0;
        for (int i = 0, size = ACTIVE_DYNAMIC_EMITTERS.size(); i < size; i++) {
            DynamicLightPoint pt = ACTIVE_DYNAMIC_EMITTERS.get(i);
            int maxLvl = pt.lightLevel;
            if (maxLvl <= best) continue;

            double dx = worldPos.x - pt.x;
            if (Math.abs(dx) >= maxLvl) continue;
            double dy = worldPos.y - pt.y;
            if (Math.abs(dy) >= maxLvl) continue;
            double dz = worldPos.z - pt.z;
            if (Math.abs(dz) >= maxLvl) continue;

            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            int contrib = maxLvl - Mth.floor(dist);
            if (contrib > best) {
                best = contrib;
                if (best >= 15) return 15;
            }
        }
        return Math.min(15, best);
    }

    private static void clearWorldLightBlocks(ClientLevel level) {
        if (level != null && !ACTIVE_WORLD_LIGHTS.isEmpty()) {
            for (BlockPos pos : ACTIVE_WORLD_LIGHTS.keySet()) {
                if (isRealLoadedBlock(level, pos) && level.getBlockState(pos).is(Blocks.LIGHT)) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), CLIENT_LIGHT_FLAGS);
                }
            }
        }
        ACTIVE_WORLD_LIGHTS.clear();
    }

    public static void clearForLevel(ClientLevel level) {
        clearWorldLightBlocks(level);
        ACTIVE_DYNAMIC_EMITTERS.clear();
    }

    public static void clearAll() {
        Minecraft mc = Minecraft.getInstance();
        clearForLevel(mc.level);
    }

    private static void addLightSample(ClientLevel level, Vec3 point, int rawLightVal, Map<BlockPos, Integer> output) {
        int lightVal = Mth.clamp(rawLightVal, 1, 15);
        BlockPos bp = BlockPos.containing(point.x, point.y, point.z);

        if (tryInsertLight(level, bp, lightVal, output)) {
            return;
        }
        // если точка попала в твердый блок рельефа, ставим свет в ближайший соседний воздух
        int neighborLight = Math.max(1, lightVal - 1);
        for (Direction dir : NEIGHBORS) {
            if (tryInsertLight(level, bp.relative(dir), neighborLight, output)) {
                return;
            }
        }
    }

    private static boolean tryInsertLight(ClientLevel level, BlockPos bp, int lightVal, Map<BlockPos, Integer> output) {
        if (!isRealLoadedBlock(level, bp)) return false;
        BlockState state = level.getBlockState(bp);
        if (isEditableLightSlot(bp, state)) {
            output.merge(bp.immutable(), lightVal, Math::max);
            return true;
        }
        return false;
    }

    private static boolean isRealLoadedBlock(ClientLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos)) return false;
        var chunk = level.getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        return chunk != null && !(chunk instanceof EmptyLevelChunk);
    }

    private static boolean isEditableLightSlot(BlockPos pos, BlockState state) {
        return (state.isAir() && !state.is(Blocks.VOID_AIR))
                || (ACTIVE_WORLD_LIGHTS.containsKey(pos) && state.is(Blocks.LIGHT) && state.hasProperty(BlockStateProperties.LEVEL));
    }

    private static void pruneToNearest(Map<BlockPos, Integer> lights, Vec3 camPos, int limit) {
        List<Map.Entry<BlockPos, Integer>> sorted = new ArrayList<>(lights.entrySet());
        sorted.sort(Comparator.comparingDouble(e -> camPos.distanceToSqr(e.getKey().getX() + 0.5, e.getKey().getY() + 0.5, e.getKey().getZ() + 0.5)));
        lights.clear();
        for (int i = 0; i < limit && i < sorted.size(); i++) {
            Map.Entry<BlockPos, Integer> e = sorted.get(i);
            lights.put(e.getKey(), e.getValue());
        }
    }

    private static void applyDiff(ClientLevel level, Map<BlockPos, Integer> desiredLights) {
        for (BlockPos oldPos : ACTIVE_WORLD_LIGHTS.keySet()) {
            if (!desiredLights.containsKey(oldPos)) {
                if (isRealLoadedBlock(level, oldPos) && level.getBlockState(oldPos).is(Blocks.LIGHT)) {
                    level.setBlock(oldPos, Blocks.AIR.defaultBlockState(), CLIENT_LIGHT_FLAGS);
                }
            }
        }

        for (Map.Entry<BlockPos, Integer> entry : desiredLights.entrySet()) {
            BlockPos bp = entry.getKey();
            int lightVal = entry.getValue();
            if (!isRealLoadedBlock(level, bp)) continue;

            BlockState state = level.getBlockState(bp);
            if (!isEditableLightSlot(bp, state)) continue;

            if (!state.is(Blocks.LIGHT) || state.getValue(BlockStateProperties.LEVEL) != lightVal) {
                level.setBlock(bp, Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL, lightVal), CLIENT_LIGHT_FLAGS);
            }
        }

        ACTIVE_WORLD_LIGHTS.clear();
        ACTIVE_WORLD_LIGHTS.putAll(desiredLights);
    }
}
