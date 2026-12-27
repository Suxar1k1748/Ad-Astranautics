package com.ad_astranautics.core;

import com.ad_astranautics.core.gravity.GravityFieldManager;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import com.google.common.collect.MapMaker;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CorePhysicsBridge {

    public static boolean isModLoaded(String modId) {
        LoadingModList loadingMods = LoadingModList.get();
        if (loadingMods != null) {
            return loadingMods.getModFileById(modId) != null;
        }
        ModList modList = ModList.get();
        return modList != null && modList.isLoaded(modId);
    }

    public static void cleanUp() {
        LAST_SUBLEVEL_CACHE.clear();
    }

    public static List<BlockPos> getEntityLocalBlocks(Entity entity, SubLevel sl) {
        AABB aabb = entity.getBoundingBox();
        Vec3[] points = new Vec3[]{
                aabb.getCenter(),
                new Vec3(aabb.minX, aabb.minY, aabb.minZ),
                new Vec3(aabb.minX, aabb.maxY, aabb.minZ),
                new Vec3(aabb.maxX, aabb.minY, aabb.minZ),
                new Vec3(aabb.maxX, aabb.maxY, aabb.minZ),
                new Vec3(aabb.minX, aabb.minY, aabb.maxZ),
                new Vec3(aabb.minX, aabb.maxY, aabb.maxZ),
                new Vec3(aabb.maxX, aabb.minY, aabb.maxZ),
                new Vec3(aabb.maxX, aabb.maxY, aabb.maxZ)
        };
        List<BlockPos> positions = new ArrayList<>(points.length);
        for (Vec3 pt : points) {
            Vec3 localPosVec = sl.logicalPose().transformPositionInverse(pt);
            positions.add(BlockPos.containing(localPosVec));
        }
        return positions;
    }

    private static final long SUBLEVEL_GRACE_TICKS = 10L;
    private static final double SUBLEVEL_GRACE_MARGIN = 2.0;

    private record CachedSubLevel(SubLevelAccess subLevel, long gameTime) {}

    // weakKeys сравнивает по ссылке (==), чтобы id сервера и клиента в сингле не путались
    private static final Map<Entity, CachedSubLevel> LAST_SUBLEVEL_CACHE =
            new MapMaker().weakKeys().makeMap();

    @Nullable
    public static SubLevelAccess resolveEntityShip(@Nullable Entity entity) {
        if (entity == null) return null;
        SubLevelAccess ship = getCachedSubLevel(entity);
        if (ship == null && entity.getRootVehicle() != null && entity.getRootVehicle() != entity) {
            ship = getCachedSubLevel(entity.getRootVehicle());
        }
        if (ship == null && entity.getVehicle() instanceof SeatEntity seat) {
            ship = ((ShipSeatExtension) seat).ad_astranautics$getSubLevel();
        }
        return ship;
    }

    public static SubLevelAccess getCachedSubLevel(Entity entity) {
        SubLevelAccess sublevel = Sable.HELPER.getTrackingSubLevel(entity);
        if (sublevel == null) sublevel = Sable.HELPER.getContaining(entity);
        long now = entity.level().getGameTime();
        if (sublevel != null) {
            LAST_SUBLEVEL_CACHE.put(entity, new CachedSubLevel(sublevel, now));
            return sublevel;
        }
        CachedSubLevel cached = LAST_SUBLEVEL_CACHE.get(entity);
        if (cached == null) return null;
        boolean fresh = now - cached.gameTime() >= 0 && now - cached.gameTime() <= SUBLEVEL_GRACE_TICKS;
        if (fresh && cached.subLevel() instanceof SubLevel sl && !sl.isRemoved() && sl.getLevel() == entity.level()) {
            var b = sl.boundingBox();
            AABB bounds = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()).inflate(SUBLEVEL_GRACE_MARGIN);
            if (bounds.intersects(entity.getBoundingBox())) return sl;
        }
        LAST_SUBLEVEL_CACHE.remove(entity);
        return null;
    }

    public static Iterable<SubLevel> getNearbyShipsDynamically(Entity entity) {
        AABB aabb = entity.getBoundingBox().inflate(1.5);
        BoundingBox3d sableBox = new BoundingBox3d(aabb.minX, aabb.minY, aabb.minZ, aabb.maxX, aabb.maxY, aabb.maxZ);
        return Sable.HELPER.getAllIntersecting(entity.level(), sableBox);
    }

    public record ActiveGravityResult(float gravity, @Nullable Vector3d downDirection, @Nullable SubLevel sl) {}

    public static ActiveGravityResult getGravityForEntity(Entity entity) {
        GravityFieldManager.GravityFieldResult field = GravityFieldManager.getGravityFieldAt(entity.level(), entity.getEyePosition());
        if (field.isArtificial()) {
            return new ActiveGravityResult(field.multiplier(), field.downDirection(), field.sourceSubLevel());
        }
        GravityFieldManager.GravityFieldResult feetField = GravityFieldManager.getGravityFieldAt(entity.level(), entity.position());
        if (feetField.isArtificial()) {
            return new ActiveGravityResult(feetField.multiplier(), feetField.downDirection(), feetField.sourceSubLevel());
        }
        return null;
    }
}
