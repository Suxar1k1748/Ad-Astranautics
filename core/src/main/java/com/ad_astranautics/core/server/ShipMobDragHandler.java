package com.ad_astranautics.core.server;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.ad_astranautics.core.space.DormantShips;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;

@EventBusSubscriber(modid = "ad_astranautics")
public final class ShipMobDragHandler {

    private static final Map<UUID, Quaterniond> LAST_SERVER_ORIENTATIONS = new ConcurrentHashMap<>();
    private static final Quaterniond SCRATCH_DELTA_Q = new Quaterniond();
    private static final Quaterniond SCRATCH_INV_Q = new Quaterniond();
    private static final Vector3d SCRATCH_DIR = new Vector3d();

    private ShipMobDragHandler() {}

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container == null) return;
        var allSubLevels = container.getAllSubLevels();
        if (allSubLevels.isEmpty()) return;

        for (ServerSubLevel subLevel : allSubLevels) {
            if (subLevel == null || subLevel.isRemoved()) {
                if (subLevel != null) LAST_SERVER_ORIENTATIONS.remove(subLevel.getUniqueId());
                continue;
            }
            if (DormantShips.isDormant(subLevel)) {
                continue;
            }

            UUID shipId = subLevel.getUniqueId();
            Quaterniondc currentOrientation = subLevel.logicalPose().orientation();
            Quaterniond lastOrientation = LAST_SERVER_ORIENTATIONS.get(shipId);

            if (lastOrientation == null) {
                LAST_SERVER_ORIENTATIONS.put(shipId, new Quaterniond(currentOrientation));
                continue;
            }

            // пропускаем поиск мобов при повороте меньше 0.025 градуса за тик
            if (Math.abs(currentOrientation.dot(lastOrientation)) > 0.9999999) {
                continue;
            }

            SCRATCH_INV_Q.set(lastOrientation).invert();
            SCRATCH_DELTA_Q.set(currentOrientation).mul(SCRATCH_INV_Q);
            SCRATCH_DIR.set(0.0, 0.0, 1.0);
            SCRATCH_DELTA_Q.transform(SCRATCH_DIR);
            double deltaYaw = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-SCRATCH_DIR.x, SCRATCH_DIR.z)));

            if (Double.isFinite(deltaYaw) && Math.abs(deltaYaw) > 0.01 && Math.abs(deltaYaw) < 90.0) {
                BoundingBox3dc bb = subLevel.boundingBox();
                if (bb == null) {
                    lastOrientation.set(currentOrientation);
                    continue;
                }
                AABB box = new AABB(
                        bb.minX() - 2.0, bb.minY() - 2.0, bb.minZ() - 2.0,
                        bb.maxX() + 2.0, bb.maxY() + 2.0, bb.maxZ() + 2.0
                );

                for (Entity entity : level.getEntities((Entity) null, box, e -> !(e instanceof Player) && e instanceof LivingEntity && e.getVehicle() == null)) {
                    if (Sable.HELPER.getTrackingSubLevel(entity) == subLevel || Sable.HELPER.getContaining(entity) == subLevel) {
                        float newYaw = entity.getYRot() + (float) deltaYaw;
                        entity.setYRot(newYaw);
                        entity.setYHeadRot(entity.getYHeadRot() + (float) deltaYaw);
                        if (entity instanceof LivingEntity le) {
                            le.setYBodyRot(le.yBodyRot + (float) deltaYaw);
                        }
                    }
                }
            }

            lastOrientation.set(currentOrientation);
        }
    }

    public static void forgetShip(UUID shipId) {
        if (shipId != null) {
            LAST_SERVER_ORIENTATIONS.remove(shipId);
        }
    }

    public static void cleanUp() {
        LAST_SERVER_ORIENTATIONS.clear();
    }
}
