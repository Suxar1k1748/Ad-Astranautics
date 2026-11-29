package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.util.SpaceUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ClientSubLevel.class, remap = false)
public abstract class ClientSubLevelSkyLightMixin {

    @Shadow
    public abstract ClientLevel getLevel();

    @Inject(method = "computeSubLevelSkyLight", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$fullSpaceSkyLight(Pose3dc pose, CallbackInfoReturnable<Integer> cir) {
        if (SpaceUtil.isSpaceOrOrbitLevel(this.getLevel())) {
            cir.setReturnValue(15);
        }
    }

    // sable берет свет только в центре, поэтому при закрытой середине или у листвы корабль мерцает черным
    // добираем максимум по точкам над крышей плота, но под реальной крышей пещеры все равно темнеет
    @Inject(method = "computeSubLevelSkyLight", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$stabilizePlanetarySkyLight(Pose3dc pose, CallbackInfoReturnable<Integer> cir) {
        int current = cir.getReturnValueI();
        if (current >= 15) {
            return;
        }
        ClientLevel level = this.getLevel();
        if (level == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        BoundingBox3dc bounds = ((ClientSubLevel) (Object) this).boundingBox();
        if (bounds == null) {
            return;
        }
        if (bounds.maxY() >= level.getMaxBuildHeight() - 2) {
            cir.setReturnValue(15);
            return;
        }

        double topY = Math.min(level.getMaxBuildHeight() - 1.0, Math.ceil(bounds.maxY()) + 0.25);
        Vector3d center = bounds.center(new Vector3d());
        int best = current;
        best = Math.max(best, ad_astranautics$sampleLoadedSky(level, center.x, topY, center.z));
        if (best < 15) {
            best = Math.max(best, ad_astranautics$sampleLoadedSky(level, bounds.minX(), topY, bounds.minZ()));
            best = Math.max(best, ad_astranautics$sampleLoadedSky(level, bounds.maxX(), topY, bounds.minZ()));
            best = Math.max(best, ad_astranautics$sampleLoadedSky(level, bounds.minX(), topY, bounds.maxZ()));
            best = Math.max(best, ad_astranautics$sampleLoadedSky(level, bounds.maxX(), topY, bounds.maxZ()));
        }
        if (best > current) {
            cir.setReturnValue(best);
        }
    }

    @Unique
    private static int ad_astranautics$sampleLoadedSky(ClientLevel level, double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return 0;
        }
        return level.getBrightness(LightLayer.SKY, pos);
    }
}
