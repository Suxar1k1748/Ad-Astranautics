package com.ad_astranautics.fixes.entityculling;

import com.ad_astranautics.core.orbit.OrbitalMissionRocket;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SafeLog;
import com.mojang.logging.LogUtils;
import earth.terrarium.adastra.common.entities.vehicles.Lander;
import earth.terrarium.adastra.common.entities.vehicles.Rocket;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

public final class EntityCullingCompatHelper {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double BLOCK_ENTITY_CULL_RANGE_SQ = 64.0 * 64.0;
    private static final double SUBLEVEL_SCAN_RANGE_SQ = 160.0 * 160.0;

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;
    private static volatile boolean rocketWhitelistRegistered = false;

    private static Class<?> cullableClass;
    private static Field instanceField;
    private static Field beWhitelistField;
    private static Field entityWhitelistField;
    private static Field tickCullWhitelistField;
    private static MethodHandle setupAabbHandle;
    private static MethodHandle setEcBoundingBox;
    private static MethodHandle setEcPosition;
    private static MethodHandle setEcBlockPos;
    private static MethodHandle setCulled;

    private EntityCullingCompatHelper() {}

    public static void projectPlotEntity(Entity entity, Object cullable) {
        if (entity == null || cullable == null) return;
        ensureInitialized();
        if (!available || !cullableClass.isInstance(cullable)) return;

        try {
            if (!rocketWhitelistRegistered && instanceField != null) {
                Object modInstance = instanceField.get(null);
                if (modInstance != null) {
                    rocketWhitelistRegistered = true;
                    registerRocketTickCullWhitelist(modInstance);
                    try {
                        var addDyn = modInstance.getClass().getMethod("addDynamicEntityWhitelist", java.util.function.Function.class);
                        java.util.function.Function<Entity, Boolean> predicate = e ->
                                (e instanceof OrbitalMissionRocket omr && omr.ad_astranautics$isOrbitalMission())
                                        || e instanceof Rocket
                                        || e instanceof Lander;
                        addDyn.invoke(modInstance, predicate);
                    } catch (ReflectiveOperationException | LinkageError e) {
                        LOGGER.debug("[AdAstranautics] EntityCulling dynamic whitelist unavailable: {}", e.toString());
                    }
                }
            }
            if ((entity instanceof OrbitalMissionRocket omr && omr.ad_astranautics$isOrbitalMission())
                    || entity instanceof Rocket
                    || entity instanceof Lander) {
                setCulled.invoke(cullable, false);
                return;
            }
            ClientSubLevel subLevel = resolveClientSubLevel(entity);
            if (subLevel == null) return;

            float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            Pose3dc pose = subLevel.renderPose(pt);
            Vector3d worldPos = pose.transformPosition(JOMLConversion.toJOML(entity.position()));
            setEcPosition.invoke(cullable, JOMLConversion.toMojang(worldPos));

            AABB localBox = entity.getBoundingBoxForCulling();
            if (localBox != null && isFiniteBounded(localBox)) {
                BoundingBox3d projected = new BoundingBox3d(localBox);
                projected.transform(pose, projected);
                setEcBoundingBox.invoke(cullable, projected.toMojang());
            }

            if (entity instanceof HangingEntity) {
                setCulled.invoke(cullable, false);
            }
        } catch (Throwable t) {
            SafeLog.caught("EntityCullingCompatHelper.projectPlotEntity", t);
        }
    }

    public static AABB projectSetupAABB(BlockPos pos, AABB localAabb) {
        if (pos == null || localAabb == null || !isFiniteBounded(localAabb)) return localAabb;
        if (!PlotGridConstants.isPlotGridBlock(pos.getX(), pos.getZ())) return localAabb;

        ClientSubLevel subLevel = Sable.HELPER.getContainingClient((Vec3i) pos);
        if (subLevel == null) return localAabb;

        float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        Pose3dc pose = subLevel.renderPose(pt);
        BoundingBox3d projected = new BoundingBox3d(localAabb);
        projected.transform(pose, projected);
        return projected.toMojang();
    }

