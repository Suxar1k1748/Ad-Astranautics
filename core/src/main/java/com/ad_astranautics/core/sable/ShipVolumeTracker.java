package com.ad_astranautics.core.sable;

import com.ad_astranautics.core.CorePhysicsBridge;
import com.ad_astranautics.core.orbit.OrbitalMechanics;
import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.EntityExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LivingEntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.voxel_shape_iteration.FastVoxelShapeIterable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.util.LevelAccelerator;
import earth.terrarium.adastra.common.entities.vehicles.Vehicle;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import com.google.common.collect.MapMaker;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

// удерживает сущность в локальной системе координат плота Sable по красной OBB-границе (только в космосе)
// на планетах остаётся оригинальный Sable, в космосе коллизии считаются локально чтобы не пролетать сквозь плот на высокой скорости
public final class ShipVolumeTracker {

    // небольшой зазор между входом и выходом чтобы на границе плота не дёргало туда-сюда
    public static final double SPACE_CAPTURE_MARGIN = 0.0;
    public static final double SPACE_ENTER_MARGIN = SPACE_CAPTURE_MARGIN;
    public static final double SPACE_KEEP_MARGIN = 0.15;

    private static final double HANDOFF_LEAVE_HULL_SQ = 0.45 * 0.45;
    private static final double HANDOFF_TOUCH_NEW_HULL_SQ = 0.15 * 0.15;
    private static final double HULL_TIE_DISTANCE_EPSILON = 0.25;
    private static final int MAX_SWEPT_BOARD_STEPS = 16;

    private static final double SUBSTEP_MAX_STEP = 0.22;
    private static final int MIN_ADAPTIVE_SUBSTEPS = 8;
    private static final int MAX_ADAPTIVE_SUBSTEPS = 64;

    private static final double AXIS_SWEEP_MAX_STEP = 0.5;
    private static final int MAX_AXIS_SUBSTEPS = 64;
    private static final double LOCAL_SUBSTEP_MAX = 0.14;
    private static final int MAX_LOCAL_SUBSTEPS = 128;
    private static final double MAX_DEPENETRATE_PER_TICK = 1.0;
    private static final double AXIS_ALIGN_W_THRESHOLD = 0.9995;
    private static final int MAX_NEARBY_OTHER_SHIPS = 4;

    private record PlacedPoseEntry(SubLevel ship, Pose3d pose) {}
    private record CarriedWorldEntry(SubLevel ship, Vec3 worldPos, long tick) {}
    private record DetachHandoffEntry(SubLevel ship, long tick) {}
    private record PendingHandoffEntry(SubLevel target, int ticks) {}

    // weakKeys сравнивает по ссылке (==), чтобы id сервера и клиента в сингле не путались
    private static final Map<Entity, SubLevel> JUST_BOARDED = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, SubLevel> DETACHED_THIS_MOVE = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, PlacedPoseEntry> ALIGNED_PLACED_POSE = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, CarriedWorldEntry> LAST_CARRIED_WORLD = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, DetachHandoffEntry> LAST_DETACH_HANDOFF = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, PendingHandoffEntry> PENDING_HANDOFF = new MapMaker().weakKeys().makeMap();
    private static final Map<Entity, Vec3> PRE_TRAVEL_POS = new MapMaker().weakKeys().makeMap();

    public static void markAlignedToPose(@Nullable Entity entity, @Nullable SubLevel ship, @Nullable Pose3dc placedPose) {
        if (entity == null || ship == null || placedPose == null) {
            return;
        }
        ALIGNED_PLACED_POSE.put(entity, new PlacedPoseEntry(ship, new Pose3d(placedPose)));
        JUST_BOARDED.remove(entity);
        DETACHED_THIS_MOVE.remove(entity);
        LAST_CARRIED_WORLD.put(entity, new CarriedWorldEntry(ship, entity.position(),
                entity.level() != null ? entity.level().getGameTime() : 0L));
    }

    private ShipVolumeTracker() {}

    public static boolean isEligible(@Nullable Entity entity) {
        if (entity == null || entity.level() == null || !entity.isAlive()) {
            return false;
        }
        if (!SpaceUtil.isSpaceLevel(entity.level())) {
            return false;
        }
        if (entity.isSpectator() || entity.noPhysics || entity.isPassenger()) {
            return false;
        }
        return entity instanceof Player || entity instanceof LivingEntity || entity instanceof Vehicle;
    }

    public static boolean isZeroGContext(Entity entity) {
        if (entity == null || entity.level() == null) {
            return false;
        }
        if (SpaceUtil.isSpaceLevel(entity.level())) {
            return true;
        }
        CorePhysicsBridge.ActiveGravityResult grav = CorePhysicsBridge.getGravityForEntity(entity);
        return grav != null && grav.gravity() <= 0.15f;
    }

    public static boolean isInsideShipVolume(
            Entity entity,
            @Nullable SubLevel subLevel,
            double marginXZ,
            double marginDown,
            double marginUp
    ) {
        return isInsideShipVolumeOffset(entity, subLevel, Vec3.ZERO, marginXZ, marginDown, marginUp, false);
    }

    public static boolean isPointInShipVolume(
            @Nullable SubLevel subLevel,
            @Nullable Pose3dc pose,
            Vec3 worldPoint,
            double margin
    ) {
        if (subLevel == null || pose == null || subLevel.isRemoved() || worldPoint == null) {
            return false;
        }
        LevelPlot plot = subLevel.getPlot();
        if (plot == null) {
            return false;
        }
        BoundingBox3ic plotBox = plot.getBoundingBox();
        if (plotBox == null || plotBox == BoundingBox3i.EMPTY || plotBox.volume() <= 0) {
            return false;
        }
        return testPointInRedCube(plotBox, pose, worldPoint.x, worldPoint.y, worldPoint.z, margin, margin, margin);
    }

    public static boolean isPointInRedCube(
            BoundingBox3ic plotBox,
            @Nullable Pose3dc pose,
            double wx,
            double wy,
            double wz,
            double margin
    ) {
        return testPointInRedCube(plotBox, pose, wx, wy, wz, margin, margin, margin);
    }

