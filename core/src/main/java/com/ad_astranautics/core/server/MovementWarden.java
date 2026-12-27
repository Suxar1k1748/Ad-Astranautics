package com.ad_astranautics.core.server;

import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import dev.ryanhcode.sable.companion.math.Pose3d;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;

// серверный античит для кораблей и космоса: на борту приходят локальные координаты плота, поэтому ванильная проверка заменена
@EventBusSubscriber(modid = "ad_astranautics")
public final class MovementWarden {

    private MovementWarden() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("AdAstranautics/Warden");

    public static final double ABOARD_STEP = 10.0;
    public static final double FREE_STEP = 10.0;
    public static final double BOARD_REACH = 8.0;
    public static final int LAG_MARGIN_TICKS = 6;
    public static final double CLAIM_MARGIN = 12.0;
    private static final double IMPOSSIBLE = 4.0;
    private static final double DOUBTFUL = 2.5;
    private static final double REFUSE_AT = 4.0;
    private static final double FADE_PER_TICK = 0.04;

    public static final class Record {
        double doubt;
        long fadeTick;
        double momentum;
        long warnedTick = -1000L;
    }

    public record Verdict(double doubt, @Nullable String reason) {
        static final Verdict FINE = new Verdict(0.0, null);

        public boolean fine() {
            return this.doubt <= 0.0;
        }

        public boolean impossible() {
            return this.doubt >= IMPOSSIBLE;
        }
    }

    private static final Map<UUID, Record> RECORDS = new ConcurrentHashMap<>();

    public static void resetForDimensionChange(ServerPlayer player) {
        if (player != null) {
            RECORDS.remove(player.getUUID());
        }
    }

    public static boolean allows(ServerPlayer player, double x, double y, double z) {
        if (!Config.isMovementGuardEnabled()) return true;
        if (player.isPassenger() || player.isSpectator() || player.isSleeping() || player.isChangingDimension()
                || player.isDeadOrDying()) {
            return true;
        }
        Record record = RECORDS.computeIfAbsent(player.getUUID(), id -> new Record());
        long tick = player.server.getTickCount();
        record.doubt = Math.max(0.0, record.doubt - (tick - record.fadeTick) * FADE_PER_TICK);
        record.fadeTick = tick;

        SubLevel aboard = Sable.HELPER.getTrackingSubLevel(player);
        if (aboard != null && (aboard.isRemoved() || aboard.getLevel() != player.level())) aboard = null;
        Verdict verdict = judge(player, aboard, player.position(), x, y, z, player.connection.latency() / 50, record);
        if (verdict.fine()) return true;

        record.doubt = Math.min(record.doubt + verdict.doubt(), REFUSE_AT * 2.0);
        boolean refused = record.doubt >= REFUSE_AT;
        if (tick - record.warnedTick >= 20) {
            record.warnedTick = tick;
            LOGGER.warn("[Warden] {} {} ({})", player.getScoreboardName(), verdict.reason(),
                    refused ? "refused, player put back" : "let through once");
        }
        return !refused;
    }

