package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.client.light.PlotDynamicLightManager;
import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.ClientLevelPlot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EntityRenderer.class, priority = 1100)
public abstract class EntityShipLightMixin<T extends Entity> {

    @Unique
    private static final double PLOT_WORLD_QUERY_MARGIN = 4.5;
    @Unique
    private static final double PLOT_LOCAL_QUERY_MARGIN = 3.0;

    @Inject(method = "getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$applyShipAndDynamicBlockLight(
            T entity,
            float partialTicks,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (entity == null || !(entity.level() instanceof ClientLevel clientLevel)) {
            return;
        }
        int packed = cir.getReturnValueI();
        int existingBlock = LightTexture.block(packed);
        int existingSky = LightTexture.sky(packed);
        boolean isSpace = SpaceUtil.isSpaceOrOrbitLevel(clientLevel);
        int targetSky = isSpace ? 15 : existingSky;
        if (existingBlock >= 15 && targetSky == existingSky) {
            return;
        }
        int bestBlock = existingBlock;

        Vec3 rawProbe = entity.getLightProbePosition(partialTicks);
        Vec3 worldProbe = rawProbe;

        // энтити внутри плота живут в локальных координатах около -20M
        SubLevel directSub = Sable.HELPER.getContaining(clientLevel, entity.position());
        if (directSub instanceof ClientSubLevel csl && !csl.isRemoved()) {
            Pose3dc pose = csl.renderPose(partialTicks);
            Vector3d transformed = pose.transformPosition(JOMLConversion.toJOML(rawProbe));
            worldProbe = new Vec3(transformed.x, transformed.y, transformed.z);

            bestBlock = Math.max(bestBlock, ad_astranautics$samplePlotLight(clientLevel, rawProbe));
            bestBlock = Math.max(bestBlock, ad_astranautics$samplePlotLight(clientLevel, entity.getBoundingBox().getCenter()));
            bestBlock = Math.max(bestBlock, ad_astranautics$samplePlotLight(clientLevel, entity.position().add(0.0, 0.35, 0.0)));
        } else if (ShipyardConstants.isPlotGridBlock((int) Math.floor(rawProbe.x), (int) Math.floor(rawProbe.z))) {
            SubLevel posSub = Sable.HELPER.getContaining(clientLevel, rawProbe);
            if (posSub instanceof ClientSubLevel csl && !csl.isRemoved()) {
                Vector3d transformed = csl.renderPose(partialTicks).transformPosition(JOMLConversion.toJOML(rawProbe));
                worldProbe = new Vec3(transformed.x, transformed.y, transformed.z);
                bestBlock = Math.max(bestBlock, ad_astranautics$samplePlotLight(clientLevel, rawProbe));
            }
        }

        // свободные энтити переводим в локальную систему каждого ближайшего корабля
        if (bestBlock < 15) {
            SubLevelContainer container = SubLevelContainer.getContainer(clientLevel);
            if (container != null) {
                Vec3 worldBody = (directSub instanceof ClientSubLevel)
                        ? worldProbe
                        : entity.position().add(0.0, Math.min(1.0, entity.getBbHeight() * 0.55), 0.0);
                Vector3d localProbeVec = new Vector3d();
                Vector3d localBodyVec = new Vector3d();

                for (SubLevel sl : container.getAllSubLevels()) {
                    if (!(sl instanceof ClientSubLevel csl) || csl.isRemoved()) continue;
                    ClientLevelPlot plot = csl.getPlot();
                    if (plot == null) continue;
                    BoundingBox3dc worldBounds = csl.boundingBox();
                    if (worldBounds == null) continue;

                    if (worldProbe.x < worldBounds.minX() - PLOT_WORLD_QUERY_MARGIN
                            || worldProbe.x > worldBounds.maxX() + PLOT_WORLD_QUERY_MARGIN
                            || worldProbe.y < worldBounds.minY() - PLOT_WORLD_QUERY_MARGIN
                            || worldProbe.y > worldBounds.maxY() + PLOT_WORLD_QUERY_MARGIN
                            || worldProbe.z < worldBounds.minZ() - PLOT_WORLD_QUERY_MARGIN
                            || worldProbe.z > worldBounds.maxZ() + PLOT_WORLD_QUERY_MARGIN) {
                        continue;
                    }

                    BoundingBox3ic plotBox = plot.getBoundingBox();
                    if (plotBox == null || plotBox.volume() <= 0) continue;

                    Pose3dc pose = csl.renderPose(partialTicks);
                    localProbeVec.set(worldProbe.x, worldProbe.y, worldProbe.z);
                    pose.transformPositionInverse(localProbeVec);
                    if (ad_astranautics$isWithinBox(localProbeVec, plotBox, PLOT_LOCAL_QUERY_MARGIN)) {
                        bestBlock = Math.max(bestBlock, ad_astranautics$samplePlotLight(
                                clientLevel, new Vec3(localProbeVec.x, localProbeVec.y, localProbeVec.z)
                        ));
                    }

                    if (bestBlock < 15 && !worldBody.equals(worldProbe)) {
                        localBodyVec.set(worldBody.x, worldBody.y, worldBody.z);
                        pose.transformPositionInverse(localBodyVec);
                        if (ad_astranautics$isWithinBox(localBodyVec, plotBox, PLOT_LOCAL_QUERY_MARGIN)) {
                            bestBlock = Math.max(bestBlock, ad_astranautics$samplePlotLight(
                                    clientLevel, new Vec3(localBodyVec.x, localBodyVec.y, localBodyVec.z)
                            ));
                        }
                    }

                    if (bestBlock >= 15) break;
                }
            }
        }

        if (bestBlock < 15) {
            bestBlock = Math.max(bestBlock, PlotDynamicLightManager.getDynamicBlockLight(clientLevel, worldProbe));
        }

        if (bestBlock > existingBlock || targetSky != existingSky) {
            cir.setReturnValue(LightTexture.pack(Math.min(15, bestBlock), targetSky));
        }
    }

    @Unique
    private static boolean ad_astranautics$isWithinBox(Vector3d p, BoundingBox3ic box, double margin) {
        return p.x >= box.minX() - margin && p.x <= box.maxX() + margin
                && p.y >= box.minY() - margin && p.y <= box.maxY() + margin
                && p.z >= box.minZ() - margin && p.z <= box.maxZ() + margin;
    }

    @Unique
    @SuppressWarnings("deprecation")
    private static int ad_astranautics$samplePlotLight(ClientLevel level, Vec3 localPos) {
        BlockPos bp = BlockPos.containing(localPos);
        int light = level.getBrightness(LightLayer.BLOCK, bp);
        BlockState state = level.getBlockState(bp);
        if (!state.isAir()) {
            light = Math.max(light, Math.min(15, state.getLightEmission(level, bp)));
            if (state.isCollisionShapeFullBlock(level, bp)) {
                light = Math.max(light, level.getBrightness(LightLayer.BLOCK, bp.above()));
            }
        }
        return light;
    }
}
