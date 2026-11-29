package com.ad_astranautics.content.client.light;

import com.ad_astranautics.content.ModBlocks.SteelEngineBlock;
import com.ad_astranautics.content.block.entity.SteelEngineBlockEntity;
import com.ad_astranautics.content.client.ClientEvents;
import com.ad_astranautics.core.client.light.PlotDynamicLightManager;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;

public final class FlameDynamicLightManager {

    private FlameDynamicLightManager() {}

    public static void register() {
        PlotDynamicLightManager.registerProvider(FlameDynamicLightManager::collectLights);
    }

    public static void collectLights(ClientLevel level, PlotDynamicLightManager.LightSink sink) {
        if (level == null || ClientEvents.CLIENT_ACTIVE_ENGINES.isEmpty()) {
            return;
        }

        synchronized (ClientEvents.CLIENT_ACTIVE_ENGINES) {
            for (SteelEngineBlockEntity engine : ClientEvents.CLIENT_ACTIVE_ENGINES) {
                if (engine.isRemoved() || engine.getLevel() == null) continue;

                int power = 0;
                if (engine.getBlockState().hasProperty(SteelEngineBlock.POWER)) {
                    power = engine.getBlockState().getValue(SteelEngineBlock.POWER);
                }
                if (power <= 0 || engine.activeFlameLength <= 0.25f) continue;

                Direction facing = engine.getBlockState().getValue(SteelEngineBlock.FACING);
                Direction exhaustDir = facing.getOpposite();

                Vec3 worldNozzle;
                Vector3d worldExhaust;

                ClientSubLevel csl = Sable.HELPER.getContainingClient(engine.getBlockPos());
                Pose3dc renderPose = (csl != null && csl.getLevel() == level) ? csl.renderPose() : null;
                if (renderPose != null) {
                    Vector3d localNozzle = new Vector3d(
                            engine.getBlockPos().getX() + 0.5 + exhaustDir.getStepX() * 0.52,
                            engine.getBlockPos().getY() + 0.484 + exhaustDir.getStepY() * 0.52,
                            engine.getBlockPos().getZ() + 0.5 + exhaustDir.getStepZ() * 0.52
                    );
                    Vector3d worldN = renderPose.transformPosition(localNozzle, new Vector3d());
                    worldNozzle = new Vec3(worldN.x, worldN.y, worldN.z);

                    Vector3d localEx = new Vector3d(exhaustDir.getStepX(), exhaustDir.getStepY(), exhaustDir.getStepZ());
                    Quaterniondc ori = renderPose.orientation();
                    worldExhaust = ori.transform(localEx, new Vector3d()).normalize();
                } else if (engine.getLevel() == level) {
                    worldNozzle = new Vec3(
                            engine.getBlockPos().getX() + 0.5 + exhaustDir.getStepX() * 0.52,
                            engine.getBlockPos().getY() + 0.484 + exhaustDir.getStepY() * 0.52,
                            engine.getBlockPos().getZ() + 0.5 + exhaustDir.getStepZ() * 0.52
                    );
                    worldExhaust = new Vector3d(exhaustDir.getStepX(), exhaustDir.getStepY(), exhaustDir.getStepZ());
                } else {
                    continue;
                }

                float len = engine.activeFlameLength;
                int lightLevel = Math.min(15, 8 + (power / 2));

                sink.emit(worldNozzle.add(worldExhaust.x * len * 0.45, worldExhaust.y * len * 0.45, worldExhaust.z * len * 0.45), lightLevel);

                if (engine.hasImpact && engine.impactPoint != null && engine.impactNormal != null) {
                    Vec3 norm;
                    Vec3 impWorld;
                    if (renderPose != null && engine.hitInShipLocalSpace) {
                        Vector3d wImp = renderPose.transformPosition(new Vector3d(engine.impactPoint.x, engine.impactPoint.y, engine.impactPoint.z));
                        impWorld = new Vec3(wImp.x, wImp.y, wImp.z);
                        Vector3d wNorm = renderPose.orientation().transform(
                                new Vector3d(engine.impactNormal.getStepX(), engine.impactNormal.getStepY(), engine.impactNormal.getStepZ()),
                                new Vector3d()
                        );
                        norm = new Vec3(wNorm.x, wNorm.y, wNorm.z);
                    } else {
                        impWorld = engine.impactPoint;
                        norm = new Vec3(engine.impactNormal.getStepX(), engine.impactNormal.getStepY(), engine.impactNormal.getStepZ());
                    }
                    sink.emit(impWorld.add(norm.scale(0.35)), 15);
                } else if (len > 1.8f) {
                    sink.emit(worldNozzle.add(worldExhaust.x * len * 0.90, worldExhaust.y * len * 0.90, worldExhaust.z * len * 0.90), lightLevel);
                }
            }
        }
    }
}