    public static Verdict judge(Entity subject, @Nullable SubLevel aboard, Vec3 position, double x, double y, double z,
                                int lagTicks, Record record) {
        Level level = subject.level();
        SubLevel claimed = Sable.HELPER.getContaining(level, x, z);

        if (claimed == null) {
            SubLevelContainer container = SubLevelContainer.getContainer(level);
            // точка в пустом плоте без корабля, сам Sable такие игнорит
            if (container != null && container.inBounds(BlockPos.containing(x, y, z))) return Verdict.FINE;
            double moved = new Vec3(x, y, z).distanceTo(position);
            if (aboard != null) {
                double carried = carriedPerTick(aboard, position);
                double reach = BOARD_REACH + carried * (lagTicks + LAG_MARGIN_TICKS);
                if (moved > reach) {
                    return new Verdict(IMPOSSIBLE, String.format(Locale.ROOT,
                            "left its ship for a place %.0f blocks away (%.0f allowed)", moved, reach));
                }
                record.momentum = Math.max(record.momentum, carried);
            } else if (SpaceUtil.isSpaceLevel(level)) {
                double allowed = FREE_STEP + record.momentum * Math.max(2.5, lagTicks + LAG_MARGIN_TICKS);
                if (moved > allowed) {
                    return new Verdict(IMPOSSIBLE, String.format(Locale.ROOT,
                            "moved %.0f blocks in one step in open space (%.0f allowed)", moved, allowed));
                }
                // инерция от корабля держится только пока игрок реально летит быстро
                record.momentum = Math.min(record.momentum, Math.max(moved + 1.0, record.momentum * 0.995));
            }
            return Verdict.FINE;
        }

        if (claimed.isRemoved() || claimed.getLevel() != level) {
            return new Verdict(IMPOSSIBLE, "named a place aboard a ship that is not in its dimension");
        }
        LevelPlot plot = claimed.getPlot();
        Vec3 local = new Vec3(x, y, z);
        if (plot == null || plot.getBoundingBox() == null || plot.getBoundingBox().volume() <= 0
                || !plot.getBoundingBox().toAABB().inflate(CLAIM_MARGIN).contains(local)) {
            if (plot != null && plot.getBoundingBox() != null) {
                var pb = plot.getBoundingBox();
                LOGGER.warn("[WardenDiag] outOfPlot local=({},{},{}) plotBox=[{}..{},{}..{},{}..{}] aboard={} playerPos={}",
                        String.format(Locale.ROOT, "%.2f", x), String.format(Locale.ROOT, "%.2f", y), String.format(Locale.ROOT, "%.2f", z),
                        pb.minX(), pb.maxX(), pb.minY(), pb.maxY(), pb.minZ(), pb.maxZ(),
                        aboard != null ? aboard.getUniqueId() : "null", position);
            }
            return new Verdict(IMPOSSIBLE, "named a place in a ship's plot that is not at the ship");
        }
        Pose3dc pose = claimed.logicalPose();

        if (claimed != aboard) {
            Vec3 to = pose.transformPosition(local);
            double reach = BOARD_REACH + record.momentum
                    + carriedPerTick(claimed, to) * (lagTicks + LAG_MARGIN_TICKS)
                    + (aboard == null ? 0.0 : carriedPerTick(aboard, position) * (lagTicks + LAG_MARGIN_TICKS));
            double away = to.distanceTo(position);
            if (away > reach) {
                return new Verdict(IMPOSSIBLE, String.format(Locale.ROOT,
                        "boarded a ship %.0f blocks away (%.0f allowed)", away, reach));
            }
            record.momentum = 0.0;
            return Verdict.FINE;
        }

        Vec3 from = pose.transformPositionInverse(position);
        double moved = local.distanceTo(from);
        if (moved > ABOARD_STEP) {
            LOGGER.warn("[WardenDiag] aboard step={} fromLocal=({},{},{}) toLocal=({},{},{}) shipPose={} lastPose={}",
                    String.format(Locale.ROOT, "%.2f", moved),
                    String.format(Locale.ROOT, "%.2f", from.x), String.format(Locale.ROOT, "%.2f", from.y), String.format(Locale.ROOT, "%.2f", from.z),
                    String.format(Locale.ROOT, "%.2f", local.x), String.format(Locale.ROOT, "%.2f", local.y), String.format(Locale.ROOT, "%.2f", local.z),
                    pose.position(), claimed.lastPose().position());
            return new Verdict(IMPOSSIBLE, String.format(Locale.ROOT,
                    "moved %.1f blocks aboard its ship in one step (%.0f allowed)", moved, ABOARD_STEP));
        }
        record.momentum = 0.0;
        if (moved > 1.0E-3) {
            // луч между точками глаз пересекает блок только при проходе сквозь стену, не задевая проемы
            Vec3 eye = pose.transformNormalInverse(new Vec3(0.0, subject.getEyeHeight(), 0.0));
            if (lineCrossesBlocks(claimed, subject, from.add(eye), local.add(eye))) {
                LOGGER.warn("[WardenDiag] lineCrossedBlocks fromLocal=({},{},{}) toLocal=({},{},{}) eyeOffset=({},{},{})",
                        String.format(Locale.ROOT, "%.2f", from.x), String.format(Locale.ROOT, "%.2f", from.y), String.format(Locale.ROOT, "%.2f", from.z),
                        String.format(Locale.ROOT, "%.2f", local.x), String.format(Locale.ROOT, "%.2f", local.y), String.format(Locale.ROOT, "%.2f", local.z),
                        String.format(Locale.ROOT, "%.2f", eye.x), String.format(Locale.ROOT, "%.2f", eye.y), String.format(Locale.ROOT, "%.2f", eye.z));
                return new Verdict(DOUBTFUL, "moved through blocks of its ship");
            }
        }
        return Verdict.FINE;
    }

    private static double carriedPerTick(SubLevel ship, Vec3 point) {
        Pose3d before = new Pose3d(ship.lastPose());
        if (before.rotationPoint().lengthSquared() <= 0.0) before.rotationPoint().set(ship.logicalPose().rotationPoint());
        Vec3 was = before
                .transformPosition(ship.logicalPose().transformPositionInverse(point));
        return was.distanceTo(point);
    }

    // блоки внутри которых отрезок начинается не учитываем, чтобы пускать в двери
    static boolean lineCrossesBlocks(SubLevel ship, Entity entity, Vec3 from, Vec3 to) {
        LevelPlot plot = ship.getPlot();
        if (plot == null || from.distanceToSqr(to) < 1.0E-8) return false;
        Boolean crossed = BlockGetter.traverseBlocks(from, to, plot, (p, pos) -> {
            LevelChunk chunk =
                    p.getChunk(p.toLocal(new ChunkPos(pos)));
            if (chunk == null || chunk.isOutsideBuildHeight(pos)) return null;
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir()) return null;
            BlockGetter blockGetter = chunk.getLevel() != null ? chunk.getLevel() : entity.level();
            VoxelShape shape = state.getCollisionShape(blockGetter, pos);
            if (shape.isEmpty()) return null;
            List<AABB> boxes = shape.toAabbs();
            Vec3 start = from.subtract(pos.getX(), pos.getY(), pos.getZ());
            for (AABB bb : boxes) {
                if (bb.inflate(1.0E-6).contains(start)) return null;
            }
            return AABB.clip(boxes, from, to, pos) != null ? Boolean.TRUE : null;
        }, p -> Boolean.FALSE);
        return Boolean.TRUE.equals(crossed);
    }

    @Nullable
    public static AABB claimRegion(@Nullable SubLevel ship) {
        if (ship == null || ship.getPlot() == null || ship.getPlot().getBoundingBox() == null) {
            return null;
        }
        return ship.getPlot().getBoundingBox().toAABB().inflate(CLAIM_MARGIN);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        RECORDS.remove(event.getEntity().getUUID());
        com.ad_astranautics.core.util.ShipPoseUtil.clearServerPlayerLocalFrame(event.getEntity());
    }

    public static void cleanUp() {
        RECORDS.clear();
    }
}
