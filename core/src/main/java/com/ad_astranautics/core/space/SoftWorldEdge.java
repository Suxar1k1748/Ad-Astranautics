package com.ad_astranautics.core.space;

import com.ad_astranautics.core.physics.SpacePhysicsManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardManager;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;

// упругий буфер от +-SOFT_EDGE_START до +SOFT_EDGE_DEPTH, не пускает в зону плотов Sable и не трогает WorldBorder
// сущности и локальный игрок тормозятся в Entity.move, а корабли правятся на серверном тике
public final class SoftWorldEdge {

    private SoftWorldEdge() {
    }

    private static final double BRAKE_MIN = 20.0;
    private static final double STOP_WITHIN = 0.5;
    private static final double RETURN_GAIN = 0.002;
    private static final double RETURN_MIN = 5.0;
    private static final double RETURN_MAX = 100.0;
    private static final double RETURN_ACCEL = 10.0;
    private static final double SERVER_PLAYER_SLACK = 1_000.0;

    private static final double DT = 0.05;

    public static void tick(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (ShipyardManager.isShipyardLevel(level))
                continue;
            tickShips(level);
            for (ServerPlayer player : level.players())
                holdPlayer(player);
        }
    }

    private static void tickShips(ServerLevel level) {
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container == null)
            return;
        for (ServerSubLevel ssl : container.getAllSubLevels()) {
            if (ssl == null || ssl.isRemoved())
                continue;
            Vector3dc pos = ssl.logicalPose().position();
            if (!isInCushion(pos.x(), pos.y(), pos.z()))
                continue;

            Vector3d v = SpacePhysicsManager.getInstance().getLinearVelocity(ssl);
            double[] x = axis(pos.x(), v.x);
            double[] y = axis(pos.y(), v.y);
            double[] z = axis(pos.z(), v.z);
            if (x[0] != pos.x() || y[0] != pos.y() || z[0] != pos.z()) {
                SpacePhysicsManager.getInstance().teleportShip(ssl, new Vector3d(x[0], y[0], z[0]),
                        ssl.logicalPose().orientation());
            }
            if (x[1] != v.x || y[1] != v.y || z[1] != v.z) {
                SpacePhysicsManager.getInstance().setVelocities(ssl, new Vector3d(x[1], y[1], z[1]), null);
            }
        }
    }

    private static void holdPlayer(ServerPlayer player) {
        double limit = SpaceUtil.SOFT_EDGE_START + SpaceUtil.SOFT_EDGE_DEPTH + SERVER_PLAYER_SLACK;
        if (Math.abs(player.getX()) <= limit && Math.abs(player.getY()) <= limit && Math.abs(player.getZ()) <= limit)
            return;
        if (Sable.HELPER.getTrackingSubLevel(player) != null)
            return;
        double far = SpaceUtil.SOFT_EDGE_START + SpaceUtil.SOFT_EDGE_DEPTH;
        if (player.isPassenger()) {
            Entity root = player.getRootVehicle();
            if (root instanceof ShipSeatExtension
                    || (root != null && Sable.HELPER.getTrackingSubLevel(root) != null)) {
                return;
            }
            if (root != null && root != player) {
                root.setPos(clamp(root.getX(), far), clamp(root.getY(), far), clamp(root.getZ(), far));
                root.setDeltaMovement(Vec3.ZERO);
                return;
            }
        }
        player.connection.teleport(clamp(player.getX(), far), clamp(player.getY(), far), clamp(player.getZ(), far),
                player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
    }

    public static Vec3 filterMove(Entity entity, Vec3 move) {
        Level level = entity.level();
        if (level == null || !simulatedHere(entity, level))
            return move;
        double nx = entity.getX() + move.x, ny = entity.getY() + move.y, nz = entity.getZ() + move.z;
        if (!isInCushion(entity.getX(), entity.getY(), entity.getZ()) && !isInCushion(nx, ny, nz))
            return move;
        if (entity.isPassenger() || Sable.HELPER.getTrackingSubLevel(entity) != null)
            return move;
        if (ShipyardManager.isShipyardLevel(level))
            return move;
        if (ShipyardManager.isShipyardPlotOrCoordinates(entity.blockPosition())
                || Sable.HELPER.getContaining(entity) != null) {
            return move;
        }

        // если залетает в буфер за один шаг изнутри, проверяем уже конечную точку шага
        double evalX = Math.abs(entity.getX()) > SpaceUtil.SOFT_EDGE_START ? entity.getX() : nx;
        double evalY = Math.abs(entity.getY()) > SpaceUtil.SOFT_EDGE_START ? entity.getY() : ny;
        double evalZ = Math.abs(entity.getZ()) > SpaceUtil.SOFT_EDGE_START ? entity.getZ() : nz;
        double[] x = axis(evalX, move.x / DT);
        double[] y = axis(evalY, move.y / DT);
        double[] z = axis(evalZ, move.z / DT);
        Vec3 filtered = new Vec3(clampStep(entity.getX(), x), clampStep(entity.getY(), y), clampStep(entity.getZ(), z));
        entity.setDeltaMovement(x[1] * DT, y[1] * DT, z[1] * DT);
        return filtered;
    }

    private static double clampStep(double from, double[] axisResult) {
        double far = SpaceUtil.SOFT_EDGE_START + SpaceUtil.SOFT_EDGE_DEPTH;
        double to = clamp(from + axisResult[1] * DT, far);
        return clamp(to - from, 64.0);
    }

    private static boolean simulatedHere(Entity entity, Level level) {
        if (level.isClientSide)
            return entity instanceof Player p && p.isLocalPlayer();
        return !(entity instanceof ServerPlayer);
    }

    private static boolean isInCushion(double x, double y, double z) {
        double s = SpaceUtil.SOFT_EDGE_START;
        return Math.abs(x) > s || Math.abs(y) > s || Math.abs(z) > s;
    }

    private static double clamp(double v, double limit) {
        return Math.max(-limit, Math.min(limit, v));
    }

    public static double[] axis(double p, double v) {
        double depth = Math.abs(p) - SpaceUtil.SOFT_EDGE_START;
        if (depth <= 0.0)
            return new double[] { p, v };

        double sign = Math.signum(p);
        double out = v * sign; // плюс значит движение наружу от центра
        double returnSpeed = -Math.min(RETURN_MAX, Math.max(RETURN_MIN, depth * RETURN_GAIN));

        double newOut = out;
        if (out > 0.0) {
            double remaining = Math.max(1.0, (SpaceUtil.SOFT_EDGE_DEPTH - depth) * STOP_WITHIN);
            double brake = Math.max(BRAKE_MIN, out * out / (2.0 * remaining));
            newOut = Math.max(returnSpeed, out - brake * DT);
        } else if (out > returnSpeed) {
            newOut = Math.max(returnSpeed, out - RETURN_ACCEL * DT);
        }

        double newP = p;
        if (depth >= SpaceUtil.SOFT_EDGE_DEPTH) {
            newP = sign * (SpaceUtil.SOFT_EDGE_START + SpaceUtil.SOFT_EDGE_DEPTH);
            newOut = Math.min(newOut, returnSpeed);
        }
        return new double[] { newP, newOut * sign };
    }
}
