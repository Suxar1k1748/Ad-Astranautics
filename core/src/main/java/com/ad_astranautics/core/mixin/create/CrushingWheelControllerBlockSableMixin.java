package com.ad_astranautics.core.mixin.create;

import com.simibubi.create.content.kinetics.crusher.CrushingWheelControllerBlock;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CrushingWheelControllerBlock.class, remap = false)
public abstract class CrushingWheelControllerBlockSableMixin {

    @Unique
    private static final ThreadLocal<LevelReusedVectors> AD_ASTRANAUTICS$REUSED =
            ThreadLocal.withInitial(LevelReusedVectors::new);

    @Unique
    private static final Quaterniond AD_ASTRANAUTICS$IDENTITY = new Quaterniond();

    // на повернутом корабле checkInsideBlocks раздувает AABB через axis-aligned инверсию, поэтому проверяем точный OBB в мире
    @Inject(method = "checkEntityForProcessing", at = @At("HEAD"), cancellable = true)
    private void ad_astranautics$verifyOrientedCrushingOverlap(
            Level level,
            BlockPos pos,
            Entity entity,
            CallbackInfo ci
    ) {
        if (entity == null || entity.isSpectator()) {
            ci.cancel();
            return;
        }
        SubLevel sub = Sable.HELPER.getContaining(level, pos);
        if (sub == null || sub.isRemoved()) {
            return;
        }
        Pose3dc pose = sub.logicalPose();
        AABB worldBox = entity.getBoundingBox();
        Vec3 entityCenter = worldBox.getCenter();
        Vector3d blockWorldCenter = pose.transformPosition(new Vector3d(
                pos.getX() + 0.5,
                pos.getY() + 0.5,
                pos.getZ() + 0.5
        ));

        // для живых существ берем чуть сжатую зону внутри зазора, чтобы не цеплять стоящих сбоку колеса
        double cellSize = entity instanceof LivingEntity ? 0.90 : 1.0;
        LevelReusedVectors vectors = AD_ASTRANAUTICS$REUSED.get();
        OrientedBoundingBox3d entityObb = new OrientedBoundingBox3d(
                entityCenter.x, entityCenter.y, entityCenter.z,
                worldBox.getXsize(), worldBox.getYsize(), worldBox.getZsize(),
                AD_ASTRANAUTICS$IDENTITY,
                vectors
        );
        OrientedBoundingBox3d blockObb = new OrientedBoundingBox3d(
                blockWorldCenter.x, blockWorldCenter.y, blockWorldCenter.z,
                cellSize, cellSize, cellSize,
                pose.orientation(),
                vectors
        );
        Vector3d mtv = OrientedBoundingBox3d.sat(entityObb, blockObb, vectors.mtv);
        if (mtv.lengthSquared() <= 0.0
                || mtv.x == Double.MAX_VALUE
                || mtv.y == Double.MAX_VALUE
                || mtv.z == Double.MAX_VALUE) {
            ci.cancel();
        }
    }
}
