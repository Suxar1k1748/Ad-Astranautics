package com.ad_astranautics.core.mixin.client;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.ad_astranautics.core.orbit.OrbitalMissionRocket;
import com.ad_astranautics.core.orbit.OrbitManager;
import com.ad_astranautics.core.sable.bridge.ShipSeatExtension;
import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;

@Mixin(value = EntityRenderer.class, priority = 900)
public class EntityRendererMixin<T extends Entity> {

    @Inject(method = "shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$optimizeRenderingOnShips(T pEntity, Frustum pCamera, double pCamX, double pCamY, double pCamZ, CallbackInfoReturnable<Boolean> cir) {
        if ((pEntity instanceof OrbitalMissionRocket omr && omr.ad_astranautics$isOrbitalMission())
                || (pEntity.getVehicle() instanceof OrbitalMissionRocket omrV && omrV.ad_astranautics$isOrbitalMission())) {
            double dx = pEntity.getX() - pCamX;
            double dy = pEntity.getY() - pCamY;
            double dz = pEntity.getZ() - pCamZ;
            if (!pEntity.shouldRenderAtSqrDistance(dx * dx + dy * dy + dz * dz)) {
                cir.setReturnValue(false);
            } else if (pEntity.noCulling) {
                cir.setReturnValue(true);
            } else {
                AABB aabb = pEntity.getBoundingBoxForCulling().inflate(0.5);
                if (aabb.hasNaN() || aabb.getSize() == 0.0) {
                    aabb = new AABB(pEntity.getX() - 2.0, pEntity.getY() - 2.0, pEntity.getZ() - 2.0,
                            pEntity.getX() + 2.0, pEntity.getY() + 2.0, pEntity.getZ() + 2.0);
                }
                cir.setReturnValue(pCamera.isVisible(aabb));
            }
            return;
        }
        if (pEntity.getVehicle() instanceof ShipSeatExtension seat && seat.ad_astranautics$isBoundToShip()) {
            cir.setReturnValue(true);
            return;
        }
        if (pEntity instanceof Player player) {
            Minecraft mc = Minecraft.getInstance();
            if (player == mc.player) {
                cir.setReturnValue(true);
                return;
            }
            // не отсекаем игроков фрустумом в космосе чтобы не моргали на скорости
            if (SpaceUtil.isSpaceLevel(player.level())
                    || OrbitManager.getPlanet(player.level().dimension().location().toString()) != null) {
                cir.setReturnValue(true);
                return;
            }
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.player != null && SpaceUtil.isSpaceLevel(mc.level)) {
                SubLevel playerSubLevel = Sable.HELPER.getTrackingSubLevel(mc.player);
                if (playerSubLevel != null && playerSubLevel.lastPose() != null && playerSubLevel.logicalPose() != null) {
                    double distSq = playerSubLevel.lastPose().position().distanceSquared(playerSubLevel.logicalPose().position());
                    // порог 17.5 блоков за тик в квадрате, свыше 350 блоков/с чужие энтити не рисуем
                    if (distSq > 306.25) {
                        SubLevel entitySubLevel = Sable.HELPER.getTrackingSubLevel(pEntity);
                        if (entitySubLevel == null) {
                            entitySubLevel = Sable.HELPER.getContainingClient(pEntity);
                        }
                        if (entitySubLevel != playerSubLevel) {
                            cir.setReturnValue(false);
                        }
                    }
                }
            }
        }
    }
}
