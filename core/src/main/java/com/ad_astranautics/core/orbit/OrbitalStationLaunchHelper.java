package com.ad_astranautics.core.orbit;

import com.ad_astranautics.core.AdAstranauticsMod;
import com.ad_astranautics.core.flag.FlagColorHelper;
import com.ad_astranautics.core.flag.FlagItemData;
import com.ad_astranautics.core.flag.FlagWaypointEntry;
import com.ad_astranautics.core.flag.FlagWaypointManager;
import com.ad_astranautics.core.flag.FlagWaypointSavedData;
import com.ad_astranautics.core.network.OrbitalNoticePayload;
import com.ad_astranautics.core.sable.plot.PlotStructureSpawner;
import com.ad_astranautics.core.space.SpaceChunkStreamer;
import com.ad_astranautics.core.util.SpaceUtil;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import earth.terrarium.adastra.common.blockentities.flag.FlagBlockEntity;
import earth.terrarium.adastra.common.blocks.FlagBlock;
import earth.terrarium.adastra.common.config.AdAstraConfig;
import earth.terrarium.adastra.common.entities.vehicles.Lander;
import earth.terrarium.adastra.common.entities.vehicles.Rocket;
import earth.terrarium.adastra.common.registry.ModEntityTypes;
import earth.terrarium.adastra.common.tags.ModFluidTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class OrbitalStationLaunchHelper {

    public static final TagKey<Item> TAG_IRON_PLATES = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("ad_astra", "iron_plates"));
    public static final TagKey<Item> TAG_STEEL_INGOTS = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("ad_astra", "steel_ingots"));
    public static final TagKey<Item> TAG_DESH_INGOTS = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("ad_astra", "desh_ingots"));
    public static final TagKey<Item> TAG_DESH_PLATES = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("ad_astra", "desh_plates"));
    public static final TagKey<Item> TAG_FLAGS = TagKey.create(
            Registries.ITEM, ResourceLocation.fromNamespaceAndPath("ad_astra", "flags"));

    public record IngredientReq(TagKey<Item> tag, int required, String fallbackItemId, Component fallbackName) {}

    public static final List<IngredientReq> STATION_INGREDIENTS = List.of(
            new IngredientReq(TAG_IRON_PLATES, 64, "ad_astra:iron_plate", Component.translatable("item.ad_astra.iron_plate")),
            new IngredientReq(TAG_STEEL_INGOTS, 32, "ad_astra:steel_ingot", Component.translatable("item.ad_astra.steel_ingot")),
            new IngredientReq(TAG_DESH_INGOTS, 32, "ad_astra:desh_ingot", Component.translatable("item.ad_astra.desh_ingot")),
            new IngredientReq(TAG_DESH_PLATES, 32, "ad_astra:desh_plate", Component.translatable("item.ad_astra.desh_plate")),
            new IngredientReq(TAG_FLAGS, 1, "ad_astra:white_flag", Component.translatable("ad_astranautics.rocket_orbit.any_flag"))
    );

    public record MissingIngredient(ItemStack icon, Component name, int missingCount) {}

    public record IngredientStatus(ItemStack icon, Component name, int have, int required, boolean isFlag) {
        public boolean satisfied() {
            return have >= required;
        }
    }

    public record RequirementCheck(
            boolean validDimension,
            boolean notLaunched,
            boolean hasFuel,
            List<MissingIngredient> missing
    ) {
        public boolean canLaunch() {
            return validDimension && notLaunched && hasFuel && missing.isEmpty();
        }
    }

    private static final int CARGO_START_SLOT = 2;
    private static final int CARGO_END_SLOT = 10;
    private static final int LANDER_CARGO_START_SLOT = 3;
    private static final double ARRIVAL_START_ALTITUDE = 1350.0;
    private static final double ARRIVAL_TARGET_ALTITUDE = 850.0;
    private static final int ARRIVAL_DURATION_TICKS = 60;
    private static final double STATION_CELL_SPACING = 5000.0;

    private record ReservedCell(double x, double z, ChunkPos ticketChunk, long createdAtMs) {}

    private static final long RESERVATION_TTL_MS = 300_000L;
    private static final Object ORBITAL_CELL_LOCK = new Object();
    private static final java.util.Map<UUID, ReservedCell> RESERVED_ORBITAL_CELLS = new java.util.concurrent.ConcurrentHashMap<>();
    // через 300 тиков без игроков мир засыпает, одних тикетов чанков не хватает без resetEmptyTime
    private static final java.util.Map<UUID, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>> ACTIVE_MISSION_LEVELS =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static void registerActiveMission(UUID rocketId, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {
        if (rocketId != null && dim != null) {
            ACTIVE_MISSION_LEVELS.put(rocketId, dim);
        }
    }

    public static void unregisterActiveMission(UUID rocketId) {
        if (rocketId != null) {
            ACTIVE_MISSION_LEVELS.remove(rocketId);
        }
    }

    public static void keepActiveMissionLevelsAwake(MinecraftServer server) {
        if (server == null || ACTIVE_MISSION_LEVELS.isEmpty()) {
            return;
        }
        for (net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim : new java.util.HashSet<>(ACTIVE_MISSION_LEVELS.values())) {
            ServerLevel level = server.getLevel(dim);
            if (level != null) {
                level.resetEmptyTime();
            }
        }
    }

    public static void cleanUp() {
        RESERVED_ORBITAL_CELLS.clear();
        ACTIVE_MISSION_LEVELS.clear();
    }

    private OrbitalStationLaunchHelper() {}

    public static List<ItemStack> getAllFlagIcons() {
        List<ItemStack> flags = new ArrayList<>();
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(TAG_FLAGS)) {
            flags.add(new ItemStack(holder.value()));
        }
        if (flags.isEmpty()) {
            flags.add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("ad_astra", "white_flag"))));
        }
        return flags;
    }

    public static List<IngredientStatus> getIngredientStatuses(Rocket rocket, @Nullable AbstractContainerMenu menu) {
        if (rocket == null) return List.of();
        List<IngredientStatus> list = new ArrayList<>(STATION_INGREDIENTS.size());
        for (IngredientReq req : STATION_INGREDIENTS) {
            int have = countMatching(rocket, menu, req.tag());
            ItemStack icon = resolveIcon(req);
            boolean isFlag = req.tag().equals(TAG_FLAGS);
            Component name = isFlag ? req.fallbackName() : (icon.isEmpty() ? req.fallbackName() : icon.getHoverName());
            list.add(new IngredientStatus(icon, name, have, req.required(), isFlag));
        }
        return list;
    }

    public static RequirementCheck checkRequirements(Rocket rocket) {
        return checkRequirements(rocket, null);
    }

    public static RequirementCheck checkRequirements(Rocket rocket, @Nullable AbstractContainerMenu menu) {
        if (rocket == null || rocket.tier() != 1) {
            return new RequirementCheck(false, false, false, List.of());
        }
        String dimId = rocket.level().dimension().location().toString();
        boolean validDim = !SpaceUtil.isSpaceLevel(rocket.level()) && OrbitManager.getPlanet(dimId) != null;
        boolean notLaunched = !rocket.isLaunching() && !rocket.hasLaunched()
                && (!(rocket instanceof OrbitalMissionRocket omr) || !omr.ad_astranautics$isOrbitalMission());
        boolean hasFuel = hasRocketFuel(rocket);

        List<MissingIngredient> missing = new ArrayList<>();
        for (IngredientReq req : STATION_INGREDIENTS) {
            int have = countMatching(rocket, menu, req.tag());
            if (have < req.required()) {
                ItemStack icon = resolveIcon(req);
                Component name = icon.isEmpty() ? req.fallbackName() : icon.getHoverName();
                missing.add(new MissingIngredient(icon, name, req.required() - have));
            }
        }
        return new RequirementCheck(validDim, notLaunched, hasFuel, missing);
    }

    private static boolean hasRocketFuel(Rocket rocket) {
        if (!rocket.level().isClientSide()) {
            return rocket.hasEnoughFuel();
        }
        long fuel = rocket.getEntityData().get(Rocket.FUEL);
        if (fuel <= 0L) return false;
        String fuelType = rocket.getEntityData().get(Rocket.FUEL_TYPE);
        ResourceLocation fluidId = fuelType != null && !fuelType.isEmpty() ? ResourceLocation.tryParse(fuelType) : null;
        boolean efficient = false;
        if (fluidId != null) {
            Fluid fluid = BuiltInRegistries.FLUID.get(fluidId);
            efficient = fluid.builtInRegistryHolder().is(ModFluidTags.EFFICIENT_FUEL);
        }
        long required = efficient ? AdAstraConfig.launchEfficientFuelCost : AdAstraConfig.launchFuelCost;
        return fuel >= required;
    }

    private static int countMatching(Rocket rocket, @Nullable AbstractContainerMenu menu, TagKey<Item> tag) {
        int total = 0;
        if (menu != null) {
            Container rocketInv = rocket.inventory();
            for (var slot : menu.slots) {
                if (slot.container == rocketInv && slot.getContainerSlot() >= CARGO_START_SLOT) {
                    ItemStack stack = slot.getItem();
                    if (!stack.isEmpty() && matchesTagOrFlag(stack, tag)) {
                        total += stack.getCount();
                    }
                }
            }
            return total;
        }
        Container inv = rocket.inventory();
        for (int i = CARGO_START_SLOT; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && matchesTagOrFlag(stack, tag)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static boolean matchesTagOrFlag(ItemStack stack, TagKey<Item> tag) {
        if (stack.is(tag)) return true;
        if (tag.equals(TAG_FLAGS) && stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof FlagBlock) {
            return true;
        }
        return false;
    }

    private static ItemStack resolveIcon(IngredientReq req) {
        for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(req.tag())) {
            return new ItemStack(holder.value());
        }
        Item fallback = BuiltInRegistries.ITEM.get(ResourceLocation.parse(req.fallbackItemId()));
        return new ItemStack(fallback);
    }

    public static boolean launchOrbitalMission(ServerPlayer player, Rocket rocket) {
        if (player == null || rocket == null || rocket.level().isClientSide()) return false;
        RequirementCheck check = checkRequirements(rocket);
        if (!check.canLaunch()) {
            return false;
        }

        ItemStack flagStack = consumeRequirements(rocket.inventory());
        if (flagStack.isEmpty()) {
            return false;
        }

        rocket.ejectPassengers();
        if (rocket.level() instanceof ServerLevel originLevel) {
            ChunkPos cp = new ChunkPos(rocket.blockPosition());
            originLevel.getChunkSource().addRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, cp, 2, rocket.getUUID());
            originLevel.resetEmptyTime();
            registerActiveMission(rocket.getUUID(), originLevel.dimension());
        }
        if (rocket instanceof OrbitalMissionRocket omr) {
            omr.ad_astranautics$startOrbitalMission(
                    flagStack,
                    player.getUUID(),
                    player.getGameProfile().getName(),
                    rocket.level().dimension().location().toString()
            );
        }
        rocket.initiateLaunchSequence();
        player.closeContainer();
        return true;
    }

    private static ItemStack consumeRequirements(Container inv) {
        // сначала проверяем все слоты, чтобы при нехватке не списать часть ресурсов
        for (IngredientReq req : STATION_INGREDIENTS) {
            int available = 0;
            for (int i = CARGO_START_SLOT; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!stack.isEmpty() && matchesTagOrFlag(stack, req.tag())) {
                    available += stack.getCount();
                    if (available >= req.required()) break;
                }
            }
            if (available < req.required()) {
                return ItemStack.EMPTY;
            }
        }

        ItemStack capturedFlag = ItemStack.EMPTY;
        for (IngredientReq req : STATION_INGREDIENTS) {
            int remaining = req.required();
            for (int i = CARGO_START_SLOT; i < inv.getContainerSize() && remaining > 0; i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.isEmpty() || !matchesTagOrFlag(stack, req.tag())) continue;
                int take = Math.min(remaining, stack.getCount());
                if (req.tag().equals(TAG_FLAGS) && capturedFlag.isEmpty()) {
                    capturedFlag = stack.copyWithCount(1);
                }
                stack.shrink(take);
                if (stack.isEmpty()) {
                    inv.setItem(i, ItemStack.EMPTY);
                }
                remaining -= take;
            }
        }
        inv.setChanged();
        return capturedFlag;
    }

    public static void transitionRocketToSpace(Rocket rocket) {
        if (rocket == null || !(rocket.level() instanceof ServerLevel originLevel) || !(rocket instanceof OrbitalMissionRocket omr)) {
            return;
        }
        MinecraftServer server = originLevel.getServer();
        ServerLevel space = server.getLevel(SpaceUtil.SPACE);
        if (space == null) {
            rocket.discard();
            return;
        }

        OrbitManager.Planet planet = OrbitManager.getPlanet(omr.ad_astranautics$getOriginDimension());
        if (planet == null) {
            planet = OrbitManager.getPlanet("earth");
        }

        double limit = PlanetFrame.maxFaceUV(planet);
        double u = PlanetFrame.foldToFaceRange(rocket.getX(), limit);
        double v = PlanetFrame.foldToFaceRange(rocket.getZ(), limit);
        Vec3 startPos;
        Vec3 targetPos;
        ChunkPos ticketChunk;
        synchronized (ORBITAL_CELL_LOCK) {
            double[] cellUV = findFreeOrbitalCell(server, space, planet, u, v, limit);
            startPos = PlanetFrame.computeSpaceExitPos(planet, PlanetFrame.CubeFace.TOP, cellUV[0], cellUV[1], ARRIVAL_START_ALTITUDE);
            targetPos = PlanetFrame.computeSpaceExitPos(planet, PlanetFrame.CubeFace.TOP, cellUV[0], cellUV[1], ARRIVAL_TARGET_ALTITUDE);
            ticketChunk = new ChunkPos(Mth.floor(targetPos.x) >> 4, Mth.floor(targetPos.z) >> 4);
            RESERVED_ORBITAL_CELLS.put(rocket.getUUID(), new ReservedCell(targetPos.x, targetPos.z, ticketChunk, System.currentTimeMillis()));
        }

        ChunkPos originCp = new ChunkPos(rocket.blockPosition());
        originLevel.getChunkSource().removeRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, originCp, 2, rocket.getUUID());
        unregisterActiveMission(rocket.getUUID());

        space.getChunkSource().addRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, ticketChunk, 2, rocket.getUUID());
        space.resetEmptyTime();

        if (rocket.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(
                space, startPos, Vec3.ZERO, rocket.getYRot(), rocket.getXRot(),
                net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING)) instanceof Rocket spaceRocket
                && spaceRocket instanceof OrbitalMissionRocket spaceOmr) {
            if (!spaceRocket.getUUID().equals(rocket.getUUID())) {
                space.getChunkSource().removeRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, ticketChunk, 2, rocket.getUUID());
                space.getChunkSource().addRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, ticketChunk, 2, spaceRocket.getUUID());
                RESERVED_ORBITAL_CELLS.remove(rocket.getUUID());
            }
            registerActiveMission(spaceRocket.getUUID(), space.dimension());
            RESERVED_ORBITAL_CELLS.put(spaceRocket.getUUID(), new ReservedCell(targetPos.x, targetPos.z, ticketChunk, System.currentTimeMillis()));
            spaceOmr.ad_astranautics$beginSpaceArrival(targetPos.y, ARRIVAL_DURATION_TICKS);
            spaceRocket.setDeltaMovement(0.0, -0.55, 0.0);
        } else {
            space.getChunkSource().removeRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, ticketChunk, 2, rocket.getUUID());
            RESERVED_ORBITAL_CELLS.remove(rocket.getUUID());
        }
    }

    public static void tickSpaceArrival(Rocket rocket, OrbitalMissionRocket omr) {
        if (!(rocket.level() instanceof ServerLevel space)) return;
        int ticks = omr.ad_astranautics$getSpaceArrivalTicks();
        double targetY = omr.ad_astranautics$getArrivalTargetY();

        if (ticks <= 1 || rocket.getY() <= targetY + 0.5) {
            completeStationArrival(space, rocket, omr);
            return;
        }

        omr.ad_astranautics$setSpaceArrivalTicks(ticks - 1);
        double dy = targetY - rocket.getY();
        double stepY = dy / Math.max(1, ticks);
        rocket.setPos(rocket.getX(), rocket.getY() + stepY, rocket.getZ());
        rocket.setDeltaMovement(0.0, stepY, 0.0);
        rocket.spawnRocketParticles();
    }

    private static void completeStationArrival(ServerLevel space, Rocket rocket, OrbitalMissionRocket omr) {
        MinecraftServer server = space.getServer();
        Vec3 pos = rocket.position();
        ChunkPos chunkPos = new ChunkPos(Mth.floor(pos.x) >> 4, Mth.floor(pos.z) >> 4);

        OrbitManager.Planet planet = OrbitManager.getPlanet(omr.ad_astranautics$getOriginDimension());
        if (planet == null) {
            planet = OrbitManager.getPlanet("earth");
        }

        FlagItemData.FlagConfig flagCfg = FlagItemData.readFromStack(omr.ad_astranautics$getMissionFlag());
        String stationName = (flagCfg.configured() && !flagCfg.name().isBlank())
                ? flagCfg.name()
                : "Orbital Station";
        StructureTemplate template = PlotStructureSpawner.resolveStructureTemplate(
                space, PlotStructureSpawner.AD_ASTRA_SPACE_STATION);

        ServerSubLevel station = null;
        if (template != null) {
            station = PlotStructureSpawner.spawnStructure(space, template, pos, stationName);
        } else {
            AdAstranauticsMod.LOGGER.error("[OrbitalStation] Missing structure template {}", PlotStructureSpawner.AD_ASTRA_SPACE_STATION);
        }

        if (station != null) {
            if (planet != null) {
                OrbitalMechanics.lockToOrbit(station, planet, true);
            }

            BoundingBox3ic box = station.getPlot().getBoundingBox();
            int centerX = (box.minX() + box.maxX()) / 2;
            int centerZ = (box.minZ() + box.maxZ()) / 2;
            int roofY = findTopSolidY(space, centerX, centerZ, box.minY(), box.maxY());
            int floorY = findEnclosedRoomFloorY(space, centerX, centerZ, box.minY(), box.maxY());

            placeFlagAndWaypoint(server, space, station, omr, planet, centerX, roofY, centerZ);
            int[] landerSpot = findClearLanderSpot(space, centerX, floorY, centerZ, box);
            spawnLanderOnStation(space, station, rocket, landerSpot[0] + 0.5, landerSpot[1] + 1.0, landerSpot[2] + 0.5);
        }

        ReservedCell reserved = RESERVED_ORBITAL_CELLS.remove(rocket.getUUID());
        unregisterActiveMission(rocket.getUUID());
        ChunkPos ticketChunk = reserved != null ? reserved.ticketChunk() : chunkPos;
        rocket.discard();
        space.getChunkSource().removeRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, ticketChunk, 2, rocket.getUUID());
    }

    private static int findEnclosedRoomFloorY(ServerLevel level, int x, int z, int minY, int maxY) {
        // ищем комнату внутри станции: минимум 3 блока воздуха над твёрдым полом и потолок/крыша сверху
        for (int y = maxY - 3; y >= minY + 1; y--) {
            if (isClearEnclosedColumn(level, x, y - 1, z, maxY)) {
                return y - 1;
            }
        }
        return findTopSolidY(level, x, z, minY, maxY);
    }

    private static int findTopSolidY(ServerLevel level, int x, int z, int minY, int maxY) {
        for (int y = maxY; y >= minY; y--) {
            BlockState st = level.getBlockState(new BlockPos(x, y, z));
            if (!st.isAir()) {
                return y;
            }
        }
        return minY;
    }

    private static boolean hasCeilingAbove(ServerLevel level, int x, int startY, int maxY, int z) {
        for (int cy = startY; cy <= maxY; cy++) {
            if (!level.getBlockState(new BlockPos(x, cy, z)).isAir()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isClearEnclosedColumn(ServerLevel level, int x, int floorY, int z, int maxY) {
        if (floorY + 4 > maxY) {
            return false;
        }
        if (level.getBlockState(new BlockPos(x, floorY, z)).isAir()) {
            return false;
        }
        for (int dy = 1; dy <= 3; dy++) {
            if (!level.getBlockState(new BlockPos(x, floorY + dy, z)).isAir()) {
                return false;
            }
        }
        return hasCeilingAbove(level, x, floorY + 4, maxY, z);
    }

    private static int[] findClearLanderSpot(ServerLevel level, int centerX, int refFloorY, int centerZ, BoundingBox3ic box) {
        int[][] offsets = {
                {-1, 0}, {0, -1}, {0, 1}, {-2, 0},
                {2, 0}, {0, 2}, {0, -2}, {-1, -1},
                {-1, 1}, {-2, 1}, {-2, -1}, {1, -1},
                {1, 1}, {2, 1}, {2, -1}, {3, 0}, {-3, 0}
        };
        int[] fallback = null;
        for (int[] off : offsets) {
            int lx = Mth.clamp(centerX + off[0], box.minX() + 1, box.maxX() - 1);
            int lz = Mth.clamp(centerZ + off[1], box.minZ() + 1, box.maxZ() - 1);
            int floorY = findEnclosedRoomFloorY(level, lx, lz, box.minY(), box.maxY());
            if (!isClearEnclosedColumn(level, lx, floorY, lz, box.maxY())) {
                continue;
            }
            if (fallback == null) {
                fallback = new int[] { lx, floorY, lz };
            }
            if (hasClearNeighbors(level, lx, floorY, lz)) {
                return new int[] { lx, floorY, lz };
            }
        }
        return fallback != null ? fallback : new int[] { Math.max(box.minX() + 1, centerX - 1), refFloorY, centerZ };
    }

    private static boolean hasClearNeighbors(ServerLevel level, int x, int floorY, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = 1; dy <= 2; dy++) {
                    if (!level.getBlockState(new BlockPos(x + dx, floorY + dy, z + dz)).isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void spawnLanderOnStation(
            ServerLevel space,
            ServerSubLevel station,
            Rocket sourceRocket,
            double localX,
            double localY,
            double localZ
    ) {
        Lander lander = ModEntityTypes.LANDER.get().create(space);
        if (lander == null) return;
        Container srcInv = sourceRocket.inventory();
        Container dstInv = lander.inventory();
        for (int i = 0; i < Math.min(CARGO_START_SLOT, srcInv.getContainerSize()); i++) {
            ItemStack leftover = srcInv.getItem(i);
            int dstSlot = 1 + i;
            if (!leftover.isEmpty() && dstSlot < LANDER_CARGO_START_SLOT && dstInv.getItem(dstSlot).isEmpty()) {
                dstInv.setItem(dstSlot, leftover.copy());
            }
        }
        for (int i = CARGO_START_SLOT; i < Math.min(CARGO_END_SLOT, srcInv.getContainerSize()); i++) {
            ItemStack leftover = srcInv.getItem(i);
            int dstSlot = LANDER_CARGO_START_SLOT + (i - CARGO_START_SLOT);
            if (!leftover.isEmpty() && dstSlot < dstInv.getContainerSize()) {
                dstInv.setItem(dstSlot, leftover.copy());
            }
        }
        dstInv.setChanged();
        // спавним капсулу в координатах плота станции внутри комнаты, чтобы стояла на блоках как стойка для брони
        lander.moveTo(localX, localY, localZ, 0.0f, 0.0f);
        lander.syncPacketPositionCodec(localX, localY, localZ);
        lander.setDeltaMovement(Vec3.ZERO);
        lander.setOnGround(true);
        lander.setNoGravity(false);
        if (lander instanceof EntityMovementExtension ext) {
            ext.sable$setTrackingSubLevel(null);
        }
        space.addFreshEntity(lander);
    }

    private static void placeFlagAndWaypoint(
            MinecraftServer server,
            ServerLevel space,
            ServerSubLevel station,
            OrbitalMissionRocket omr,
            @Nullable OrbitManager.Planet planet,
            int flagX,
            int floorY,
            int flagZ
    ) {
        ItemStack flagStack = omr.ad_astranautics$getMissionFlag();
        Block flagBlock = null;
        if (!flagStack.isEmpty() && flagStack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof FlagBlock) {
            flagBlock = bi.getBlock();
        }
        if (flagBlock == null) {
            flagBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("ad_astra", "white_flag"));
        }

        BlockPos lowerPos = new BlockPos(flagX, floorY + 1, flagZ);
        BlockPos upperPos = lowerPos.above();

        BlockState lowerState = flagBlock.defaultBlockState().setValue(FlagBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upperState = flagBlock.defaultBlockState().setValue(FlagBlock.HALF, DoubleBlockHalf.UPPER);
        space.setBlock(lowerPos, lowerState, Block.UPDATE_ALL);
        space.setBlock(upperPos, upperState, Block.UPDATE_ALL);

        UUID ownerId = omr.ad_astranautics$getMissionOwnerId();
        String ownerName = omr.ad_astranautics$getMissionOwnerName();
        if (ownerId != null && space.getBlockEntity(upperPos) instanceof FlagBlockEntity flagBe) {
            flagBe.setOwner(new ResolvableProfile(new GameProfile(ownerId, ownerName == null ? "" : ownerName)));
            flagBe.setChanged();
        }

        FlagItemData.FlagConfig flagCfg = FlagItemData.readFromStack(flagStack);
        // выключенный вручную флаг уважаем, а для ненастроенного ставим метку станции по умолчанию
        if (flagCfg.configured() && !com.ad_astranautics.core.flag.FlagWaypointPresets.isEnabled(flagCfg.maxDistance())) {
            return;
        }
        String waypointName;
        int waypointDistance;
        List<ResourceLocation> visibleDims;
        if (flagCfg.configured()) {
            waypointName = flagCfg.name() == null ? "" : flagCfg.name().trim();
            waypointDistance = flagCfg.maxDistance();
            visibleDims = flagCfg.visibleDimensions();
        } else {
            String autoBase = nextOrbitStationName(server, planet);
            String ownerPrefix = (ownerName != null && !ownerName.isBlank()) ? ownerName.trim() + " " : "";
            waypointName = ownerPrefix + autoBase;
            if (waypointName.length() > com.ad_astranautics.core.flag.FlagWaypointPresets.MAX_NAME_LENGTH) {
                waypointName = autoBase;
            }
            waypointDistance = -1;
            visibleDims = List.of();
        }
        String blockId = BuiltInRegistries.BLOCK.getKey(flagBlock).toString();
        int colorRgb = FlagColorHelper.resolveColorRgb(flagBlock);
        Vec3 worldPos = station.logicalPose().transformPosition(new Vec3(
                upperPos.getX() + FlagWaypointEntry.LOCAL_OFFSET_X,
                upperPos.getY() + FlagWaypointEntry.LOCAL_OFFSET_Y,
                upperPos.getZ() + FlagWaypointEntry.LOCAL_OFFSET_Z
        ));
        FlagWaypointEntry entry = new FlagWaypointEntry(
                UUID.randomUUID(),
                space.dimension(),
                upperPos.immutable(),
                station.getUniqueId(),
                ownerId,
                ownerName == null ? "" : ownerName,
                blockId,
                colorRgb,
                waypointName,
                waypointDistance,
                false,
                space.dimension(),
                worldPos.x,
                worldPos.y,
                worldPos.z
        );
        if (!visibleDims.isEmpty()) {
            entry.setVisibleDimensions(visibleDims);
        }
        FlagWaypointSavedData.get(server).put(entry);
        FlagWaypointManager.syncAllOnlinePlayers(server, true);
    }

    private static String nextOrbitStationName(MinecraftServer server, @Nullable OrbitManager.Planet planet) {
        String planetKey = (planet != null && planet.name != null && !planet.name.isEmpty())
                ? planet.name.toLowerCase(java.util.Locale.ROOT)
                : "earth";
        String prefix = planetKey + " space station ";
        Set<Integer> usedNumbers = new java.util.HashSet<>();
        for (FlagWaypointEntry entry : FlagWaypointSavedData.get(server).allEntries()) {
            String n = entry.getName().trim().toLowerCase(java.util.Locale.ROOT);
            int idx = n.indexOf(prefix);
            if (idx >= 0) {
                try {
                    int num = Integer.parseInt(n.substring(idx + prefix.length()).trim());
                    if (num >= 1) {
                        usedNumbers.add(num);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        int candidate = 1;
        while (usedNumbers.contains(candidate)) {
            candidate++;
        }
        return prefix + candidate;
    }

    private static double[] findFreeOrbitalCell(
            MinecraftServer server,
            ServerLevel space,
            OrbitManager.Planet planet,
            double baseU,
            double baseV,
            double limit
    ) {
        List<double[]> occupiedXZ = new ArrayList<>();
        double maxOrbit = OrbitalMechanics.maxOrbitAltitude(planet);

        var container = dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer.getContainer(space);
        if (container != null) {
            for (ServerSubLevel ssl : container.getAllSubLevels()) {
                if (ssl == null || ssl.isRemoved()) continue;
                var p = ssl.logicalPose().position();
                Vec3 local = OrbitManager.getPlanetPositionFromSpace(planet.name, p.x(), p.y(), p.z());
                if (PlanetFrame.surfaceDistanceToCube(planet, local) <= maxOrbit) {
                    occupiedXZ.add(new double[] { p.x(), p.z() });
                }
            }
        }
        for (FlagWaypointEntry entry : FlagWaypointSavedData.get(server).allEntries()) {
            if (!SpaceUtil.SPACE.equals(entry.getCurrentDim())) continue;
            Vec3 local = OrbitManager.getPlanetPositionFromSpace(planet.name, entry.getWorldX(), entry.getWorldY(), entry.getWorldZ());
            if (PlanetFrame.surfaceDistanceToCube(planet, local) <= maxOrbit) {
                occupiedXZ.add(new double[] { entry.getWorldX(), entry.getWorldZ() });
            }
        }
        // учитываем ещё спускающиеся в космосе ракеты-миссии и зарезервированные ячейки
        for (var e : space.getAllEntities()) {
            if (e instanceof Rocket r && r.isAlive() && r instanceof OrbitalMissionRocket omr && omr.ad_astranautics$isOrbitalMission()) {
                occupiedXZ.add(new double[] { r.getX(), r.getZ() });
            }
        }
        long nowMs = System.currentTimeMillis();
        RESERVED_ORBITAL_CELLS.entrySet().removeIf(entry -> {
            ReservedCell cell = entry.getValue();
            var e = space.getEntity(entry.getKey());
            boolean expired = (nowMs - cell.createdAtMs()) > RESERVATION_TTL_MS;
            boolean gone = (e != null && !e.isAlive())
                    || (e == null && (space.hasChunk(cell.ticketChunk().x, cell.ticketChunk().z) || expired));
            if (gone) {
                space.getChunkSource().removeRegionTicket(SpaceChunkStreamer.ORBITAL_MISSION_CHUNKS, cell.ticketChunk(), 2, entry.getKey());
                return true;
            }
            return false;
        });
        for (ReservedCell reserved : RESERVED_ORBITAL_CELLS.values()) {
            occupiedXZ.add(new double[] { reserved.x(), reserved.z() });
        }

        double minDistSq = STATION_CELL_SPACING * STATION_CELL_SPACING;
        double safeLimit = Math.max(512.0, limit - 512.0);
        int maxRing = Math.max(1, (int) Math.ceil((2.0 * safeLimit) / STATION_CELL_SPACING));

        for (int ring = 0; ring <= maxRing; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (ring > 0 && Math.abs(dx) != ring && Math.abs(dz) != ring) continue;
                    double candU = Mth.clamp(baseU + dx * STATION_CELL_SPACING, -safeLimit, safeLimit);
                    double candV = Mth.clamp(baseV + dz * STATION_CELL_SPACING, -safeLimit, safeLimit);
                    Vec3 candWorld = PlanetFrame.computeSpaceExitPos(
                            planet, PlanetFrame.CubeFace.TOP, candU, candV, ARRIVAL_TARGET_ALTITUDE);
                    boolean free = true;
                    for (double[] occ : occupiedXZ) {
                        double ox = candWorld.x - occ[0];
                        double oz = candWorld.z - occ[1];
                        if (ox * ox + oz * oz < minDistSq) {
                            free = false;
                            break;
                        }
                    }
                    if (free) {
                        return new double[] { candU, candV };
                    }
                }
            }
        }
        return new double[] { Mth.clamp(baseU, -safeLimit, safeLimit), Mth.clamp(baseV, -safeLimit, safeLimit) };
    }
}
