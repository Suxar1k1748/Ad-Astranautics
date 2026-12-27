package com.ad_astranautics.core.gravity;

import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.mixin.adastra.GravityNormalizerBlockEntityAccessor;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.sable.plot.PlotLifecycleHelper;
import com.ad_astranautics.core.util.PhysicsStaffTracker;
import com.ad_astranautics.core.util.ShipFieldRegistry;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.force.ForceGroup;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.common.blockentities.machines.GravityNormalizerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class GravityFieldManager {

    public static boolean USE_LOCAL_SHIP_GRAVITY_DIRECTION = false;

    private static final ShipFieldRegistry<GravityNormalizerBlockEntity> REGISTRY = new ShipFieldRegistry<>();
    private static final Map<ResourceKey<Level>, Float> DIMENSION_GRAVITY_CACHE = new ConcurrentHashMap<>();

    public record GravityFieldResult(
            float multiplier,
            Vector3d downDirection,
            @Nullable SubLevel sourceSubLevel,
            boolean isArtificial
    ) {}

    private static Set<BlockPos> getDistributedBlocks(GravityNormalizerBlockEntity normalizer) {
        return ((GravityNormalizerBlockEntityAccessor) normalizer).getLastDistributedBlocks();
    }

    public static void registerNormalizer(GravityNormalizerBlockEntity entity) {
        REGISTRY.register(entity);
    }

    public static void unregisterNormalizer(GravityNormalizerBlockEntity entity) {
        REGISTRY.unregister(entity);
    }

    public static void onLevelUnload(Level level) {
        REGISTRY.onLevelUnload(level);
    }

    public static void cleanUp() {
        REGISTRY.cleanUpServer();
        DIMENSION_GRAVITY_CACHE.clear();
    }

    public static void cleanUpClient() {
        REGISTRY.cleanUpClient();
    }

    public static void onNormalizerUpdated(GravityNormalizerBlockEntity entity) {
        REGISTRY.register(entity);
    }

    public static BlockPos toPlotPos(SubLevel sl, BlockPos localPos) {
        if (PlotGridConstants.isPlotGridBlock(localPos.getX(), localPos.getZ())) {
            return localPos;
        }
        return sl.getPlot().getCenterBlock().offset(localPos.getX(), localPos.getY(), localPos.getZ());
    }

    public static BlockPos toLocalPos(SubLevel sl, BlockPos plotPos) {
        BlockPos center = sl.getPlot().getCenterBlock();
        return new BlockPos(
                plotPos.getX() - center.getX(),
                plotPos.getY() - center.getY(),
                plotPos.getZ() - center.getZ()
        );
    }

    private static Vector3d resolveDownDirection(@Nullable SubLevel ship) {
        if (ship != null && !ship.isRemoved()
                && (USE_LOCAL_SHIP_GRAVITY_DIRECTION || Config.isLocalShipGravityDirectionEnabled())) {
            return ship.logicalPose().orientation().transform(new Vector3d(0, -1, 0), new Vector3d());
        }
        return new Vector3d(0, -1, 0);
    }

    public static GravityFieldResult getGravityFieldAt(Level level, Vec3 worldPos) {
        if (level == null || worldPos == null) {
            return new GravityFieldResult(1.0f, new Vector3d(0, -1, 0), null, false);
        }
        if (PlotGridConstants.isPlotGridBlock(worldPos.x, worldPos.z)) {
            BlockPos rawPlotPos = BlockPos.containing(worldPos);
            SubLevel sub = Sable.HELPER.getContaining(level, (Vec3i) rawPlotPos);
            if (sub == null && !level.isClientSide() && level.getServer() != null) {
                sub = PlotLifecycleHelper.resolveSubLevel(level.getServer(), rawPlotPos);
            }
            GravityNormalizerBlockEntity plotMatch = REGISTRY.findInPlot(
                    level, rawPlotPos, sub, GravityFieldManager::getDistributedBlocks);
            if (plotMatch != null) {
                return new GravityFieldResult(plotMatch.targetGravity(), resolveDownDirection(sub), sub, true);
            }
            if (sub != null && !sub.isRemoved()) {
                worldPos = sub.logicalPose().transformPosition(worldPos);
                if (sub.getLevel() != null) {
                    level = sub.getLevel();
                }
            }
        }

        ShipFieldRegistry.FieldHit<GravityNormalizerBlockEntity> hit = REGISTRY.findAtWorldPos(
                level, worldPos, GravityFieldManager::getDistributedBlocks);
        if (hit != null) {
            return new GravityFieldResult(
                    hit.machine().targetGravity(),
                    resolveDownDirection(hit.subLevel()),
                    hit.subLevel(),
                    true
            );
        }

        float ambient = GravityApi.API.getGravity(level);
        return new GravityFieldResult(ambient, new Vector3d(0, -1, 0), null, false);
    }

    public static float getGravityForEntity(Entity entity, float fallbackGravity) {
        Level level = entity.level();
        Vec3 eyePos = entity.getEyePosition();
        GravityFieldResult field = getGravityFieldAt(level, eyePos);
        if (field.isArtificial()) {
            return field.multiplier();
        }

        Vec3 feetPos = entity.position();
        if (!feetPos.equals(eyePos)) {
            GravityFieldResult feetField = getGravityFieldAt(level, feetPos);
            if (feetField.isArtificial()) {
                return feetField.multiplier();
            }
        }

        SubLevelAccess shipAccess = CorePhysicsBridge.resolveEntityShip(entity);
        if (shipAccess instanceof ServerSubLevel ssl) {
            BlockPos plotEye = BlockPos.containing(ssl.logicalPose().transformPositionInverse(eyePos));
            BlockPos plotFeet = BlockPos.containing(ssl.logicalPose().transformPositionInverse(feetPos));
            GravityNormalizerBlockEntity match = REGISTRY.findOnShip(
                    level, ssl, plotEye, plotFeet, GravityFieldManager::getDistributedBlocks);
            if (match != null) {
                return match.targetGravity();
            }
        }

        return fallbackGravity;
    }

    public static Vector3d getBaseDimensionGravity(Level level, Vector3d dest) {
        if (SpaceUtil.isSpaceLevel(level)) {
            return dest.set(0.0, 0.0, 0.0);
        }
        if (level.dimension() == Level.OVERWORLD) {
            return dest.set(0.0, -11.0, 0.0);
        }
        float adAstraGravity = DIMENSION_GRAVITY_CACHE.computeIfAbsent(level.dimension(), k -> GravityApi.API.getGravity(level));
        if (Math.abs(adAstraGravity) < 0.001f) {
            return dest.set(0.0, 0.0, 0.0);
        }
        return dest.set(0.0, -adAstraGravity * 11.0, 0.0);
    }

    public static void applySubLevelGravity(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        if (subLevel.isRemoved() || PhysicsStaffTracker.isSubLevelBeingDragged(subLevel.getUniqueId())) {
            return;
        }

        Level level = subLevel.getLevel();
        if (level == null || level.getServer() == null) return;

        final GravityNormalizerBlockEntity[] found = new GravityNormalizerBlockEntity[3];
        final ServerSubLevel[] foundExternalShip = new ServerSubLevel[1];

        BoundingBox3dc box = subLevel.boundingBox();
        Vector3d boxCenter = box != null ? box.center() : null;
        double shipRadius = boxRadius(box);

        var massTracker = subLevel.getMassTracker();
        if (massTracker == null) {
            return;
        }
        Vector3dc comLocal = massTracker.getCenterOfMass();
        Vector3d worldCenterVec = comLocal != null
                ? subLevel.logicalPose().transformPosition(comLocal, new Vector3d())
                : new Vector3d(subLevel.logicalPose().position());

        @SuppressWarnings("unchecked")
        List<Vec3>[] samplePointsRef = new List[1];

        REGISTRY.forEachServerCandidate(level, (normalizer, normalizerShip) -> {
            Set<BlockPos> distributed = getDistributedBlocks(normalizer);
            if (distributed == null || distributed.isEmpty()) return;

            if (normalizerShip == subLevel) {
                found[2] = normalizer;
                return;
            }
            if (normalizerShip != null) {
                if (found[0] != null || normalizerShip.isRemoved()) return;
                if (!withinReach(boxCenter != null ? boxCenter : worldCenterVec, shipRadius, normalizerShip.boundingBox())) {
                    return;
                }
                if (samplePointsRef[0] == null) {
                    samplePointsRef[0] = collectSamplePoints(worldCenterVec, box, boxCenter);
                }
                for (Vec3 pt : samplePointsRef[0]) {
                    BlockPos plotPos = BlockPos.containing(normalizerShip.logicalPose().transformPositionInverse(pt));
                    if (distributed.contains(plotPos)) {
                        found[0] = normalizer;
                        foundExternalShip[0] = normalizerShip;
                        return;
                    }
                }
                return;
            }
            if (found[0] != null || found[1] != null) return;
            BlockPos pos = normalizer.getBlockPos();
            double maxReach = shipRadius + 64.0;
            double cx = worldCenterVec.x - pos.getX();
            double cy = worldCenterVec.y - pos.getY();
            double cz = worldCenterVec.z - pos.getZ();
            if (cx * cx + cy * cy + cz * cz > maxReach * maxReach) {
                return;
            }
            if (samplePointsRef[0] == null) {
                samplePointsRef[0] = collectSamplePoints(worldCenterVec, box, boxCenter);
            }
            for (Vec3 pt : samplePointsRef[0]) {
                if (distributed.contains(BlockPos.containing(pt))) {
                    found[1] = normalizer;
                    return;
                }
            }
        });

        GravityNormalizerBlockEntity externalNormalizer = found[0] != null ? found[0] : found[1];
        SubLevel externalShip = found[0] != null ? foundExternalShip[0] : null;
        GravityNormalizerBlockEntity onBoardNormalizer = found[2];

        Vector3d baseDimensionGravity = getBaseDimensionGravity(level, new Vector3d());
        Vector3d targetAcceleration = new Vector3d();

        if (externalNormalizer != null) {
            targetAcceleration.set(resolveDownDirection(externalShip)).mul(11.0 * externalNormalizer.targetGravity());
            if (SpaceUtil.isSpaceLevel(level)) {
                OrbitalMechanics.notifyExternalThrust(subLevel.getUniqueId(), 1.0, level.getGameTime());
            }
        } else if (onBoardNormalizer != null) {
            if (baseDimensionGravity.lengthSquared() > 1e-4) {
                targetAcceleration.set(resolveDownDirection(subLevel)).mul(11.0 * onBoardNormalizer.targetGravity());
            } else {
                targetAcceleration.zero();
            }
        } else {
            targetAcceleration.set(baseDimensionGravity);
        }

        Vector3d deltaA = targetAcceleration.sub(baseDimensionGravity, new Vector3d());
        if (deltaA.lengthSquared() > 1e-5) {
            double mass = massTracker.getMass();
            Vector3d globalImpulse = deltaA.mul(mass * timeStep, new Vector3d());
            Vector3d localImpulse = subLevel.logicalPose().orientation().transformInverse(globalImpulse, new Vector3d());

            ForceGroup gravityGroup = ForceGroups.REGISTRY.get(Sable.sablePath("gravity"));
            if (gravityGroup != null) {
                subLevel.getOrCreateQueuedForceGroup(gravityGroup).getForceTotal().applyLinearImpulse(localImpulse);
            }
        }
    }

    private static double boxRadius(@Nullable BoundingBox3dc box) {
        if (box == null) return 0.0;
        double dx = box.maxX() - box.minX();
        double dy = box.maxY() - box.minY();
        double dz = box.maxZ() - box.minZ();
        return 0.5 * Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static boolean withinReach(Vector3d center, double shipRadius, @Nullable BoundingBox3dc extBox) {
        if (extBox == null) return true;
        Vector3d extCenter = extBox.center();
        double maxReach = shipRadius + boxRadius(extBox) + 4.0;
        double cx = center.x - extCenter.x;
        double cy = center.y - extCenter.y;
        double cz = center.z - extCenter.z;
        return cx * cx + cy * cy + cz * cz <= maxReach * maxReach;
    }

    private static List<Vec3> collectSamplePoints(Vector3d worldCenterVec, @Nullable BoundingBox3dc box, @Nullable Vector3d boxCenter) {
        List<Vec3> samplePoints = new ArrayList<>(6);
        samplePoints.add(new Vec3(worldCenterVec.x(), worldCenterVec.y(), worldCenterVec.z()));
        if (box != null && boxCenter != null) {
            samplePoints.add(new Vec3(boxCenter.x(), boxCenter.y(), boxCenter.z()));
            samplePoints.add(new Vec3(boxCenter.x(), box.minY() + 0.1, boxCenter.z()));
            samplePoints.add(new Vec3(boxCenter.x(), box.maxY() - 0.1, boxCenter.z()));
            samplePoints.add(new Vec3(box.minX(), box.minY() + 0.1, box.minZ()));
            samplePoints.add(new Vec3(box.maxX(), box.maxY() - 0.1, box.maxZ()));
        }
        return samplePoints;
    }
}
