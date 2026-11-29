package com.ad_astranautics.core.mixin.sable;

import com.ad_astranautics.core.sable.bridge.SubLevelExtension;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import net.minecraft.world.level.Level;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SubLevel.class, remap = false)
public abstract class SubLevelMixin implements SubLevelExtension {

    @Mutable
    @Shadow
    private Level level;

    @Mutable
    @Shadow
    private boolean isRemoved;

    @Shadow @Final private LevelPlot plot;
    @Shadow @Final private BoundingBox3d globalBounds;
    @Shadow @Final private BoundingBox3d lastGlobalBounds;

    @Shadow public abstract Pose3d logicalPose();

    // у EMPTY инвертированные границы min=MAX max=MIN, после поворота раздуваются до 2e9 и вешают сервер в циклах по чанкам
    @Inject(method = "updateBoundingBox", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$guardEmptyPlotBounds(CallbackInfo ci) {
        BoundingBox3ic plotBox = this.plot != null ? this.plot.getBoundingBox() : null;
        if (plotBox == null || plotBox == BoundingBox3i.EMPTY
                || plotBox.minX() > plotBox.maxX()
                || plotBox.minY() > plotBox.maxY()
                || plotBox.minZ() > plotBox.maxZ()) {
            this.lastGlobalBounds.set(this.globalBounds);
            Vector3dc pos = this.logicalPose().position();
            if (Double.isFinite(pos.x()) && Double.isFinite(pos.y()) && Double.isFinite(pos.z())) {
                this.globalBounds.set(pos.x(), pos.y(), pos.z(), pos.x(), pos.y(), pos.z());
            } else {
                this.globalBounds.set(BoundingBox3d.EMPTY);
            }
            ci.cancel();
        }
    }

    @Override
    public void ad_astranautics$setLevel(Level newLevel) {
        this.level = newLevel;
    }

    @Override
    public void ad_astranautics$setRemoved(boolean removed) {
        this.isRemoved = removed;
    }
}
