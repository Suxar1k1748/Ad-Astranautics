package com.ad_astranautics.core.client.light;

import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.ClientLevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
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
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

public final class PlotDynamicLightManager {

    @FunctionalInterface
    public interface LightSink {
        void emit(Vec3 worldPos, int lightLevel);
    }

    @FunctionalInterface
    public interface LightSourceProvider {
        void collectLights(ClientLevel level, LightSink sink);
    }

    private record LocalEmitter(int x, int y, int z, int lightLevel) {}

    private record CachedChunk(long scannedGameTime, List<LocalEmitter> emitters) {}

    private record DynamicLightPoint(double x, double y, double z, int lightLevel) {}

    private static final double MAX_SHIP_RANGE_SQ = 240.0 * 240.0;
    private static final double MAX_EMITTER_RANGE_SQ = 160.0 * 160.0;
    private static final double MAX_QUERY_RANGE_SQ = 48.0 * 48.0;
    private static final int CHUNK_RESCAN_TICKS = 10;
    private static final int MAX_ACTIVE_WORLD_LIGHTS = 128;
    private static final int CLIENT_LIGHT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final Direction[] NEIGHBORS = new Direction[]{
            Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN
    };
    @SuppressWarnings("deprecation")
    private static final Predicate<BlockState> HAS_EMISSION = state -> state.getLightEmission() > 0;

    private static final List<LightSourceProvider> PROVIDERS = new CopyOnWriteArrayList<>();
    private static final Map<BlockPos, Integer> ACTIVE_WORLD_LIGHTS = new HashMap<>();
    private static final Map<UUID, Long2ObjectMap<CachedChunk>> PLOT_CHUNK_CACHE = new HashMap<>();
    private static final List<DynamicLightPoint> ACTIVE_DYNAMIC_EMITTERS = new ArrayList<>();
    private static final Map<BlockPos, Integer> DESIRED_LIGHTS_SCRATCH = new HashMap<>();
    private static final List<DynamicLightPoint> DYNAMIC_POINTS_SCRATCH = new ArrayList<>();
    private static final Set<UUID> SEEN_SHIPS_SCRATCH = new HashSet<>();
    private static final Set<Long> SEEN_CHUNKS_SCRATCH = new HashSet<>();
    private static final Vector3d SCRATCH_LOCAL = new Vector3d();
    private static final Vector3d SCRATCH_WORLD = new Vector3d();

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