    private static boolean isInsideShipVolumeOffset(
            Entity entity,
            @Nullable SubLevel subLevel,
            Vec3 worldOffset,
            double marginXZ,
            double marginDown,
            double marginUp,
            boolean checkSweptMotion
    ) {
        if (entity == null || subLevel == null || subLevel.isRemoved()
                || subLevel.getLevel() != entity.level() || !SpaceUtil.isSpaceLevel(entity.level())) {
            return false;
        }
        LevelPlot plot = subLevel.getPlot();
        if (plot == null) {
            return false;
        }
        BoundingBox3ic plotBox = plot.getBoundingBox();
        if (plotBox == null || plotBox == BoundingBox3i.EMPTY || plotBox.volume() <= 0) {
            return false;
        }

        AABB worldBox = entity.getBoundingBox().move(worldOffset);
        if (testWorldBoxInRedCube(plotBox, subLevel.logicalPose(), worldBox, marginXZ, marginDown, marginUp)) {
            return true;
        }
        Pose3dc prevPose = subLevel.lastPose();
        if (prevPose == null) {
            return false;
        }
        if (testWorldBoxInRedCube(plotBox, prevPose, worldBox, marginXZ, marginDown, marginUp)) {
            return true;
        }
        if (!checkSweptMotion) {
            return false;
        }
        double dispSq = subLevel.logicalPose().position().distanceSquared(prevPose.position());
        if (dispSq <= 1.0) {
            return false;
        }
        int steps = Mth.clamp((int) Math.ceil(Math.sqrt(dispSq) * 0.5), 2, MAX_SWEPT_BOARD_STEPS);
        Pose3d interp = new Pose3d();
        Vector3d interpPos = new Vector3d();
        Quaterniond interpOri = new Quaterniond();
        Pose3dc currPose = subLevel.logicalPose();
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            prevPose.position().lerp(currPose.position(), t, interpPos);
            prevPose.orientation().slerp(currPose.orientation(), t, interpOri);
            interp.position().set(interpPos);
            interp.orientation().set(interpOri);
            if (prevPose.rotationPoint().lengthSquared() > 0.0 || currPose.rotationPoint().lengthSquared() > 0.0) {
                Vector3d rp = new Vector3d(prevPose.rotationPoint()).lerp(currPose.rotationPoint(), t);
                interp.rotationPoint().set(rp);
            }
            if (testWorldBoxInRedCube(plotBox, interp, worldBox, marginXZ, marginDown, marginUp)) {
                return true;
            }
        }
        return false;
    }

    private static boolean testWorldBoxInRedCube(
            BoundingBox3ic plotBox,
            @Nullable Pose3dc pose,
            AABB worldBox,
            double marginXZ,
            double marginDown,
            double marginUp
    ) {
        if (pose == null) {
            return false;
        }
        Vec3 center = worldBox.getCenter();
        Vector3d localCenter = pose.transformPositionInverse(new Vector3d(center.x, center.y, center.z));

        double hx = (worldBox.maxX - worldBox.minX) * 0.5;
        double hy = (worldBox.maxY - worldBox.minY) * 0.5;
        double hz = (worldBox.maxZ - worldBox.minZ) * 0.5;

        // проекция полуразмеров AABB игрока на локальные оси плота
        Quaterniondc q = pose.orientation();
        double xx = q.x() * q.x(), yy = q.y() * q.y(), zz = q.z() * q.z();
        double xy = q.x() * q.y(), xz = q.x() * q.z(), yz = q.y() * q.z();
        double wx = q.w() * q.x(), wy = q.w() * q.y(), wz = q.w() * q.z();

        double r00 = 1.0 - 2.0 * (yy + zz), r10 = 2.0 * (xy + wz),       r20 = 2.0 * (xz - wy);
        double r01 = 2.0 * (xy - wz),       r11 = 1.0 - 2.0 * (xx + zz), r21 = 2.0 * (yz + wx);
        double r02 = 2.0 * (xz + wy),       r12 = 2.0 * (yz - wx),       r22 = 1.0 - 2.0 * (xx + yy);

        double localHalfX = Math.abs(r00) * hx + Math.abs(r10) * hy + Math.abs(r20) * hz;
        double localHalfY = Math.abs(r01) * hx + Math.abs(r11) * hy + Math.abs(r21) * hz;
        double localHalfZ = Math.abs(r02) * hx + Math.abs(r12) * hy + Math.abs(r22) * hz;

        final double touchEps = 0.02;
        return (localCenter.x + localHalfX) >= plotBox.minX() - marginXZ - touchEps
                && (localCenter.x - localHalfX) <= plotBox.maxX() + 1.0 + marginXZ + touchEps
                && (localCenter.y + localHalfY) >= plotBox.minY() - marginDown - touchEps
                && (localCenter.y - localHalfY) <= plotBox.maxY() + 1.0 + marginUp + touchEps
                && (localCenter.z + localHalfZ) >= plotBox.minZ() - marginXZ - touchEps
                && (localCenter.z - localHalfZ) <= plotBox.maxZ() + 1.0 + marginXZ + touchEps;
    }

    private static boolean testPointInRedCube(
            BoundingBox3ic plotBox,
            @Nullable Pose3dc pose,
            double wx,
            double wy,
            double wz,
            double marginXZ,
            double marginDown,
            double marginUp
    ) {
        if (pose == null) {
            return false;
        }
        Vector3d local = pose.transformPositionInverse(new Vector3d(wx, wy, wz));
        return local.x >= plotBox.minX() - marginXZ && local.x <= plotBox.maxX() + 1.0 + marginXZ
                && local.y >= plotBox.minY() - marginDown && local.y <= plotBox.maxY() + 1.0 + marginUp
                && local.z >= plotBox.minZ() - marginXZ && local.z <= plotBox.maxZ() + 1.0 + marginXZ;
    }

    public static double hullDistanceSq(BoundingBox3ic plotBox, Pose3dc pose, Vec3 worldPoint) {
        Vector3d local = pose.transformPositionInverse(new Vector3d(worldPoint.x, worldPoint.y, worldPoint.z));
        double dx = axisDistance(local.x, plotBox.minX(), plotBox.maxX() + 1.0);
        double dy = axisDistance(local.y, plotBox.minY(), plotBox.maxY() + 1.0);
        double dz = axisDistance(local.z, plotBox.minZ(), plotBox.maxZ() + 1.0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double axisDistance(double v, double min, double max) {
        if (v < min) {
            return min - v;
        }
        if (v > max) {
            return v - max;
        }
        return 0.0;
    }

    public static boolean canFitStandingInShip(@Nullable Player player, @Nullable SubLevel ship) {
        return canFitPoseInShip(player, ship, net.minecraft.world.entity.Pose.STANDING);
    }

    // приподнимаем низ проверки головы, чтобы мелкие просадки пола на скорости или наклоне не пригибали игрока
    public static AABB buildHeadroomProbeBox(AABB baseBox, net.minecraft.world.entity.Pose pose, double hDeflate) {
        double bottomLift = (pose == net.minecraft.world.entity.Pose.STANDING) ? 0.45 : 0.25;
        double topY = baseBox.maxY - 1.0e-4;
        double minY = Math.min(baseBox.minY + bottomLift, topY - 0.1);
        return new AABB(
                baseBox.minX + hDeflate,
                minY,
                baseBox.minZ + hDeflate,
                baseBox.maxX - hDeflate,
                topY,
                baseBox.maxZ - hDeflate
        );
    }

    public static boolean canFitPoseInShip(@Nullable Player player, @Nullable SubLevel ship, net.minecraft.world.entity.Pose pose) {
        if (player == null || ship == null || ship.isRemoved() || pose == null
                || ship.getLevel() != player.level() || !SpaceUtil.isSpaceLevel(player.level())) {
            return true;
        }
        // присед ниже стойки той же ширины — разрешаем его сразу, чтобы стены у наклонённого плота не подбрасывали камеру обратно
        net.minecraft.world.entity.Pose currentPose = player.getPose();
        if (pose == net.minecraft.world.entity.Pose.CROUCHING
                && (currentPose == net.minecraft.world.entity.Pose.STANDING
                        || currentPose == net.minecraft.world.entity.Pose.CROUCHING)) {
            return true;
        }
        LevelPlot plot = ship.getPlot();
        if (plot == null) {
            return true;
        }
        BoundingBox3ic plotBox = plot.getBoundingBox();
        if (plotBox == null || plotBox == BoundingBox3i.EMPTY || plotBox.volume() <= 0) {
            return true;
        }
        double hDeflate = (pose == net.minecraft.world.entity.Pose.STANDING && currentPose == net.minecraft.world.entity.Pose.CROUCHING)
                ? 0.04 : 0.02;
        AABB poseWorld = buildHeadroomProbeBox(player.getDimensions(pose).makeBoundingBox(player.position()), pose, hDeflate);
        Pose3dc currPose = ship.logicalPose();
        Vec3 worldCenter = poseWorld.getCenter();
        Vector3d localCenter = currPose.transformPositionInverse(new Vector3d(worldCenter.x, worldCenter.y, worldCenter.z));

        Quaterniondc customOrientation = EntitySubLevelUtil.getCustomEntityOrientation(player, 0.0f);
        Vector3d worldUp = new Vector3d(0.0, 1.0, 0.0);
        Quaterniond worldBoxOri = new Quaterniond().rotateY(SubLevelEntityCollision.getHitBoxYaw(currPose));
        if (customOrientation != null) {
            customOrientation.transform(worldUp);
            SubLevelEntityCollision.transformEntityBoundingBox(customOrientation, worldBoxOri, worldUp);
        }
        Quaterniond localBoxOri = currPose.orientation().invert(new Quaterniond()).mul(worldBoxOri);
        Vector3d entityDims = new Vector3d(poseWorld.getXsize(), poseWorld.getYsize(), poseWorld.getZsize());
        LevelAccelerator accel = new LevelAccelerator(player.level());
        BlockGetter plotAccessor = plot.getEmbeddedLevelAccessor();
        CollisionContext ctx = CollisionContext.of(player);

        if (isLocalAxisAligned(localBoxOri)) {
            AABB localBox = AABB.ofSize(new Vec3(localCenter.x, localCenter.y, localCenter.z),
                    entityDims.x, entityDims.y, entityDims.z);
            LocalShapeList shapes = new LocalShapeList();
            shapes.collect(accel, plot, plotAccessor, ctx, plotBox, localBox);
            return !shapes.hasAnyOverlap(localBox);
        }

        double halfDiag = 0.5 * entityDims.length() + 0.65;
        LevelReusedVectors sink = new LevelReusedVectors();
        OrientedBoundingBox3d entityOBB = new OrientedBoundingBox3d(localCenter, entityDims, localBoxOri, sink);
        OrientedBoundingBox3d blockOBB = new OrientedBoundingBox3d(sink);
        blockOBB.setOrientation(new Quaterniond());

        double maxLenSq = resolveMaxBlockOverlap(
                accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                entityOBB, blockOBB, new Vector3d(), new Vector3d(), new Vector3d(), new int[2]
        );
        return maxLenSq <= 1.0e-6;
    }

    public static boolean shouldKeepTracking(Entity entity, @Nullable SubLevel subLevel) {
        return shouldKeepTrackingOffset(entity, subLevel, Vec3.ZERO);
    }

    private static boolean shouldKeepTrackingOffset(Entity entity, @Nullable SubLevel subLevel, Vec3 worldOffset) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return false;
        }
        return isInsideShipVolumeOffset(entity, subLevel, worldOffset,
                SPACE_KEEP_MARGIN, SPACE_KEEP_MARGIN, SPACE_KEEP_MARGIN, false);
    }

    private static boolean canEnterShipVolume(Entity entity, SubLevel candidate) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return false;
        }
        return isInsideShipVolumeOffset(entity, candidate, Vec3.ZERO,
                SPACE_ENTER_MARGIN, SPACE_ENTER_MARGIN, SPACE_ENTER_MARGIN, true);
    }

    public record BoardingCandidate(SubLevel ship, double hullDistSq, Vec3 shipVelocityPerTick, String sortId, boolean hasSolidSupport) {
        public BoardingCandidate(SubLevel ship, double hullDistSq, Vec3 shipVelocityPerTick, String sortId) {
            this(ship, hullDistSq, shipVelocityPerTick, sortId, false);
        }
    }

    private static boolean hasSolidFloorSupport(Entity entity, SubLevel subLevel) {
        if (entity == null || subLevel == null || subLevel.isRemoved()) {
            return false;
        }
        LevelPlot plot = subLevel.getPlot();
        if (plot == null) {
            return false;
        }
        BoundingBox3ic pb = plot.getBoundingBox();
        if (pb == null || pb == BoundingBox3i.EMPTY || pb.volume() <= 0) {
            return false;
        }
        AABB worldBox = entity.getBoundingBox();
        double halfW = Math.min(0.28, Math.max(0.12, worldBox.getXsize() * 0.42));
        double halfD = Math.min(0.28, Math.max(0.12, worldBox.getZsize() * 0.42));
        Vec3 feetWorld = new Vec3((worldBox.minX + worldBox.maxX) * 0.5, worldBox.minY, (worldBox.minZ + worldBox.maxZ) * 0.5);
        Vector3d feetLocal = subLevel.logicalPose().transformPositionInverse(new Vector3d(feetWorld.x, feetWorld.y, feetWorld.z));
        AABB probe = new AABB(
                feetLocal.x - halfW, feetLocal.y - 0.35, feetLocal.z - halfD,
                feetLocal.x + halfW, feetLocal.y + 0.08, feetLocal.z + halfD
        );
        if (probe.maxX < pb.minX() || probe.minX > pb.maxX() + 1.0
                || probe.maxY < pb.minY() || probe.minY > pb.maxY() + 1.0
                || probe.maxZ < pb.minZ() || probe.minZ > pb.maxZ() + 1.0) {
            return false;
        }
        BlockGetter plotAccessor = plot.getEmbeddedLevelAccessor();
        CollisionContext ctx = CollisionContext.of(entity);
        int minX = Math.max(pb.minX(), Mth.floor(probe.minX));
        int maxX = Math.min(pb.maxX(), Mth.floor(probe.maxX));
        int minY = Math.max(pb.minY(), Mth.floor(probe.minY));
        int maxY = Math.min(pb.maxY(), Mth.floor(probe.maxY));
        int minZ = Math.max(pb.minZ(), Mth.floor(probe.minZ));
        int maxZ = Math.min(pb.maxZ(), Mth.floor(probe.maxZ));
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    mp.set(x, y, z);
                    BlockState state = plotAccessor.getBlockState(mp);
                    if (state.isAir()) continue;
                    VoxelShape shape = state.getCollisionShape(plotAccessor, mp, ctx);
                    if (!shape.isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    public static SubLevel findBoardingShip(Entity entity) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return null;
        }
        Level level = entity.level();
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        Vec3 center = entity.getBoundingBox().getCenter();
        List<BoardingCandidate> candidates = null;
        for (SubLevel candidate : container.getAllSubLevels()) {
            if (!canEnterShipVolume(entity, candidate)) {
                continue;
            }
            LevelPlot plot = candidate.getPlot();
            BoundingBox3ic pb = plot != null ? plot.getBoundingBox() : null;
            if (pb == null || pb == BoundingBox3i.EMPTY || pb.volume() <= 0) {
                continue;
            }
            double distSq = hullDistanceSq(pb, candidate.logicalPose(), center);
            boolean solidSupport = hasSolidFloorSupport(entity, candidate);
            Pose3dc last = candidate.lastPose();
            Vec3 shipStep = last != null
                    ? new Vec3(
                    candidate.logicalPose().position().x() - last.position().x(),
                    candidate.logicalPose().position().y() - last.position().y(),
                    candidate.logicalPose().position().z() - last.position().z())
                    : Vec3.ZERO;
            if (candidates == null) {
                candidates = new ArrayList<>(2);
            }
            candidates.add(new BoardingCandidate(candidate, distSq, shipStep, candidate.getUniqueId().toString(), solidSupport));
        }
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        return selectBestBoardingCandidate(candidates, entity.getDeltaMovement());
    }

    // при пересечении нескольких плотов берём ближайший к корпусу, а при равной дистанции — близкий по скорости
    @Nullable
    public static SubLevel selectBestBoardingCandidate(List<BoardingCandidate> candidates, Vec3 entityVelPerTick) {
        int idx = selectBestCandidateIndex(candidates, entityVelPerTick);
        return idx >= 0 ? candidates.get(idx).ship() : null;
    }

    public static int selectBestCandidateIndex(List<BoardingCandidate> candidates, Vec3 entityVelPerTick) {
        if (candidates == null || candidates.isEmpty()) {
            return -1;
        }
        int bestIdx = 0;
        BoardingCandidate best = candidates.get(0);
        for (int i = 1; i < candidates.size(); i++) {
            BoardingCandidate next = candidates.get(i);
            if (isCandidatePreferred(next, best, entityVelPerTick)) {
                best = next;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private static boolean isCandidatePreferred(BoardingCandidate a, BoardingCandidate b, Vec3 entityVel) {
        // корабль с твёрдой опорой под ногами всегда важнее пустого внешнего объёма
        if (a.hasSolidSupport() != b.hasSolidSupport()) {
            return a.hasSolidSupport();
        }
        double distA = Math.sqrt(Math.max(0.0, a.hullDistSq()));
        double distB = Math.sqrt(Math.max(0.0, b.hullDistSq()));
        if (Math.abs(distA - distB) >= HULL_TIE_DISTANCE_EPSILON) {
            return distA < distB;
        }
        double relVelSqA = a.shipVelocityPerTick().distanceToSqr(entityVel);
        double relVelSqB = b.shipVelocityPerTick().distanceToSqr(entityVel);
        if (Math.abs(relVelSqA - relVelSqB) > 1.0e-4) {
            return relVelSqA < relVelSqB;
        }
        if (a.hullDistSq() != b.hullDistSq()) {
            return a.hullDistSq() < b.hullDistSq();
        }
        return a.sortId().compareTo(b.sortId()) < 0;
    }

    @Nullable
    private static SubLevel findDirectHullHandoff(Entity entity, SubLevel current) {
        LevelPlot currPlot = current.getPlot();
        BoundingBox3ic currBox = currPlot != null ? currPlot.getBoundingBox() : null;
        if (currBox == null || currBox == BoundingBox3i.EMPTY || currBox.volume() <= 0) {
            return null;
        }
        Vec3 center = entity.getBoundingBox().getCenter();
        boolean currentHasSupport = hasSolidFloorSupport(entity, current);
        boolean outsideCurrentHull = hullDistanceSq(currBox, current.logicalPose(), center) > HANDOFF_LEAVE_HULL_SQ;
        if (currentHasSupport) {
            return null;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
        if (container == null) {
            return null;
        }
        SubLevel bestSupport = null;
        double bestSupportDistSq = Double.MAX_VALUE;
        SubLevel bestTouch = null;
        double bestTouchDistSq = HANDOFF_TOUCH_NEW_HULL_SQ;
        for (SubLevel candidate : container.getAllSubLevels()) {
            if (candidate == null || candidate == current || candidate.isRemoved() || candidate.getLevel() != entity.level()) {
                continue;
            }
            LevelPlot otherPlot = candidate.getPlot();
            BoundingBox3ic otherBox = otherPlot != null ? otherPlot.getBoundingBox() : null;
            if (otherBox == null || otherBox == BoundingBox3i.EMPTY || otherBox.volume() <= 0) {
                continue;
            }
            if (canEnterShipVolume(entity, candidate) && hasSolidFloorSupport(entity, candidate)) {
                double distSq = hullDistanceSq(otherBox, candidate.logicalPose(), center);
                if (distSq < bestSupportDistSq) {
                    bestSupportDistSq = distSq;
                    bestSupport = candidate;
                }
            }
            if (outsideCurrentHull) {
                double distSq = hullDistanceSq(otherBox, candidate.logicalPose(), center);
                if (distSq <= bestTouchDistSq) {
                    bestTouchDistSq = distSq;
                    bestTouch = candidate;
                }
            }
        }
        return bestSupport != null ? bestSupport : bestTouch;
    }

    public static void prepareBeforeCollide(Entity entity) {
        DETACHED_THIS_MOVE.remove(entity);
        if (entity instanceof ServerPlayer || !isEligible(entity)) {
            return;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return;
        }
        SubLevel tracking = ext.sable$getTrackingSubLevel();
        if (tracking != null) {
            JUST_BOARDED.remove(entity);
            if (!shouldKeepTracking(entity, tracking)) {
                SubLevel handoff = findBoardingShip(entity);
                if (handoff != null && handoff != tracking) {
                    JUST_BOARDED.put(entity, handoff);
                    LAST_CARRIED_WORLD.remove(entity);
                    ext.sable$setTrackingSubLevel(handoff);
                    return;
                }
                DETACHED_THIS_MOVE.put(entity, tracking);
                LAST_CARRIED_WORLD.remove(entity);
                ext.sable$setTrackingSubLevel(null);
                return;
            }
            SubLevel directSwitch = findDirectHullHandoff(entity, tracking);
            if (directSwitch != null) {
                LevelPlot currPlot = tracking.getPlot();
                BoundingBox3ic currBox = currPlot != null ? currPlot.getBoundingBox() : null;
                boolean outsideCurrentHull = currBox != null && currBox != BoundingBox3i.EMPTY
                        && hullDistanceSq(currBox, tracking.logicalPose(), entity.getBoundingBox().getCenter()) > HANDOFF_LEAVE_HULL_SQ;
                if (outsideCurrentHull) {
                    PENDING_HANDOFF.remove(entity);
                    JUST_BOARDED.put(entity, directSwitch);
                    LAST_CARRIED_WORLD.remove(entity);
                    ext.sable$setTrackingSubLevel(directSwitch);
                } else {
                    // ждём устойчивую опору на перекрывающемся плоту, чтобы не дёргаться туда-сюда под вращающимся корпусом
                    PendingHandoffEntry pending = PENDING_HANDOFF.get(entity);
                    int ticks = (pending != null && pending.target() == directSwitch) ? pending.ticks() + 1 : 1;
                    if (ticks >= 3) {
                        PENDING_HANDOFF.remove(entity);
                        JUST_BOARDED.put(entity, directSwitch);
                        LAST_CARRIED_WORLD.remove(entity);
                        ext.sable$setTrackingSubLevel(directSwitch);
                    } else {
                        PENDING_HANDOFF.put(entity, new PendingHandoffEntry(directSwitch, ticks));
                    }
                }
            } else {
                PENDING_HANDOFF.remove(entity);
            }
            return;
        }
        PENDING_HANDOFF.remove(entity);
        SubLevel boarding = findBoardingShip(entity);
        if (boarding != null) {
            LAST_DETACH_HANDOFF.remove(entity);
            JUST_BOARDED.put(entity, boarding);
            ext.sable$setTrackingSubLevel(boarding);
        }
    }

    // решаем коллизию в локальных координатах плота, чтобы на высокой скорости сущность не пролетала сквозь стены
    @Nullable
    public static SubLevelEntityCollision.CollisionInfo tryCollideInLocalSpace(
            Entity entity,
            Vec3 collisionMotionMoj,
            LevelReusedVectors sink
    ) {
        if (entity instanceof ServerPlayer || !isEligible(entity) || sink == null) {
            return null;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return null;
        }
        SubLevel ship = ext.sable$getTrackingSubLevel();
        if (ship == null || ship.isRemoved() || ship.getLevel() != entity.level()) {
            return null;
        }
        LevelPlot plot = ship.getPlot();
        if (plot == null) {
            return null;
        }
        BoundingBox3ic plotBox = plot.getBoundingBox();
        if ((plotBox == null || plotBox == BoundingBox3i.EMPTY || plotBox.volume() <= 0)
                && plot.getLoadedChunks().isEmpty()) {
            return null;
        }

        Pose3d currPose = ship.logicalPose();
        Pose3d prevPose = new Pose3d(ship.lastPose());
        if (prevPose.rotationPoint().lengthSquared() <= 0.0 && currPose.rotationPoint().lengthSquared() > 0.0) {
            prevPose.rotationPoint().set(currPose.rotationPoint());
        }

        AABB worldBox = entity.getBoundingBox();
        Vec3 worldCenterVec = worldBox.getCenter();
        Vector3d worldCenterStart = new Vector3d(worldCenterVec.x, worldCenterVec.y, worldCenterVec.z);

        PlacedPoseEntry placedEntry = ALIGNED_PLACED_POSE.remove(entity);
        boolean justBoarded = (JUST_BOARDED.remove(entity) == ship);
        CarriedWorldEntry prevCarried = LAST_CARRIED_WORLD.get(entity);
        boolean carriedSameShipRecently = prevCarried != null
                && prevCarried.ship() == ship
                && entity.level().getGameTime() - prevCarried.tick() <= 2L;
        if (placedEntry != null && placedEntry.ship() == ship) {
            prevPose.set(placedEntry.pose());
        } else if (justBoarded && !carriedSameShipRecently && !isInsidePoseVolume(entity, ship, prevPose, worldBox)) {
            prevPose.set(currPose);
        }

        Vector3d localCenterStart = prevPose.transformPositionInverse(new Vector3d(worldCenterStart));
        Vector3d localMotion = currPose.transformNormalInverse(
                new Vector3d(collisionMotionMoj.x, collisionMotionMoj.y, collisionMotionMoj.z)
        );

        Quaterniondc customOrientation = EntitySubLevelUtil.getCustomEntityOrientation(entity, 0.0f);
        Vector3d worldUp = new Vector3d(0.0, 1.0, 0.0);
        Quaterniond worldBoxOri = new Quaterniond().rotateY(SubLevelEntityCollision.getHitBoxYaw(currPose));
        if (customOrientation != null) {
            customOrientation.transform(worldUp);
            SubLevelEntityCollision.transformEntityBoundingBox(customOrientation, worldBoxOri, worldUp);
        }
        Quaterniond invShipOri = currPose.orientation().invert(new Quaterniond());
        Quaterniond localBoxOri = new Quaterniond(invShipOri).mul(worldBoxOri);
        Vector3d localUp = invShipOri.transform(new Vector3d(worldUp));
        if (localUp.lengthSquared() > 1e-8) {
            localUp.normalize();
        } else {
            localUp.set(0.0, 1.0, 0.0);
        }

        Vector3d entityDims = new Vector3d(worldBox.getXsize(), worldBox.getYsize(), worldBox.getZsize());
        LevelAccelerator accel = new LevelAccelerator(entity.level());
        BlockGetter plotAccessor = plot.getEmbeddedLevelAccessor();
        CollisionContext ctx = CollisionContext.of(entity);
        List<SubLevel> nearbyOtherShips = collectNearbyOtherShips(entity, ship, prevPose, currPose, collisionMotionMoj);

        Vector3d localCenter = new Vector3d(localCenterStart);
        boolean hitHorizontal;
        boolean hitVertical;
        boolean hitBelow;

        if (isLocalAxisAligned(localBoxOri)) {
            LocalSolveResult res = solveLocalAxisAligned(
                    entity, accel, plot, plotAccessor, ctx, plotBox, currPose,
                    entityDims, localMotion, localCenter, nearbyOtherShips, sink
            );
            hitHorizontal = res.hitHorizontal;
            hitVertical = res.hitVertical;
            hitBelow = res.hitBelow;
        } else {
            LocalSolveResult res = solveLocalTiltedOBB(
                    entity, accel, plot, plotAccessor, ctx, plotBox, currPose,
                    entityDims, localBoxOri, localUp, localMotion, localCenter, nearbyOtherShips, sink
            );
            hitHorizontal = res.hitHorizontal;
            hitVertical = res.hitVertical;
            hitBelow = res.hitBelow;
        }

        Vector3d carriedWorldStart = currPose.transformPosition(new Vector3d(localCenterStart));
        Vector3d carriedWorldEnd = currPose.transformPosition(new Vector3d(localCenter));

        Vector3d shipCarry = new Vector3d(carriedWorldStart).sub(worldCenterStart);
        Vector3d collidedWorldMotion = new Vector3d(carriedWorldEnd).sub(carriedWorldStart);

        SubLevelEntityCollision.CollisionInfo info = new SubLevelEntityCollision.CollisionInfo();
        info.preTrackingSubLevel = ship;
        info.trackingSubLevel = ship;
        info.preDeltaMovement = entity.getDeltaMovement();
        info.motion = new Vec3(collidedWorldMotion.x, collidedWorldMotion.y, collidedWorldMotion.z);
        Vec3 carryVec = new Vec3(shipCarry.x, shipCarry.y, shipCarry.z);
        info.inheritedMotion = carryVec.lengthSqr() >= 1e-8 ? carryVec : null;
        info.horizontalCollision = hitHorizontal;
        info.subLevelHorizontalCollision = hitHorizontal;
        info.verticalCollision = hitVertical;
        info.verticalCollisionBelow = hitBelow;
        if (hitBelow) {
            entity.setOnGround(true);
        }
        return info;
    }

    public static boolean isAxisAlignedRotation(Quaterniondc q) {
        if (q == null) {
            return true;
        }
        Vector3d ex = q.transform(new Vector3d(1.0, 0.0, 0.0));
        Vector3d ez = q.transform(new Vector3d(0.0, 0.0, 1.0));
        boolean exCardinal = Math.abs(ex.y) < 0.02 && (Math.abs(ex.x) > 0.998 || Math.abs(ex.z) > 0.998);
        boolean ezCardinal = Math.abs(ez.y) < 0.02 && (Math.abs(ez.x) > 0.998 || Math.abs(ez.z) > 0.998);
        return exCardinal && ezCardinal;
    }

    // ванильный Entity#move независимо обнуляет x/z при упоре в диагональную стену — вместо этого проецируем скорость на касательную
    @Nullable
    public static Vec3 computeRotatedShipSlideVelocity(Entity entity, Vec3 requestedMove, Vec3 actualMove, double keepY) {
        if (entity == null || requestedMove == null || actualMove == null) {
            return null;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return null;
        }
        SubLevel tracking = ext.sable$getTrackingSubLevel();
        if (tracking == null || tracking.isRemoved() || tracking.getLevel() != entity.level()) {
            return null;
        }
        if (isAxisAlignedRotation(tracking.logicalPose().orientation())) {
            return null;
        }
        return computeRotatedWallSlideDelta(requestedMove, actualMove, entity.getDeltaMovement(), keepY);
    }

    public static Vec3 computeRotatedWallSlideDelta(Vec3 requestedMove, Vec3 actualMove, Vec3 currentDelta, double keepY) {
        double actualHorizSq = actualMove.x * actualMove.x + actualMove.z * actualMove.z;
        if (actualHorizSq < 1.0e-10) {
            return new Vec3(0.0, keepY, 0.0);
        }
        double bx = requestedMove.x - actualMove.x;
        double bz = requestedMove.z - actualMove.z;
        double bLenSq = bx * bx + bz * bz;
        if (bLenSq < 1.0e-10) {
            return new Vec3(currentDelta.x, keepY, currentDelta.z);
        }
        double invLen = 1.0 / Math.sqrt(bLenSq);
        double nx = bx * invLen;
        double nz = bz * invLen;
        double dot = currentDelta.x * nx + currentDelta.z * nz;
        if (dot > 0.0) {
            return new Vec3(currentDelta.x - nx * dot, keepY, currentDelta.z - nz * dot);
        }
        return new Vec3(currentDelta.x, keepY, currentDelta.z);
    }

    private static boolean isLocalAxisAligned(Quaterniondc localBoxOri) {
        return Math.abs(localBoxOri.w()) >= AXIS_ALIGN_W_THRESHOLD;
    }

    private static final class LocalSolveResult {
        boolean hitHorizontal;
        boolean hitVertical;
        boolean hitBelow;
        int substeps;
        int nonAirCount;
        int plotChunkNonAir;
        int satHits;
        double depenetration;
    }

    private static LocalSolveResult solveLocalAxisAligned(
            Entity entity,
            LevelAccelerator accel,
            LevelPlot plot,
            @Nullable BlockGetter plotAccessor,
            CollisionContext ctx,
            BoundingBox3ic plotBox,
            Pose3dc currPose,
            Vector3d entityDims,
            Vector3d localMotion,
            Vector3d localCenter,
            List<SubLevel> nearbyOtherShips,
            LevelReusedVectors sink
    ) {
        LocalSolveResult res = new LocalSolveResult();
        AABB box = AABB.ofSize(
                new Vec3(localCenter.x, localCenter.y, localCenter.z),
                entityDims.x, entityDims.y, entityDims.z
        );
        LocalShapeList shapes = new LocalShapeList();

        // мягкое выталкивание из блока, если сущность уже пересекла его (без отката обратно внутрь)
        res.depenetration = depenetrateLocalBox(accel, plot, plotAccessor, ctx, plotBox, box, shapes);
        if (res.depenetration > 0.0) {
            box = box.move(shapes.lastPushX, shapes.lastPushY, shapes.lastPushZ);
            if (shapes.lastPushY > 1e-5) {
                res.hitVertical = true;
                res.hitBelow = true;
            } else if (shapes.lastPushY < -1e-5) {
                res.hitVertical = true;
            }
            if (Math.abs(shapes.lastPushX) > 1e-5 || Math.abs(shapes.lastPushZ) > 1e-5) {
                res.hitHorizontal = true;
            }
        }

        int substeps = Mth.clamp((int) Math.ceil(localMotion.length() / AXIS_SWEEP_MAX_STEP), 1, MAX_AXIS_SUBSTEPS);
        res.substeps = substeps;
        double inv = 1.0 / substeps;
        double stepDx = localMotion.x * inv;
        double stepDy = localMotion.y * inv;
        double stepDz = localMotion.z * inv;

        for (int step = 0; step < substeps; step++) {
            AABB beforeStep = box;
            AABB sweptQuery = box.expandTowards(stepDx, stepDy, stepDz).inflate(1.0e-4);
            shapes.collect(accel, plot, plotAccessor, ctx, plotBox, sweptQuery);
            res.nonAirCount = shapes.nonAirCount;
            res.plotChunkNonAir = shapes.plotChunkNonAir;

            double sy = shapes.collideAxis(Direction.Axis.Y, box, stepDy);
            box = box.move(0.0, sy, 0.0);
            boolean stepHitY = !Mth.equal(stepDy, sy);
            if (stepHitY) {
                res.hitVertical = true;
                if (stepDy < 0.0) {
                    res.hitBelow = true;
                }
            }

            boolean zFirst = Math.abs(stepDx) < Math.abs(stepDz);
            double sx;
            double sz;
            if (zFirst) {
                sz = shapes.collideAxis(Direction.Axis.Z, box, stepDz);
                box = box.move(0.0, 0.0, sz);
                sx = shapes.collideAxis(Direction.Axis.X, box, stepDx);
                box = box.move(sx, 0.0, 0.0);
            } else {
                sx = shapes.collideAxis(Direction.Axis.X, box, stepDx);
                box = box.move(sx, 0.0, 0.0);
                sz = shapes.collideAxis(Direction.Axis.Z, box, stepDz);
                box = box.move(0.0, 0.0, sz);
            }
            boolean stepHitHoriz = !Mth.equal(stepDx, sx) || !Mth.equal(stepDz, sz);
            if (stepHitHoriz) {
                res.hitHorizontal = true;
            }

            // автоподъём на ступеньку только если упёрлись в преграду, стоя на опоре
            if (stepHitHoriz && (res.hitBelow || entity.onGround()) && entity.maxUpStep() > 0.05f
                    && (stepDx * stepDx + stepDz * stepDz) > 1.0e-9) {
                double maxStep = entity.maxUpStep();
                AABB stepQuery = beforeStep.expandTowards(stepDx, maxStep, stepDz).inflate(1.0e-4);
                shapes.collect(accel, plot, plotAccessor, ctx, plotBox, stepQuery);
                double up = shapes.collideAxis(Direction.Axis.Y, beforeStep, maxStep);
                if (up > 1.0e-4) {
                    AABB lifted = beforeStep.move(0.0, up, 0.0);
                    double sx2;
                    double sz2;
                    if (zFirst) {
                        sz2 = shapes.collideAxis(Direction.Axis.Z, lifted, stepDz);
                        lifted = lifted.move(0.0, 0.0, sz2);
                        sx2 = shapes.collideAxis(Direction.Axis.X, lifted, stepDx);
                        lifted = lifted.move(sx2, 0.0, 0.0);
                    } else {
                        sx2 = shapes.collideAxis(Direction.Axis.X, lifted, stepDx);
                        lifted = lifted.move(sx2, 0.0, 0.0);
                        sz2 = shapes.collideAxis(Direction.Axis.Z, lifted, stepDz);
                        lifted = lifted.move(0.0, 0.0, sz2);
                    }
                    double horizOldSq = sx * sx + sz * sz;
                    double horizNewSq = sx2 * sx2 + sz2 * sz2;
                    if (horizNewSq > horizOldSq + 1.0e-5) {
                        double dropTarget = -up + Math.min(0.0, sy);
                        double down = shapes.collideAxis(Direction.Axis.Y, lifted, dropTarget);
                        AABB landed = lifted.move(0.0, down, 0.0);
                        // принимаем подъём только если опустились на опору и не упёрлись в потолок
                        if (down > dropTarget + 1.0e-4 && !shapes.hasAnyOverlap(landed)) {
                            box = landed;
                            res.hitBelow = true;
                            res.hitVertical = true;
                        }
                    }
                }
            }

            if (!nearbyOtherShips.isEmpty()) {
                Vec3 c = box.getCenter();
                Vector3d tmpCenter = new Vector3d(c.x, c.y, c.z);
                double halfDiag = 0.5 * entityDims.length() + 0.65;
                OrientedBoundingBox3d blockOBB = new OrientedBoundingBox3d(sink);
                blockOBB.setOrientation(new Quaterniond());
                Vector3d boxCenter = new Vector3d();
                Vector3d mtv = new Vector3d();
                Vector3d maxMtv = new Vector3d();
                int[] counts = new int[2];
                for (SubLevel other : nearbyOtherShips) {
                    if (resolveOverlapWithOtherShip(
                            accel, ctx, currPose, other, entityDims, new Quaterniond(),
                            tmpCenter, halfDiag, blockOBB, boxCenter, mtv, maxMtv, sink, counts
                    )) {
                        res.hitHorizontal = true;
                    }
                }
                box = AABB.ofSize(new Vec3(tmpCenter.x, tmpCenter.y, tmpCenter.z), entityDims.x, entityDims.y, entityDims.z);
            }
        }

        Vec3 finalCenter = box.getCenter();
        localCenter.set(finalCenter.x, finalCenter.y, finalCenter.z);
        return res;
    }

    private static double depenetrateLocalBox(
            LevelAccelerator accel,
            LevelPlot plot,
            @Nullable BlockGetter plotAccessor,
            CollisionContext ctx,
            BoundingBox3ic plotBox,
            AABB startBox,
            LocalShapeList shapes
    ) {
        shapes.lastPushX = 0.0;
        shapes.lastPushY = 0.0;
        shapes.lastPushZ = 0.0;

        AABB box = startBox;
        double totalX = 0.0;
        double totalY = 0.0;
        double totalZ = 0.0;
        double[] pushOut = new double[3];

        for (int iter = 0; iter < 6; iter++) {
            shapes.collect(accel, plot, plotAccessor, ctx, plotBox, box.inflate(1.0e-4));
            if (!shapes.findMinPushOut(box, pushOut)) {
                break;
            }
            double nx = totalX + pushOut[0];
            double ny = totalY + pushOut[1];
            double nz = totalZ + pushOut[2];
            double lenSq = nx * nx + ny * ny + nz * nz;
            if (lenSq > MAX_DEPENETRATE_PER_TICK * MAX_DEPENETRATE_PER_TICK) {
                double scale = MAX_DEPENETRATE_PER_TICK / Math.sqrt(lenSq);
                nx *= scale;
                ny *= scale;
                nz *= scale;
                box = startBox.move(nx, ny, nz);
                totalX = nx;
                totalY = ny;
                totalZ = nz;
                break;
            }
            totalX = nx;
            totalY = ny;
            totalZ = nz;
            box = startBox.move(totalX, totalY, totalZ);
        }

        shapes.lastPushX = totalX;
        shapes.lastPushY = totalY;
        shapes.lastPushZ = totalZ;
        return Math.sqrt(totalX * totalX + totalY * totalY + totalZ * totalZ);
    }

    private static LocalSolveResult solveLocalTiltedOBB(
            Entity entity,
            LevelAccelerator accel,
            LevelPlot plot,
            @Nullable BlockGetter plotAccessor,
            CollisionContext ctx,
            BoundingBox3ic plotBox,
            Pose3dc currPose,
            Vector3d entityDims,
            Quaterniond localBoxOri,
            Vector3d localUp,
            Vector3d localMotion,
            Vector3d localCenter,
            List<SubLevel> nearbyOtherShips,
            LevelReusedVectors sink
    ) {
        LocalSolveResult res = new LocalSolveResult();
        double halfDiag = 0.5 * entityDims.length() + 0.65;
        OrientedBoundingBox3d entityOBB = new OrientedBoundingBox3d(localCenter, entityDims, localBoxOri, sink);
        OrientedBoundingBox3d blockOBB = new OrientedBoundingBox3d(sink);
        blockOBB.setOrientation(new Quaterniond());

        int localSubsteps = Mth.clamp((int) Math.ceil(localMotion.length() / LOCAL_SUBSTEP_MAX), 1, MAX_LOCAL_SUBSTEPS);
        res.substeps = localSubsteps;
        double invSteps = 1.0 / localSubsteps;

        Vector3d stepDelta = new Vector3d(localMotion).mul(invSteps);
        Vector3d mtv = new Vector3d();
        Vector3d maxMtv = new Vector3d();
        Vector3d boxCenter = new Vector3d();
        int[] blockCounts = new int[2];

        Vector3d tangentA = Math.abs(localUp.x) < 0.9
                ? new Vector3d(1.0, 0.0, 0.0)
                : new Vector3d(0.0, 0.0, 1.0);
        tangentA.fma(-tangentA.dot(localUp), localUp).normalize();
        Vector3d tangentB = new Vector3d(localUp).cross(tangentA);

        // выталкивание без отката внутрь блока
        for (int iter = 0; iter < 6; iter++) {
            double lenSq = resolveMaxBlockOverlap(
                    accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                    entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
            );
            res.nonAirCount = blockCounts[0];
            res.plotChunkNonAir = blockCounts[1];
            if (lenSq <= 1e-10) {
                break;
            }
            res.satHits++;
            res.depenetration += Math.sqrt(lenSq);
            localCenter.add(maxMtv);
            entityOBB.setPosition(localCenter);
        }

        for (int step = 0; step < localSubsteps; step++) {
            Vector3d beforeStep = new Vector3d(localCenter);
            double upDot = stepDelta.dot(localUp);
            Vector3d upStep = new Vector3d(localUp).mul(upDot);
            Vector3d horizStep = new Vector3d(stepDelta).sub(upStep);

            if (upStep.lengthSquared() > 1e-12) {
                Vector3d beforeUp = new Vector3d(localCenter);
                double beforeUpOverlap = resolveMaxBlockOverlap(
                        accel, plot, plotAccessor, ctx, plotBox, beforeUp, halfDiag,
                        entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                );
                localCenter.add(upStep);
                entityOBB.setPosition(localCenter);
                for (int iter = 0; iter < 8; iter++) {
                    double maxLenSq = resolveMaxBlockOverlap(
                            accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                            entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                    );
                    if (iter == 0) {
                        res.nonAirCount = blockCounts[0];
                        res.plotChunkNonAir = blockCounts[1];
                    }
                    if (maxLenSq <= 1e-12) {
                        break;
                    }
                    res.satHits++;
                    localCenter.add(maxMtv);
                    entityOBB.setPosition(localCenter);

                    double mtvLen = Math.sqrt(maxLenSq);
                    res.depenetration = Math.max(res.depenetration, mtvLen);
                    double upProj = maxMtv.dot(localUp) / mtvLen;
                    if (upProj > 0.7) {
                        res.hitBelow = true;
                        res.hitVertical = true;
                    } else if (upProj < -0.7) {
                        res.hitVertical = true;
                    } else {
                        res.hitHorizontal = true;
                    }
                }
                double remAfterUp = resolveMaxBlockOverlap(
                        accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                        entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                );
                // откатываем только если исходная точка была чистой, обратно внутрь блока не возвращаем
                if (beforeUpOverlap <= 1e-5 && remAfterUp > 2e-3) {
                    localCenter.set(beforeUp);
                    entityOBB.setPosition(localCenter);
                    res.hitVertical = true;
                    if (upDot < 0.0) {
                        res.hitBelow = true;
                    }
                } else if (beforeUpOverlap > 1e-5 && remAfterUp > beforeUpOverlap + 1e-4) {
                    localCenter.set(beforeUp);
                    entityOBB.setPosition(localCenter);
                }
            }

            double stepA = horizStep.dot(tangentA);
            double stepB = horizStep.dot(tangentB);
            boolean stepHitHorizontal = false;
            boolean movedAnyAxis = false;

            if (Math.abs(stepA) > 1e-6) {
                movedAnyAxis = true;
                if (resolveHorizontalAxisStep(
                        accel, plot, plotAccessor, ctx, plotBox, localUp, localCenter, halfDiag,
                        entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts,
                        new Vector3d(tangentA).mul(stepA)
                )) {
                    res.hitHorizontal = true;
                    stepHitHorizontal = true;
                }
                res.nonAirCount = blockCounts[0];
                res.plotChunkNonAir = blockCounts[1];
            }

            if (Math.abs(stepB) > 1e-6) {
                movedAnyAxis = true;
                if (resolveHorizontalAxisStep(
                        accel, plot, plotAccessor, ctx, plotBox, localUp, localCenter, halfDiag,
                        entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts,
                        new Vector3d(tangentB).mul(stepB)
                )) {
                    res.hitHorizontal = true;
                    stepHitHorizontal = true;
                }
                res.nonAirCount = blockCounts[0];
                res.plotChunkNonAir = blockCounts[1];
            }

            if (!movedAnyAxis) {
                if (resolveHorizontalAxisStep(
                        accel, plot, plotAccessor, ctx, plotBox, localUp, localCenter, halfDiag,
                        entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts, new Vector3d()
                )) {
                    res.hitHorizontal = true;
                    stepHitHorizontal = true;
                }
                res.nonAirCount = blockCounts[0];
                res.plotChunkNonAir = blockCounts[1];
            }

            if (stepHitHorizontal && horizStep.lengthSquared() > 1e-8 && entity.maxUpStep() > 0.05f && (res.hitBelow || entity.onGround())) {
                double stepUpAmt = entity.maxUpStep();
                Vector3d lifted = new Vector3d(beforeStep).fma(stepUpAmt, localUp);
                entityOBB.setPosition(lifted);
                double headClearRem = resolveMaxBlockOverlap(
                        accel, plot, plotAccessor, ctx, plotBox, lifted, halfDiag,
                        entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                );
                if (headClearRem <= 1e-6) {
                    Vector3d stepped = new Vector3d(lifted).add(horizStep);
                    entityOBB.setPosition(stepped);
                    for (int iter = 0; iter < 4; iter++) {
                        double maxLenSq = resolveMaxBlockOverlap(
                                accel, plot, plotAccessor, ctx, plotBox, stepped, halfDiag,
                                entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                        );
                        if (maxLenSq <= 1e-12) {
                            break;
                        }
                        stepped.add(maxMtv);
                        entityOBB.setPosition(stepped);
                    }
                    double checkRem = resolveMaxBlockOverlap(
                            accel, plot, plotAccessor, ctx, plotBox, stepped, halfDiag,
                            entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                    );
                    Vector3d gained = new Vector3d(stepped).sub(beforeStep);
                    Vector3d blocked = new Vector3d(localCenter).sub(beforeStep);
                    double gainedHoriz = gained.lengthSquared() - Math.pow(gained.dot(localUp), 2);
                    double blockedHoriz = blocked.lengthSquared() - Math.pow(blocked.dot(localUp), 2);
                    if (checkRem <= 1e-6 && gainedHoriz > blockedHoriz + 1e-3) {
                        // опускаемся обратно на ступеньку, чтобы не подпрыгивать у стены
                        Vector3d dropped = new Vector3d(stepped).fma(-stepUpAmt + Math.min(0.0, upDot), localUp);
                        entityOBB.setPosition(dropped);
                        boolean hitFloorAfterStep = false;
                        for (int iter = 0; iter < 4; iter++) {
                            double lenSq = resolveMaxBlockOverlap(
                                    accel, plot, plotAccessor, ctx, plotBox, dropped, halfDiag,
                                    entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                            );
                            if (lenSq <= 1e-12) break;
                            if (maxMtv.dot(localUp) > 0.0) {
                                hitFloorAfterStep = true;
                            }
                            dropped.add(maxMtv);
                            entityOBB.setPosition(dropped);
                        }
                        if (hitFloorAfterStep && resolveMaxBlockOverlap(
                                accel, plot, plotAccessor, ctx, plotBox, dropped, halfDiag,
                                entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                        ) <= 1e-5) {
                            localCenter.set(dropped);
                        }
                    }
                }
                entityOBB.setPosition(localCenter);
            }

            if (!nearbyOtherShips.isEmpty()) {
                for (SubLevel other : nearbyOtherShips) {
                    if (resolveOverlapWithOtherShip(
                            accel, ctx, currPose, other, entityDims, localBoxOri,
                            localCenter, halfDiag, blockOBB, boxCenter, mtv, maxMtv, sink, blockCounts
                    )) {
                        res.hitHorizontal = true;
                    }
                }
                entityOBB.setPosition(localCenter);
            }
        }

        return res;
    }

    private static boolean resolveHorizontalAxisStep(
            LevelAccelerator accel,
            LevelPlot plot,
            @Nullable BlockGetter plotAccessor,
            CollisionContext ctx,
            BoundingBox3ic plotBox,
            Vector3d localUp,
            Vector3d localCenter,
            double halfDiag,
            OrientedBoundingBox3d entityOBB,
            OrientedBoundingBox3d blockOBB,
            Vector3d boxCenter,
            Vector3d mtv,
            Vector3d maxMtv,
            int[] blockCounts,
            Vector3d axisStep
    ) {
        Vector3d beforeAxis = new Vector3d(localCenter);
        entityOBB.setPosition(beforeAxis);
        double beforeOverlap = resolveMaxBlockOverlap(
                accel, plot, plotAccessor, ctx, plotBox, beforeAxis, halfDiag,
                entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
        );

        boolean hitAxis = false;
        Vector3d lastWallNormal = null;
        localCenter.add(axisStep);
        entityOBB.setPosition(localCenter);

        for (int iter = 0; iter < 12; iter++) {
            double maxLenSq = resolveMaxBlockOverlap(
                    accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                    entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
            );
            if (maxLenSq <= 1e-12) {
                break;
            }
            localCenter.add(maxMtv);
            entityOBB.setPosition(localCenter);
            double mtvLen = Math.sqrt(maxLenSq);
            double upProj = Math.abs(maxMtv.dot(localUp) / mtvLen);
            if (upProj <= 0.7) {
                hitAxis = true;
                lastWallNormal = new Vector3d(maxMtv).mul(1.0 / mtvLen);
            }
        }

        double remAfter = resolveMaxBlockOverlap(
                accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
        );
        // если SAT не сошёлся в наклонном углу стена+пол, пробуем скользить строго вдоль стены
        if (beforeOverlap <= 1e-5 && remAfter > 2e-3) {
            boolean slid = false;
            if (lastWallNormal != null) {
                double intoWall = axisStep.dot(lastWallNormal);
                if (intoWall < 0.0) {
                    Vector3d slideStep = new Vector3d(axisStep).fma(-intoWall, lastWallNormal);
                    if (slideStep.lengthSquared() > 1e-8) {
                        localCenter.set(beforeAxis).add(slideStep);
                        entityOBB.setPosition(localCenter);
                        for (int iter = 0; iter < 8; iter++) {
                            double maxLenSq = resolveMaxBlockOverlap(
                                    accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                                    entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                            );
                            if (maxLenSq <= 1e-12) {
                                break;
                            }
                            localCenter.add(maxMtv);
                            entityOBB.setPosition(localCenter);
                        }
                        double slideRem = resolveMaxBlockOverlap(
                                accel, plot, plotAccessor, ctx, plotBox, localCenter, halfDiag,
                                entityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
                        );
                        if (slideRem <= 2e-3) {
                            slid = true;
                        }
                    }
                }
            }
            if (!slid) {
                localCenter.set(beforeAxis);
                entityOBB.setPosition(localCenter);
            }
            hitAxis = true;
        } else if (beforeOverlap > 1e-5 && remAfter > beforeOverlap + 1e-4) {
            localCenter.set(beforeAxis);
            entityOBB.setPosition(localCenter);
            hitAxis = true;
        }
        return hitAxis;
    }

    private static final class LocalShapeList {
        private VoxelShape[] shapes = new VoxelShape[64];
        private int[] xs = new int[64];
        private int[] ys = new int[64];
        private int[] zs = new int[64];
        private int count;
        int nonAirCount;
        int plotChunkNonAir;
        double lastPushX;
        double lastPushY;
        double lastPushZ;

        void collect(
                LevelAccelerator accel,
                LevelPlot plot,
                @Nullable BlockGetter plotAccessor,
                CollisionContext ctx,
                @Nullable BoundingBox3ic plotBox,
                AABB localQuery
        ) {
            this.count = 0;
            this.nonAirCount = 0;
            this.plotChunkNonAir = 0;

            int minX = Mth.floor(localQuery.minX);
            int minY = Mth.floor(localQuery.minY);
            int minZ = Mth.floor(localQuery.minZ);
            int maxX = Mth.floor(localQuery.maxX);
            int maxY = Mth.floor(localQuery.maxY);
            int maxZ = Mth.floor(localQuery.maxZ);

            if (plotBox != null && plotBox != BoundingBox3i.EMPTY && plotBox.volume() > 0) {
                minX = Math.max(plotBox.minX(), minX);
                minY = Math.max(plotBox.minY(), minY);
                minZ = Math.max(plotBox.minZ(), minZ);
                maxX = Math.min(plotBox.maxX(), maxX);
                maxY = Math.min(plotBox.maxY(), maxY);
                maxZ = Math.min(plotBox.maxZ(), maxZ);
            }
            if (minX > maxX || minY > maxY || minZ > maxZ) {
                return;
            }

            BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();
            int cachedChunkX = Integer.MIN_VALUE;
            int cachedChunkZ = Integer.MIN_VALUE;
            LevelChunk cachedPlotChunk = null;

            for (int bx = minX; bx <= maxX; bx++) {
                int cx = bx >> 4;
                for (int bz = minZ; bz <= maxZ; bz++) {
                    int cz = bz >> 4;
                    if (cx != cachedChunkX || cz != cachedChunkZ) {
                        cachedChunkX = cx;
                        cachedChunkZ = cz;
                        cachedPlotChunk = plot.getChunk(plot.toLocal(new ChunkPos(cx, cz)));
                    }
                    for (int by = minY; by <= maxY; by++) {
                        mPos.set(bx, by, bz);
                        BlockState plotState = cachedPlotChunk != null ? cachedPlotChunk.getBlockState(mPos) : null;
                        BlockState state;
                        if (plotState != null) {
                            state = plotState;
                            if (!plotState.isAir()) {
                                this.plotChunkNonAir++;
                                this.nonAirCount++;
                            }
                        } else {
                            state = accel.getBlockState(mPos);
                            if (!state.isAir()) {
                                this.nonAirCount++;
                            }
                        }
                        if (state.isAir()) {
                            continue;
                        }
                        BlockGetter shapeGetter = cachedPlotChunk != null
                                ? (plotAccessor != null ? plotAccessor : cachedPlotChunk.getLevel())
                                : accel;
                        VoxelShape shape = state.getCollisionShape(shapeGetter, mPos, ctx);
                        if (shape.isEmpty() && shapeGetter != accel) {
                            shape = state.getCollisionShape(accel, mPos, ctx);
                        }
                        if (shape.isEmpty()) {
                            continue;
                        }
                        add(bx, by, bz, shape);
                    }
                }
            }
        }

        private void add(int bx, int by, int bz, VoxelShape shape) {
            if (this.count == this.shapes.length) {
                int next = this.shapes.length * 2;
                this.shapes = Arrays.copyOf(this.shapes, next);
                this.xs = Arrays.copyOf(this.xs, next);
                this.ys = Arrays.copyOf(this.ys, next);
                this.zs = Arrays.copyOf(this.zs, next);
            }
            int idx = this.count++;
            this.xs[idx] = bx;
            this.ys[idx] = by;
            this.zs[idx] = bz;
            this.shapes[idx] = shape;
        }

        double collideAxis(Direction.Axis axis, AABB entityBox, double desiredOffset) {
            double result = desiredOffset;
            if (Math.abs(result) < 1.0e-7) {
                return 0.0;
            }
            for (int i = 0; i < this.count; i++) {
                AABB relBox = entityBox.move(-this.xs[i], -this.ys[i], -this.zs[i]);
                result = this.shapes[i].collide(axis, relBox, result);
                if (Math.abs(result) < 1.0e-7) {
                    return 0.0;
                }
            }
            return result;
        }

        boolean hasAnyOverlap(AABB entityBox) {
            for (int i = 0; i < this.count; i++) {
                int bx = this.xs[i];
                int by = this.ys[i];
                int bz = this.zs[i];
                Iterator<BoundingBox3dc> it = ((FastVoxelShapeIterable) this.shapes[i]).sable$allBoxes();
                while (it.hasNext()) {
                    BoundingBox3dc b = it.next();
                    if (entityBox.maxX > bx + b.minX() + 1.0e-5 && entityBox.minX < bx + b.maxX() - 1.0e-5
                            && entityBox.maxY > by + b.minY() + 1.0e-5 && entityBox.minY < by + b.maxY() - 1.0e-5
                            && entityBox.maxZ > bz + b.minZ() + 1.0e-5 && entityBox.minZ < bz + b.maxZ() - 1.0e-5) {
                        return true;
                    }
                }
            }
            return false;
        }

        boolean findMinPushOut(AABB entityBox, double[] outPush) {
            double bestMag = Double.POSITIVE_INFINITY;
            double bestX = 0.0, bestY = 0.0, bestZ = 0.0;
            boolean found = false;

            for (int i = 0; i < this.count; i++) {
                int bx = this.xs[i];
                int by = this.ys[i];
                int bz = this.zs[i];
                Iterator<BoundingBox3dc> it = ((FastVoxelShapeIterable) this.shapes[i]).sable$allBoxes();
                while (it.hasNext()) {
                    BoundingBox3dc b = it.next();
                    double bMinX = bx + b.minX(), bMaxX = bx + b.maxX();
                    double bMinY = by + b.minY(), bMaxY = by + b.maxY();
                    double bMinZ = bz + b.minZ(), bMaxZ = bz + b.maxZ();

                    double oxPos = bMaxX - entityBox.minX;
                    double oxNeg = entityBox.maxX - bMinX;
                    double oyPos = bMaxY - entityBox.minY;
                    double oyNeg = entityBox.maxY - bMinY;
                    double ozPos = bMaxZ - entityBox.minZ;
                    double ozNeg = entityBox.maxZ - bMinZ;

                    if (oxPos <= 1.0e-5 || oxNeg <= 1.0e-5
                            || oyPos <= 1.0e-5 || oyNeg <= 1.0e-5
                            || ozPos <= 1.0e-5 || ozNeg <= 1.0e-5) {
                        continue;
                    }
                    found = true;
                    double pad = 1.0e-4;
                    double px = oxPos < oxNeg ? (oxPos + pad) : -(oxNeg + pad);
                    double py = oyPos <= oyNeg ? (oyPos + pad) : -(oyNeg + pad);
                    double pz = ozPos < ozNeg ? (ozPos + pad) : -(ozNeg + pad);

                    // чуть предпочитаем подъём вверх из пола, чтобы не сталкивать игрока вбок со ступеньки
                    double ax = Math.abs(px);
                    double ay = (py > 0.0 && py <= 0.16) ? Math.abs(py) * 0.5 : Math.abs(py);
                    double az = Math.abs(pz);

                    if (ay <= ax && ay <= az && ay < bestMag) {
                        bestMag = ay;
                        bestX = 0.0;
                        bestY = py;
                        bestZ = 0.0;
                    } else if (ax <= az && ax < bestMag) {
                        bestMag = ax;
                        bestX = px;
                        bestY = 0.0;
                        bestZ = 0.0;
                    } else if (az < bestMag) {
                        bestMag = az;
                        bestX = 0.0;
                        bestY = 0.0;
                        bestZ = pz;
                    }
                }
            }
            outPush[0] = bestX;
            outPush[1] = bestY;
            outPush[2] = bestZ;
            return found;
        }
    }

    private static boolean isInsidePoseVolume(Entity entity, SubLevel ship, Pose3dc pose, AABB worldBox) {
        if (ship == null || pose == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return false;
        }
        LevelPlot plot = ship.getPlot();
        if (plot == null) {
            return false;
        }
        BoundingBox3ic plotBox = plot.getBoundingBox();
        if (plotBox == null || plotBox == BoundingBox3i.EMPTY || plotBox.volume() <= 0) {
            return false;
        }
        return testWorldBoxInRedCube(plotBox, pose, worldBox, SPACE_KEEP_MARGIN, SPACE_KEEP_MARGIN, SPACE_KEEP_MARGIN);
    }

    private static boolean resolveOverlapWithOtherShip(
            LevelAccelerator accel,
            CollisionContext ctx,
            Pose3dc primaryPose,
            SubLevel otherShip,
            Vector3d entityDims,
            Quaterniond primaryLocalOri,
            Vector3d primaryLocalCenter,
            double halfDiag,
            OrientedBoundingBox3d blockOBB,
            Vector3d boxCenter,
            Vector3d mtv,
            Vector3d maxMtv,
            LevelReusedVectors sink,
            int[] blockCounts
    ) {
        LevelPlot otherPlot = otherShip.getPlot();
        if (otherPlot == null) {
            return false;
        }
        BoundingBox3ic otherBox = otherPlot.getBoundingBox();
        if (otherBox == null || otherBox == BoundingBox3i.EMPTY || otherBox.volume() <= 0) {
            return false;
        }

        Pose3dc otherPose = otherShip.logicalPose();
        Vector3d worldPos = primaryPose.transformPosition(new Vector3d(primaryLocalCenter));
        Vector3d otherLocal = otherPose.transformPositionInverse(new Vector3d(worldPos));

        if (otherLocal.x + halfDiag < otherBox.minX() || otherLocal.x - halfDiag > otherBox.maxX() + 1.0
                || otherLocal.y + halfDiag < otherBox.minY() || otherLocal.y - halfDiag > otherBox.maxY() + 1.0
                || otherLocal.z + halfDiag < otherBox.minZ() || otherLocal.z - halfDiag > otherBox.maxZ() + 1.0) {
            return false;
        }

        Quaterniond worldOri = new Quaterniond(primaryPose.orientation()).mul(primaryLocalOri);
        Quaterniond otherLocalOri = otherPose.orientation().invert(new Quaterniond()).mul(worldOri);
        OrientedBoundingBox3d otherEntityOBB = new OrientedBoundingBox3d(otherLocal, entityDims, otherLocalOri, sink);
        BlockGetter otherAccessor = otherPlot.getEmbeddedLevelAccessor();

        boolean hit = false;
        Vector3d totalPushOtherLocal = new Vector3d();
        for (int iter = 0; iter < 4; iter++) {
            double lenSq = resolveMaxBlockOverlap(
                    accel, otherPlot, otherAccessor, ctx, otherBox, otherLocal, halfDiag,
                    otherEntityOBB, blockOBB, boxCenter, mtv, maxMtv, blockCounts
            );
            if (lenSq <= 1e-12) {
                break;
            }
            hit = true;
            otherLocal.add(maxMtv);
            totalPushOtherLocal.add(maxMtv);
            otherEntityOBB.setPosition(otherLocal);
        }

        if (hit) {
            Vector3d worldPush = otherPose.transformNormal(totalPushOtherLocal, new Vector3d());
            Vector3d primaryPush = primaryPose.transformNormalInverse(worldPush, new Vector3d());
            // ограничиваем выталкивание от перекрывающихся крутящихся плотов, чтобы верхняя конструкция не сбрасывала с палубы
            double pushLenSq = primaryPush.lengthSquared();
            double maxPush = 0.35;
            if (pushLenSq > maxPush * maxPush) {
                primaryPush.mul(maxPush / Math.sqrt(pushLenSq));
            }
            primaryLocalCenter.add(primaryPush);
        }
        return hit;
    }

    private static double resolveMaxBlockOverlap(
            LevelAccelerator accel,
            LevelPlot plot,
            @Nullable BlockGetter plotAccessor,
            CollisionContext ctx,
            @Nullable BoundingBox3ic plotBox,
            Vector3d localCenter,
            double halfDiag,
            OrientedBoundingBox3d entityOBB,
            OrientedBoundingBox3d blockOBB,
            Vector3d boxCenter,
            Vector3d mtv,
            Vector3d maxMtv,
            int[] outBlockCounts
    ) {
        int minX = Mth.floor(localCenter.x - halfDiag);
        int minY = Mth.floor(localCenter.y - halfDiag);
        int minZ = Mth.floor(localCenter.z - halfDiag);
        int maxX = Mth.floor(localCenter.x + halfDiag);
        int maxY = Mth.floor(localCenter.y + halfDiag);
        int maxZ = Mth.floor(localCenter.z + halfDiag);

        if (plotBox != null && plotBox != BoundingBox3i.EMPTY && plotBox.volume() > 0) {
            minX = Math.max(plotBox.minX(), minX);
            minY = Math.max(plotBox.minY(), minY);
            minZ = Math.max(plotBox.minZ(), minZ);
            maxX = Math.min(plotBox.maxX(), maxX);
            maxY = Math.min(plotBox.maxY(), maxY);
            maxZ = Math.min(plotBox.maxZ(), maxZ);
        }

        outBlockCounts[0] = 0;
        outBlockCounts[1] = 0;

        if (minX > maxX || minY > maxY || minZ > maxZ) {
            return 0.0;
        }

        double maxLenSq = 0.0;
        maxMtv.zero();
        BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

        int cachedChunkX = Integer.MIN_VALUE;
        int cachedChunkZ = Integer.MIN_VALUE;
        LevelChunk cachedPlotChunk = null;

        for (int bx = minX; bx <= maxX; bx++) {
            int cx = bx >> 4;
            for (int bz = minZ; bz <= maxZ; bz++) {
                int cz = bz >> 4;
                if (cx != cachedChunkX || cz != cachedChunkZ) {
                    cachedChunkX = cx;
                    cachedChunkZ = cz;
                    cachedPlotChunk = plot.getChunk(plot.toLocal(new ChunkPos(cx, cz)));
                }
                for (int by = minY; by <= maxY; by++) {
                    mPos.set(bx, by, bz);
                    BlockState plotState = cachedPlotChunk != null ? cachedPlotChunk.getBlockState(mPos) : null;
                    BlockState state;
                    if (plotState != null) {
                        state = plotState;
                        if (!plotState.isAir()) {
                            outBlockCounts[1]++;
                            outBlockCounts[0]++;
                        }
                    } else {
                        state = accel.getBlockState(mPos);
                        if (!state.isAir()) {
                            outBlockCounts[0]++;
                        }
                    }
                    if (state.isAir()) {
                        continue;
                    }
                    BlockGetter shapeGetter = cachedPlotChunk != null
                            ? (plotAccessor != null ? plotAccessor : cachedPlotChunk.getLevel())
                            : accel;
                    VoxelShape shape = state.getCollisionShape(shapeGetter, mPos, ctx);
                    if (shape.isEmpty() && shapeGetter != accel) {
                        shape = state.getCollisionShape(accel, mPos, ctx);
                    }
                    if (shape.isEmpty()) {
                        continue;
                    }
                    Iterator<BoundingBox3dc> it = ((FastVoxelShapeIterable) shape).sable$allBoxes();
                    while (it.hasNext()) {
                        BoundingBox3dc box = it.next();
                        box.center(boxCenter);
                        blockOBB.getPosition().set(bx + boxCenter.x, by + boxCenter.y, bz + boxCenter.z);
                        box.size(blockOBB.getDimensions());
                        OrientedBoundingBox3d.sat(entityOBB, blockOBB, mtv);
                        double lenSq = mtv.lengthSquared();
                        if (lenSq > maxLenSq
                                && mtv.x != Double.MAX_VALUE
                                && mtv.y != Double.MAX_VALUE
                                && mtv.z != Double.MAX_VALUE) {
                            maxLenSq = lenSq;
                            maxMtv.set(mtv);
                        }
                    }
                }
            }
        }
        return maxLenSq;
    }

    private static List<SubLevel> collectNearbyOtherShips(
            Entity entity,
            SubLevel selfShip,
            Pose3dc prevPose,
            Pose3dc currPose,
            Vec3 motion
    ) {
        SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
        if (container == null) {
            return Collections.emptyList();
        }
        Vector3d shipStep = new Vector3d(currPose.position()).sub(prevPose.position());
        AABB carriedBox = entity.getBoundingBox().move(shipStep.x, shipStep.y, shipStep.z);
        AABB expanded = carriedBox.minmax(carriedBox.move(motion)).inflate(0.5);

        List<SubLevel> result = null;
        for (SubLevel other : container.getAllSubLevels()) {
            if (other == null || other == selfShip || other.isRemoved()) {
                continue;
            }
            BoundingBox3dc bb = other.boundingBox();
            if (bb == null || bb.volume() <= 0) {
                continue;
            }
            double dispX = Math.abs(other.logicalPose().position().x() - other.lastPose().position().x()) + 0.5;
            double dispY = Math.abs(other.logicalPose().position().y() - other.lastPose().position().y()) + 0.5;
            double dispZ = Math.abs(other.logicalPose().position().z() - other.lastPose().position().z()) + 0.5;
            if (expanded.maxX >= bb.minX() - dispX && expanded.minX <= bb.maxX() + dispX
                    && expanded.maxY >= bb.minY() - dispY && expanded.minY <= bb.maxY() + dispY
                    && expanded.maxZ >= bb.minZ() - dispZ && expanded.minZ <= bb.maxZ() + dispZ) {
                if (result == null) {
                    result = new ArrayList<>(2);
                }
                result.add(other);
                if (result.size() >= MAX_NEARBY_OTHER_SHIPS) {
                    break;
                }
            }
        }
        return result != null ? result : Collections.emptyList();
    }

    public static void expandIntersectingSubLevels(
            Level level,
            BoundingBox3dc considerationBounds,
            ObjectSet<SubLevel> out
    ) {
        if (level == null || !SpaceUtil.isSpaceLevel(level) || considerationBounds == null || out == null) {
            return;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        for (SubLevel subLevel : container.getAllSubLevels()) {
            if (subLevel == null || subLevel.isRemoved() || out.contains(subLevel)) {
                continue;
            }
            BoundingBox3dc bb = subLevel.boundingBox();
            if (bb == null || bb.volume() <= 0) {
                continue;
            }
            double dispX = Math.abs(subLevel.logicalPose().position().x() - subLevel.lastPose().position().x());
            double dispY = Math.abs(subLevel.logicalPose().position().y() - subLevel.lastPose().position().y());
            double dispZ = Math.abs(subLevel.logicalPose().position().z() - subLevel.lastPose().position().z());
            double pad = 2.0;

            double minX = bb.minX() - dispX - pad;
            double minY = bb.minY() - dispY - pad;
            double minZ = bb.minZ() - dispZ - pad;
            double maxX = bb.maxX() + dispX + pad;
            double maxY = bb.maxY() + dispY + pad;
            double maxZ = bb.maxZ() + dispZ + pad;

            if (considerationBounds.maxX() >= minX && considerationBounds.minX() <= maxX
                    && considerationBounds.maxY() >= minY && considerationBounds.minY() <= maxY
                    && considerationBounds.maxZ() >= minZ && considerationBounds.minZ() <= maxZ) {
                out.add(subLevel);
            }
        }
    }

    public static int computeAdaptiveSubsteps(
            Entity entity,
            @Nullable ObjectSet<SubLevel> intersecting,
            Vec3 motion,
            int originalSubsteps
    ) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level()) || intersecting == null || intersecting.isEmpty()) {
            return originalSubsteps;
        }
        double maxShipDisp = 0.0;
        for (SubLevel subLevel : intersecting) {
            if (subLevel == null || subLevel.isRemoved()) {
                continue;
            }
            double linearDisp = Math.sqrt(subLevel.logicalPose().position().distanceSquared(subLevel.lastPose().position()));
            double angularDisp = 0.0;
            LevelPlot plot = subLevel.getPlot();
            if (plot != null && plot.getBoundingBox() != null && plot.getBoundingBox().volume() > 0) {
                Quaterniondc q0 = subLevel.lastPose().orientation();
                Quaterniondc q1 = subLevel.logicalPose().orientation();
                double dot = Math.min(1.0, Math.abs(q0.dot(q1)));
                double angle = 2.0 * Math.acos(dot);
                if (angle > 1e-4) {
                    BoundingBox3ic pb = plot.getBoundingBox();
                    double halfDiag = 0.5 * Math.sqrt(
                            (double) (pb.maxX() - pb.minX()) * (pb.maxX() - pb.minX())
                                    + (double) (pb.maxY() - pb.minY()) * (pb.maxY() - pb.minY())
                                    + (double) (pb.maxZ() - pb.minZ()) * (pb.maxZ() - pb.minZ())
                    );
                    angularDisp = angle * halfDiag;
                }
            }
            maxShipDisp = Math.max(maxShipDisp, linearDisp + angularDisp);
        }

        if (maxShipDisp <= 0.25 && motion.lengthSqr() <= 0.5) {
            return originalSubsteps;
        }
        double totalDisp = motion.length() + maxShipDisp;
        int needed = (int) Math.ceil(totalDisp / SUBSTEP_MAX_STEP);
        boolean unattachedFastFlight = (!(entity instanceof EntityMovementExtension ext)
                || ext.sable$getTrackingSubLevel() == null) && motion.lengthSqr() > 256.0;
        int cap = unattachedFastFlight ? MIN_ADAPTIVE_SUBSTEPS : MAX_ADAPTIVE_SUBSTEPS;
        return Mth.clamp(needed, Math.max(originalSubsteps, MIN_ADAPTIVE_SUBSTEPS), cap);
    }

    // режем перебор BlockPos.betweenClosed границами плотов, иначе в космосе на скорости Sable сканит миллионы пустых блоков
    @Nullable
    public static Iterable<BlockPos> clampSubLevelCollisionBlocks(
            @Nullable Entity entity,
            BlockPos min,
            BlockPos max
    ) {
        if (entity == null || entity.level() == null || !SpaceUtil.isSpaceLevel(entity.level()) || min == null || max == null) {
            return null;
        }
        long dx = (long) max.getX() - min.getX() + 1L;
        long dy = (long) max.getY() - min.getY() + 1L;
        long dz = (long) max.getZ() - min.getZ() + 1L;
        if (dx <= 0L || dy <= 0L || dz <= 0L || (dx <= 64L && dy <= 64L && dz <= 64L && dx * dy * dz <= 512L)) {
            return null;
        }
        SubLevelContainer container = SubLevelContainer.getContainer(entity.level());
        if (container == null) {
            return Collections.emptyList();
        }
        int uMinX = Integer.MAX_VALUE, uMinY = Integer.MAX_VALUE, uMinZ = Integer.MAX_VALUE;
        int uMaxX = Integer.MIN_VALUE, uMaxY = Integer.MIN_VALUE, uMaxZ = Integer.MIN_VALUE;
        boolean found = false;
        for (SubLevel ship : container.getAllSubLevels()) {
            if (ship == null || ship.isRemoved()) {
                continue;
            }
            LevelPlot plot = ship.getPlot();
            BoundingBox3ic pb = plot != null ? plot.getBoundingBox() : null;
            if (pb == null || pb == BoundingBox3i.EMPTY || pb.volume() <= 0) {
                continue;
            }
            int sMinX = pb.minX() - 1;
            int sMinY = pb.minY() - 1;
            int sMinZ = pb.minZ() - 1;
            int sMaxX = pb.maxX() + 1;
            int sMaxY = pb.maxY() + 1;
            int sMaxZ = pb.maxZ() + 1;
            if (max.getX() >= sMinX && min.getX() <= sMaxX
                    && max.getY() >= sMinY && min.getY() <= sMaxY
                    && max.getZ() >= sMinZ && min.getZ() <= sMaxZ) {
                uMinX = Math.min(uMinX, sMinX);
                uMinY = Math.min(uMinY, sMinY);
                uMinZ = Math.min(uMinZ, sMinZ);
                uMaxX = Math.max(uMaxX, sMaxX);
                uMaxY = Math.max(uMaxY, sMaxY);
                uMaxZ = Math.max(uMaxZ, sMaxZ);
                found = true;
            }
        }
        if (!found) {
            return Collections.emptyList();
        }
        int cMinX = Math.max(min.getX(), uMinX);
        int cMinY = Math.max(min.getY(), uMinY);
        int cMinZ = Math.max(min.getZ(), uMinZ);
        int cMaxX = Math.min(max.getX(), uMaxX);
        int cMaxY = Math.min(max.getY(), uMaxY);
        int cMaxZ = Math.min(max.getZ(), uMaxZ);
        if (cMinX > cMaxX || cMinY > cMaxY || cMinZ > cMaxZ) {
            return Collections.emptyList();
        }
        return BlockPos.betweenClosed(new BlockPos(cMinX, cMinY, cMinZ), new BlockPos(cMaxX, cMaxY, cMaxZ));
    }

    public static void expandSubstepContextBounds(
            Entity entity,
            BoundingBox3d rotatedContextBounds,
            Vec3 obbPos
    ) {
        if (entity == null || rotatedContextBounds == null || obbPos == null) {
            return;
        }
        AABB bb = entity.getBoundingBox();
        double hx = bb.getXsize() * 0.5 + 1.25;
        double hy = bb.getYsize() * 0.5 + 1.25;
        double hz = bb.getZsize() * 0.5 + 1.25;

        double minX = Math.min(rotatedContextBounds.minX, obbPos.x - hx);
        double minY = Math.min(rotatedContextBounds.minY, obbPos.y - hy);
        double minZ = Math.min(rotatedContextBounds.minZ, obbPos.z - hz);
        double maxX = Math.max(rotatedContextBounds.maxX, obbPos.x + hx);
        double maxY = Math.max(rotatedContextBounds.maxY, obbPos.y + hy);
        double maxZ = Math.max(rotatedContextBounds.maxZ, obbPos.z + hz);
        rotatedContextBounds.set(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static void reconcilePostCollide(Entity entity, SubLevelEntityCollision.CollisionInfo info) {
        if (entity instanceof ServerPlayer || info == null || !isEligible(entity)) {
            return;
        }
        SubLevel intentionallyDetached = DETACHED_THIS_MOVE.get(entity);
        if (intentionallyDetached != null) {
            // не даём preTracking вернуть корабль, от которого мы сами отцепились в prepareBeforeCollide
            if (info.preTrackingSubLevel == intentionallyDetached) {
                info.preTrackingSubLevel = null;
            }
            if (info.trackingSubLevel == intentionallyDetached) {
                info.trackingSubLevel = null;
            }
            return;
        }
        if (info.trackingSubLevel == null) {
            if (info.preTrackingSubLevel != null && shouldKeepTracking(entity, info.preTrackingSubLevel)) {
                info.trackingSubLevel = info.preTrackingSubLevel;
            } else {
                SubLevel boarding = findBoardingShip(entity);
                if (boarding != null) {
                    info.trackingSubLevel = boarding;
                }
            }
        }
    }

    // после Entity#move: для игрока на сервере возвращаем трекинг при сбросе, для остальных ждём конца переноса
    public static void reconcileAfterEntityMove(Entity entity) {
        if (entity instanceof ServerPlayer sp) {
            DETACHED_THIS_MOVE.remove(entity);
            if (SpaceUtil.isSpaceLevel(sp.level())) {
                reconcileServerPlayerAfterMove(sp);
            }
            return;
        }
        if (!isEligible(entity)) {
            DETACHED_THIS_MOVE.remove(entity);
            return;
        }
        if (entity instanceof LivingEntity && entity instanceof EntityMovementExtension ext) {
            SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
            if (info != null && (info.inheritedMotion != null || info.preTrackingSubLevel != null)) {
                if (info.inheritedMotion != null) {
                    PRE_TRAVEL_POS.put(entity, entity.position());
                }
                return;
            }
        }
        reconcileAfterMove(entity, isZeroGContext(entity) && !(entity instanceof Player p && p.getAbilities().flying));
    }

    private static void reconcileServerPlayerAfterMove(ServerPlayer sp) {
        if (!isEligible(sp) || !(sp instanceof EntityMovementExtension ext)) {
            return;
        }
        if (ext.sable$getTrackingSubLevel() != null) {
            return;
        }
        SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
        SubLevel pre = info != null ? info.preTrackingSubLevel : null;
        if (pre != null && !pre.isRemoved() && pre.getLevel() == sp.level() && shouldKeepTracking(sp, pre)) {
            ext.sable$setTrackingSubLevel(pre);
        }
    }

    public static void reconcileAfterMove(Entity entity) {
        reconcileAfterMove(entity, isZeroGContext(entity) && !(entity instanceof Player p && p.getAbilities().flying));
    }

    private static void reconcileAfterMove(Entity entity, boolean handoffZeroGMomentum) {
        SubLevel intentionallyDetached = DETACHED_THIS_MOVE.remove(entity);
        if (entity instanceof ServerPlayer sp) {
            reconcileServerPlayerAfterMove(sp);
            return;
        }
        if (!isEligible(entity)) {
            return;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return;
        }
        SubLevel tracking = ext.sable$getTrackingSubLevel();
        SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
        SubLevel preTracking = info != null ? info.preTrackingSubLevel : null;
        if (intentionallyDetached != null && preTracking == intentionallyDetached) {
            preTracking = null;
            if (info != null) {
                info.preTrackingSubLevel = null;
            }
        }

        Vec3 pendingCarry = (info != null && info.inheritedMotion != null)
                ? info.inheritedMotion
                : Vec3.ZERO;

        if (entity instanceof Vehicle && !(entity instanceof LivingEntity) && pendingCarry.lengthSqr() > 1e-12) {
            Vec3 safeCarry = resolveSafeWorldCarry(entity, pendingCarry, tracking != null ? tracking : info.trackingSubLevel);
            entity.setPos(entity.position().add(safeCarry));
            info.inheritedMotion = null;
            pendingCarry = Vec3.ZERO;
        }

        if (tracking == null && info != null && info.trackingSubLevel != null && info.trackingSubLevel != intentionallyDetached) {
            if (shouldKeepTracking(entity, info.trackingSubLevel)
                    || (pendingCarry.lengthSqr() > 1e-12 && shouldKeepTrackingOffset(entity, info.trackingSubLevel, pendingCarry))) {
                tracking = info.trackingSubLevel;
                LAST_DETACH_HANDOFF.remove(entity);
                ext.sable$setTrackingSubLevel(tracking);
            }
        }

        if (tracking != null) {
            boolean keepNow = shouldKeepTracking(entity, tracking)
                    || (pendingCarry.lengthSqr() > 1e-12 && shouldKeepTrackingOffset(entity, tracking, pendingCarry));
            if (!keepNow) {
                if (handoffZeroGMomentum) {
                    handoffExitMomentum(entity, tracking);
                }
                clearInfoTracking(info);
                LAST_CARRIED_WORLD.remove(entity);
                ext.sable$setTrackingSubLevel(null);
            }
            return;
        }

        if (preTracking != null && (shouldKeepTracking(entity, preTracking)
                || (pendingCarry.lengthSqr() > 1e-12 && shouldKeepTrackingOffset(entity, preTracking, pendingCarry)))) {
            LAST_DETACH_HANDOFF.remove(entity);
            ext.sable$setTrackingSubLevel(preTracking);
            return;
        }

        if (intentionallyDetached != null) {
            if (handoffZeroGMomentum) {
                handoffExitMomentum(entity, intentionallyDetached);
            }
            clearInfoTracking(info);
            LAST_CARRIED_WORLD.remove(entity);
            return;
        }

        SubLevel boarding = findBoardingShip(entity);
        if (boarding != null) {
            LAST_DETACH_HANDOFF.remove(entity);
            ext.sable$setTrackingSubLevel(boarding);
        } else if (preTracking != null) {
            if (handoffZeroGMomentum) {
                handoffExitMomentum(entity, preTracking);
            }
            clearInfoTracking(info);
            LAST_CARRIED_WORLD.remove(entity);
        }
    }

    private static void clearInfoTracking(@Nullable SubLevelEntityCollision.CollisionInfo info) {
        if (info != null) {
            info.preTrackingSubLevel = null;
            info.trackingSubLevel = null;
            info.inheritedMotion = null;
        }
    }

    // после LivingEntity#travel и sable$beforeAnimation проверяем удержание уже с применённым переносом
    public static void reconcilePostTravel(LivingEntity entity) {
        if (entity instanceof ServerPlayer || !isEligible(entity)) {
            DETACHED_THIS_MOVE.remove(entity);
            return;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return;
        }
        SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
        Vec3 preTravelPos = PRE_TRAVEL_POS.remove(entity);
        if (info != null) {
            if (info.inheritedMotion != null && info.inheritedMotion.lengthSqr() > 1e-12 && !entity.isSpectator()) {
                Vec3 carry = info.inheritedMotion;
                // если sable$beforeAnimation не сдвинул сущность (1g или перехват travel), переносим сами
                boolean alreadyCarried = preTravelPos != null && entity.position().distanceToSqr(preTravelPos) > 1e-10;
                if (!alreadyCarried) {
                    Vec3 worldSafeCarry = resolveSafeWorldCarry(entity, carry, ext.sable$getTrackingSubLevel());
                    entity.setPos(entity.position().add(worldSafeCarry));
                    if (entity instanceof LivingEntityMovementExtension livingExt) {
                        livingExt.sable$getInheritedVelocity().set(carry.x, carry.y, carry.z);
                    }
                }
            }
            info.inheritedMotion = null;
        }
        reconcileAfterMove(entity, false);
        SubLevel tracking = ext.sable$getTrackingSubLevel();
        if (tracking != null) {
            LAST_CARRIED_WORLD.put(entity, new CarriedWorldEntry(
                    tracking, entity.position(), entity.level().getGameTime()));
        } else {
            LAST_CARRIED_WORLD.remove(entity);
        }
    }

    // при переносе кораблём не срываем игрока из-за случайного касания мировых блоков по пути
    @Nullable
    public static Vec3 tryFilterShipCarryWorldCollide(Entity entity, Vec3 vec) {
        if (entity == null || vec == null || vec.lengthSqr() <= 1e-12 || !SpaceUtil.isSpaceLevel(entity.level())) {
            return null;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return null;
        }
        SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
        if (info == null || info.inheritedMotion != vec) {
            return null;
        }
        SubLevel ship = ext.sable$getTrackingSubLevel();
        if (ship == null || ship.isRemoved() || ship.getLevel() != entity.level()) {
            return null;
        }
        return filterCarryAgainstWorld(entity, vec, ship);
    }

    private static Vec3 resolveSafeWorldCarry(Entity entity, Vec3 carry, @Nullable SubLevel ship) {
        if (ship != null && !ship.isRemoved() && ship.getLevel() == entity.level()) {
            Vec3 filtered = filterCarryAgainstWorld(entity, carry, ship);
            if (filtered != null) {
                return filtered;
            }
        }
        return (entity instanceof EntityExtension extEnt) ? extEnt.sable$vanillaCollide(carry) : carry;
    }

    @Nullable
    private static Vec3 filterCarryAgainstWorld(Entity entity, Vec3 carry, SubLevel ship) {
        if (entity == null || !SpaceUtil.isSpaceLevel(entity.level())) {
            return null;
        }
        Level level = entity.level();
        AABB destBox = entity.getBoundingBox().move(carry);
        if (PlotGridConstants.intersectsPlotZone(destBox.minX, destBox.minZ, destBox.maxX, destBox.maxZ)
                || level.noCollision(entity, destBox)) {
            return carry;
        }
        return null;
    }

    // Ad Astra отменяет LivingEntity#travel в невесомости, поэтому Sable пропускает inheritedMotion — дожимаем перенос здесь
    public static void finishZeroGTravel(LivingEntity entity) {
        PRE_TRAVEL_POS.remove(entity);
        if (entity instanceof ServerPlayer || !isEligible(entity)) {
            DETACHED_THIS_MOVE.remove(entity);
            return;
        }
        if (!(entity instanceof EntityMovementExtension ext)) {
            return;
        }
        SubLevelEntityCollision.CollisionInfo info = ext.sable$getCollisionInfo();
        if (info != null && info.inheritedMotion != null && !entity.isSpectator()) {
            Vec3 carry = info.inheritedMotion;
            if (carry.lengthSqr() > 1e-12) {
                Vec3 worldSafeCarry = resolveSafeWorldCarry(entity, carry, ext.sable$getTrackingSubLevel());
                entity.setPos(entity.position().add(worldSafeCarry));
                if (entity instanceof LivingEntityMovementExtension livingExt) {
                    livingExt.sable$getInheritedVelocity().set(carry.x, carry.y, carry.z);
                }
            }
            info.inheritedMotion = null;
        } else if ((info == null || info.inheritedMotion == null)
                && entity instanceof LivingEntityMovementExtension livingExt) {
            Vector3d inheritedVel = livingExt.sable$getInheritedVelocity();
            if (inheritedVel.lengthSquared() <= 1e-7) {
                inheritedVel.zero();
            } else {
                inheritedVel.mul(0.99);
                if (Math.abs(inheritedVel.y) < 0.01) {
                    inheritedVel.y = 0.0;
                }
            }
        }
        boolean handoffZeroG = isZeroGContext(entity) && !(entity instanceof Player p && p.getAbilities().flying);
        reconcileAfterMove(entity, handoffZeroG);
        if (ext.sable$getTrackingSubLevel() != null) {
            LAST_CARRIED_WORLD.put(entity, new CarriedWorldEntry(
                    ext.sable$getTrackingSubLevel(),
                    entity.position(),
                    entity.level().getGameTime()
            ));
        } else {
            LAST_CARRIED_WORLD.remove(entity);
        }
    }

    private static void handoffExitMomentum(Entity entity, SubLevel departed) {
        if (!isZeroGContext(entity) || (entity instanceof Player p && p.getAbilities().flying)
                || departed == null || departed.isRemoved()) {
            return;
        }
        long now = entity.level().getGameTime();
        DetachHandoffEntry prevHandoff = LAST_DETACH_HANDOFF.get(entity);
        if (prevHandoff != null && prevHandoff.ship() == departed && now - prevHandoff.tick() <= 2L) {
            return;
        }
        LAST_DETACH_HANDOFF.put(entity, new DetachHandoffEntry(departed, now));

        Vec3 center = entity.getBoundingBox().getCenter();
        Vector3d local = departed.logicalPose().transformPositionInverse(new Vector3d(center.x, center.y, center.z));
        Vector3d prevWorld = departed.lastPose().transformPosition(new Vector3d(local));
        Vector3d currWorld = departed.logicalPose().transformPosition(new Vector3d(local));
        Vector3d shipStep = currWorld.sub(prevWorld);
        if (SpaceUtil.isSpaceLevel(entity.level())) {
            double[] soiDrift = OrbitalMechanics.computeSoiDrift(entity.position());
            shipStep.sub(soiDrift[0], 0.0, soiDrift[1]);
        }

        Vector3d residualInherited = new Vector3d();
        if (entity instanceof LivingEntityMovementExtension livingExt) {
            residualInherited.set(livingExt.sable$getInheritedVelocity());
            livingExt.sable$getInheritedVelocity().zero();
        }

        // гасим разовые скачки почти стоящего плота, чтобы при сходе не подкидывало
        double linSpeedPerTick = (departed instanceof ServerSubLevel ssl && ssl.latestLinearVelocity != null)
                ? ssl.latestLinearVelocity.length() / 20.0
                : shipStep.length();
        double shipStepLen = shipStep.length();
        if (departed instanceof ServerSubLevel) {
            if (linSpeedPerTick < 0.08) {
                return;
            }
            double maxTrustedStep = linSpeedPerTick * 1.5 + 0.1;
            if (shipStepLen > maxTrustedStep) {
                shipStep.mul(maxTrustedStep / shipStepLen);
                shipStepLen = maxTrustedStep;
            }
        } else if (shipStepLen < 0.08) {
            return;
        }

        if (shipStepLen > 0.08 && shipStepLen < 100_000.0) {
            Vec3 currentDelta = entity.getDeltaMovement();
            double stepSq = shipStep.lengthSquared();
            double proj = (currentDelta.x * shipStep.x + currentDelta.y * shipStep.y + currentDelta.z * shipStep.z)
                    / stepSq;
            if (proj < 0.75) {
                double addScale = 1.0 - Math.max(0.0, proj);
                entity.setDeltaMovement(
                        currentDelta.x + shipStep.x * addScale,
                        currentDelta.y + shipStep.y * addScale,
                        currentDelta.z + shipStep.z * addScale
                );
            }
        } else if (residualInherited.lengthSquared() > 0.08 * 0.08 && linSpeedPerTick >= 0.08) {
            Vec3 currentDelta = entity.getDeltaMovement();
            entity.setDeltaMovement(
                    currentDelta.x + residualInherited.x,
                    currentDelta.y + residualInherited.y,
                    currentDelta.z + residualInherited.z
            );
        }
    }
}
