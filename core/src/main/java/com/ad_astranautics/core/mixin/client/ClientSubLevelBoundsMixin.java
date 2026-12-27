package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SubLevel.class, remap = false)
public abstract class ClientSubLevelBoundsMixin {

    // на высокой скорости расширяем bounds плота по шагу за тик, иначе рейкаст промахивается по кораблю
    @Inject(method = "boundingBox", at = @At("RETURN"), cancellable = true)
    private void ad_astranautics$ensureHighSpeedRaycastBounds(CallbackInfoReturnable<BoundingBox3dc> cir) {
        SubLevel self = (SubLevel) (Object) this;
        BoundingBox3dc original = cir.getReturnValue();
        if (self instanceof ClientSubLevel) {
            LevelPlot plot = self.getPlot();
            if (plot != null) {
                BoundingBox3ic localBox = plot.getBoundingBox();
                if (localBox == null || localBox == BoundingBox3i.EMPTY) {
                    plot.updateBoundingBox();
                    localBox = plot.getBoundingBox();
                }
                if (localBox != null && localBox != BoundingBox3i.EMPTY) {
                    boolean hasLastPose = self.lastPose() != null;
                    double stepSq = 0.0;
                    if (hasLastPose) {
                        double dx = self.logicalPose().position().x() - self.lastPose().position().x();
                        double dy = self.logicalPose().position().y() - self.lastPose().position().y();
                        double dz = self.logicalPose().position().z() - self.lastPose().position().z();
                        stepSq = dx * dx + dy * dy + dz * dz;
                    }
                    if (stepSq > 1.0 || original == null) {
                        BoundingBox3d expanded = new BoundingBox3d(localBox);
                        expanded.transform(self.logicalPose());
                        if (hasLastPose && stepSq > 1.0) {
                            BoundingBox3d prevExpanded = new BoundingBox3d(localBox);
                            prevExpanded.transform(self.lastPose());
                            expanded.expandTo(prevExpanded);
                        }
                        expanded.expand(4.0);
                        cir.setReturnValue(expanded);
                    }
                }
            }
        }
    }
}