    private static boolean isFiniteBounded(AABB aabb) {
        return Double.isFinite(aabb.minX) && Double.isFinite(aabb.minY) && Double.isFinite(aabb.minZ)
                && Double.isFinite(aabb.maxX) && Double.isFinite(aabb.maxY) && Double.isFinite(aabb.maxZ);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List appendSubLevelBlockEntities(List blockEntities) {
        if (blockEntities == null) return null;
        ensureInitialized();
        if (!available) return blockEntities;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) return blockEntities;

        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return blockEntities;
        List<? extends ClientSubLevel> subLevels = container.getAllSubLevels();
        if (subLevels.isEmpty()) return blockEntities;

        List target = blockEntities;
        try {
            Object modInstance = instanceField.get(null);
            if (modInstance == null) return blockEntities;
            Set<?> whitelist = (Set<?>) beWhitelistField.get(modInstance);
            BlockEntityRenderDispatcher beDispatcher = mc.getBlockEntityRenderDispatcher();
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);

            for (ClientSubLevel subLevel : subLevels) {
                if (subLevel == null || subLevel.isRemoved() || subLevel.getPlot() == null) continue;
                Pose3dc pose = subLevel.renderPose(pt);
                BoundingBox3dc bounds = subLevel.boundingBox();
                if (bounds != null) {
                    double dx = cam.x < bounds.minX() ? bounds.minX() - cam.x : (cam.x > bounds.maxX() ? cam.x - bounds.maxX() : 0.0);
                    double dy = cam.y < bounds.minY() ? bounds.minY() - cam.y : (cam.y > bounds.maxY() ? cam.y - bounds.maxY() : 0.0);
                    double dz = cam.z < bounds.minZ() ? bounds.minZ() - cam.z : (cam.z > bounds.maxZ() ? cam.z - bounds.maxZ() : 0.0);
                    if (dx * dx + dy * dy + dz * dz > SUBLEVEL_SCAN_RANGE_SQ) continue;
                } else if (pose.position().distanceSquared(cam.x, cam.y, cam.z) > SUBLEVEL_SCAN_RANGE_SQ) {
                    continue;
                }

                target = appendFromSubLevel(subLevel, pose, cam, whitelist, modInstance, beDispatcher, target);
            }
        } catch (Throwable t) {
            SafeLog.caught("EntityCullingCompatHelper.appendSubLevelBlockEntities", t);
        }
        return target;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List appendFromSubLevel(
            ClientSubLevel subLevel,
            Pose3dc pose,
            Vec3 cam,
            Set<?> whitelist,
            Object modInstance,
            BlockEntityRenderDispatcher beDispatcher,
            List blockEntities
    ) throws Throwable {
        List target = blockEntities;
        boolean shipMoving = isSubLevelMoving(subLevel);
        for (PlotChunkHolder holder : subLevel.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (be == null || be.isRemoved() || !cullableClass.isInstance(be)) continue;
                if (whitelist != null && whitelist.contains(be.getType())) continue;
                if (beDispatcher.getRenderer(be) == null) continue;
                if (shipMoving) {
                    // на движущемся плоте фоновый поток CullTask проверяет устаревшие мировые координаты
                    setCulled.invoke(be, false);
                    continue;
                }

                BlockPos plotPos = be.getBlockPos();
                Vector3d worldCenter = pose.transformPosition(
                        new Vector3d(plotPos.getX() + 0.5, plotPos.getY() + 0.5, plotPos.getZ() + 0.5)
                );
                if (worldCenter.distanceSquared(cam.x, cam.y, cam.z) > BLOCK_ENTITY_CULL_RANGE_SQ) {
                    setCulled.invoke(be, false);
                    continue;
                }

                AABB worldBox = (AABB) setupAabbHandle.invoke(modInstance, be, plotPos);
                if (worldBox == null) continue;
                setEcBoundingBox.invoke(be, worldBox);
                setEcBlockPos.invoke(be, BlockPos.containing(worldCenter.x, worldCenter.y, worldCenter.z));

                if (!(target instanceof ArrayList<?>)) {
                    target = new ArrayList<>(target);
                }
                target.add(be);
            }
        }
        return target;
    }

    private static boolean isSubLevelMoving(ClientSubLevel subLevel) {
        Pose3dc cur = subLevel.logicalPose();
        Pose3dc prev = subLevel.lastPose();
        if (cur == null || prev == null) return false;
        double dx = cur.position().x() - prev.position().x();
        double dy = cur.position().y() - prev.position().y();
        double dz = cur.position().z() - prev.position().z();
        if (dx * dx + dy * dy + dz * dz > 0.01) {
            return true;
        }
        double dot = cur.orientation().dot(prev.orientation());
        return Math.abs(dot) < 0.99999;
    }

    private static ClientSubLevel resolveClientSubLevel(Entity entity) {
        ClientSubLevel sub = Sable.HELPER.getContainingClient(entity);
        if (sub != null) return sub;
        Vec3 pos = entity.position();
        if (PlotGridConstants.isPlotGridBlock((int) Math.floor(pos.x), (int) Math.floor(pos.z))) {
            return Sable.HELPER.getContainingClient((Position) pos);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void registerRocketTickCullWhitelist(Object modInstance) {
        String[] ids = {
                "ad_astra:tier_1_rocket",
                "ad_astra:tier_2_rocket",
                "ad_astra:tier_3_rocket",
                "ad_astra:tier_4_rocket",
                "ad_astra:lander"
        };
        // tickCullWhitelists проверяется перед entity.tick(), а entityWhitelist — перед рендером
        addVehicleTypesToSetField(modInstance, tickCullWhitelistField, ids, "tickCullWhitelists");
        addVehicleTypesToSetField(modInstance, entityWhitelistField, ids, "entityWhitelist");
    }

    @SuppressWarnings("unchecked")
    private static void addVehicleTypesToSetField(Object modInstance, Field field, String[] ids, String fieldLabel) {
        if (field == null) return;
        try {
            Object raw = field.get(modInstance);
            if (!(raw instanceof Set<?> set)) return;
            Set<EntityType<?>> whitelist = (Set<EntityType<?>>) set;
            for (String id : ids) {
                ResourceLocation rl = ResourceLocation.parse(id);
                if (BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) {
                    whitelist.add(BuiltInRegistries.ENTITY_TYPE.get(rl));
                }
            }
        } catch (IllegalAccessException | RuntimeException e) {
            LOGGER.debug("[AdAstranautics] Could not register vehicles in EntityCulling {}: {}", fieldLabel, e.toString());
        }
    }

    private static void ensureInitialized() {
        if (initialized) return;
        synchronized (EntityCullingCompatHelper.class) {
            if (initialized) return;
            try {
                cullableClass = Class.forName("dev.tr7zw.entityculling.access.Cullable");
                Class<?> modBaseClass = Class.forName("dev.tr7zw.entityculling.EntityCullingModBase");

                instanceField = modBaseClass.getField("instance");
                beWhitelistField = modBaseClass.getField("blockEntityWhitelist");
                try {
                    entityWhitelistField = modBaseClass.getField("entityWhitelist");
                } catch (NoSuchFieldException ignored) {
                    entityWhitelistField = null;
                }
                try {
                    tickCullWhitelistField = modBaseClass.getField("tickCullWhitelists");
                } catch (NoSuchFieldException ignored) {
                    tickCullWhitelistField = null;
                }

                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                setupAabbHandle = lookup.findVirtual(
                        modBaseClass,
                        "setupAABB",
                        MethodType.methodType(AABB.class, BlockEntity.class, BlockPos.class)
                );
                setEcBoundingBox = lookup.findVirtual(
                        cullableClass,
                        "setEc$BoundingBox",
                        MethodType.methodType(void.class, AABB.class)
                );
                setEcPosition = lookup.findVirtual(
                        cullableClass,
                        "setEc$Position",
                        MethodType.methodType(void.class, Vec3.class)
                );
                setEcBlockPos = lookup.findVirtual(
                        cullableClass,
                        "setEc$PBlockPos",
                        MethodType.methodType(void.class, BlockPos.class)
                );
                setCulled = lookup.findVirtual(
                        cullableClass,
                        "setCulled",
                        MethodType.methodType(void.class, boolean.class)
                );
                available = true;
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.debug("[AdAstranautics] EntityCulling helper inactive: {}", e.toString());
                available = false;
            } finally {
                initialized = true;
            }
        }
    }
}