        collectPlotLights(level, camPos, desiredLights, dynamicPoints);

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
        PLOT_CHUNK_CACHE.clear();
        ACTIVE_DYNAMIC_EMITTERS.clear();
    }

    public static void clearAll() {
        Minecraft mc = Minecraft.getInstance();
        clearForLevel(mc.level);
    }

    private static void collectPlotLights(
            ClientLevel level,
            Vec3 camPos,
            Map<BlockPos, Integer> output,
            List<DynamicLightPoint> dynamicPoints
    ) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            PLOT_CHUNK_CACHE.clear();
            return;
        }

        long gameTime = level.getGameTime();
        Set<UUID> seenShips = SEEN_SHIPS_SCRATCH;
        seenShips.clear();
        Vector3d scratchLocal = SCRATCH_LOCAL;
        Vector3d scratchWorld = SCRATCH_WORLD;

        for (SubLevel sl : container.getAllSubLevels()) {
            if (!(sl instanceof ClientSubLevel csl) || csl.isRemoved()) continue;

            UUID shipId = csl.getUniqueId();
            seenShips.add(shipId);

            Pose3dc pose = csl.renderPose();
            if (pose == null) continue;
            Vector3dc shipCenter = pose.position();
            double shipDistSq = camPos.distanceToSqr(shipCenter.x(), shipCenter.y(), shipCenter.z());
            if (shipDistSq > MAX_SHIP_RANGE_SQ) continue;

            ClientLevelPlot plot = csl.getPlot();
            if (plot == null) continue;

            Long2ObjectMap<CachedChunk> shipCache = PLOT_CHUNK_CACHE.computeIfAbsent(shipId, id -> new Long2ObjectOpenHashMap<>());
            Set<Long> seenChunks = SEEN_CHUNKS_SCRATCH;
            seenChunks.clear();

            for (PlotChunkHolder holder : plot.getLoadedChunks()) {
                if (holder == null) continue;
                LevelChunk chunk = holder.getChunk();
                if (chunk == null || chunk.isEmpty()) continue;

                long chunkKey = chunk.getPos().toLong();
                seenChunks.add(chunkKey);

                CachedChunk cached = shipCache.get(chunkKey);
                if (cached == null || Math.abs(gameTime - cached.scannedGameTime) >= CHUNK_RESCAN_TICKS) {
                    cached = new CachedChunk(gameTime, scanChunkEmitters(chunk));
                    shipCache.put(chunkKey, cached);
                }

                for (LocalEmitter emitter : cached.emitters) {
                    scratchLocal.set(emitter.x + 0.5, emitter.y + 0.5, emitter.z + 0.5);
                    pose.transformPosition(scratchLocal, scratchWorld);
                    double distSq = camPos.distanceToSqr(scratchWorld.x, scratchWorld.y, scratchWorld.z);
                    if (distSq <= MAX_QUERY_RANGE_SQ && dynamicPoints.size() < MAX_ACTIVE_WORLD_LIGHTS * 2) {
                        dynamicPoints.add(new DynamicLightPoint(scratchWorld.x, scratchWorld.y, scratchWorld.z, Mth.clamp(emitter.lightLevel, 1, 15)));
                    }
                    if (output != null && distSq <= MAX_EMITTER_RANGE_SQ) {
                        addLightSample(level, new Vec3(scratchWorld.x, scratchWorld.y, scratchWorld.z), emitter.lightLevel, output);
                    }
                }
            }

            if (!shipCache.isEmpty()) {
                var it = shipCache.long2ObjectEntrySet().iterator();
                while (it.hasNext()) {
                    if (!seenChunks.contains(it.next().getLongKey())) {
                        it.remove();
                    }
                }
            }
        }

        if (!PLOT_CHUNK_CACHE.isEmpty()) {
            Iterator<UUID> shipIt = PLOT_CHUNK_CACHE.keySet().iterator();
            while (shipIt.hasNext()) {
                if (!seenShips.contains(shipIt.next())) {
                    shipIt.remove();
                }
            }
        }
    }

    // берем только по одному самому яркому блоку на ячейку 2x2x2 чтобы стены из ламп не вещали свет
    @SuppressWarnings("deprecation")
    private static List<LocalEmitter> scanChunkEmitters(LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int minY = chunk.getMinBuildHeight();

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Int2IntOpenHashMap bestCellIndex = new Int2IntOpenHashMap();
        bestCellIndex.defaultReturnValue(-1);
        List<LocalEmitter> emitters = new ArrayList<>();

        for (int sIdx = 0; sIdx < sections.length; sIdx++) {
            LevelChunkSection section = sections[sIdx];
            if (section == null || section.hasOnlyAir() || !section.maybeHas(HAS_EMISSION)) {
                continue;
            }

            int secBaseY = chunk.getSectionYFromSectionIndex(sIdx) << 4;
            for (int ly = 0; ly < 16; ly++) {
                int wy = secBaseY + ly;
                for (int lz = 0; lz < 16; lz++) {
                    int wz = baseZ + lz;
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState state = section.getBlockState(lx, ly, lz);
                        if (state.getLightEmission() <= 0) continue;

                        int wx = baseX + lx;
                        cursor.set(wx, wy, wz);
                        int emission = Math.min(15, state.getLightEmission(chunk, cursor));
                        if (emission <= 0) continue;

                        int cellKey = packLocalCellKey(lx >> 1, (wy - minY) >> 1, lz >> 1);
                        int existingIdx = bestCellIndex.get(cellKey);
                        if (existingIdx < 0) {
                            bestCellIndex.put(cellKey, emitters.size());
                            emitters.add(new LocalEmitter(wx, wy, wz, emission));
                        } else if (emission > emitters.get(existingIdx).lightLevel) {
                            emitters.set(existingIdx, new LocalEmitter(wx, wy, wz, emission));
                        }
                    }
                }
            }
        }

        return emitters.isEmpty() ? List.of() : List.copyOf(emitters);
    }

    private static int packLocalCellKey(int cx, int cy, int cz) {
        return ((cy & 0xFFFF) << 6) | ((cz & 7) << 3) | (cx & 7);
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
