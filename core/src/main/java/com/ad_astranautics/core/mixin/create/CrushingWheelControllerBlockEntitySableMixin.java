package com.ad_astranautics.core.mixin.create;

import com.ad_astranautics.core.sable.plot.PlotGridConstants;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.crusher.CrushingWheelControllerBlockEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

@Mixin(value = CrushingWheelControllerBlockEntity.class, remap = false)
public abstract class CrushingWheelControllerBlockEntitySableMixin {

    @Shadow
    public Entity processingEntity;

    @Unique
    private static final ThreadLocal<LevelReusedVectors> AD_ASTRANAUTICS$REUSED =
            ThreadLocal.withInitial(LevelReusedVectors::new);

    @Unique
    private static final Quaterniond AD_ASTRANAUTICS$IDENTITY = new Quaterniond();

    @Unique
    private SubLevel ad_astranautics$getSubLevel() {
        SubLevel sub = Sable.HELPER.getContaining((BlockEntity) (Object) this);
        return (sub != null && !sub.isRemoved()) ? sub : null;
    }

    // При поиске сущности после перезагрузки AABB в координатах плота не находит сущности в мире
    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
            )
    )
    private List<Entity> ad_astranautics$searchEntitiesInWorldPose(
            Level level,
            Entity except,
            AABB localBox,
            Predicate<? super Entity> predicate,
            Operation<List<Entity>> original
    ) {
        SubLevel sub = this.ad_astranautics$getSubLevel();
        if (sub != null && localBox != null && PlotGridConstants.isPlotGridBlock(localBox.minX, localBox.minZ)) {
            AABB worldBox = new BoundingBox3d(localBox).transform(sub.logicalPose()).toMojang();
            return original.call(level, except, worldBox, predicate);
        }
        return original.call(level, except, localBox, predicate);
    }

    // Точная OBB проверка удерживаемой сущности: убираем ложное удержание/урон из-за раздутия повёрнутого AABB
    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/phys/AABB;intersects(Lnet/minecraft/world/phys/AABB;)Z"
            )
    )
    private boolean ad_astranautics$accurateOrientedBoundsCheck(
            AABB transformedEntityBox,
            AABB localInflatedControllerBox,
            Operation<Boolean> original
    ) {
        SubLevel sub = this.ad_astranautics$getSubLevel();
        Entity entity = this.processingEntity;
        if (sub != null && entity != null && localInflatedControllerBox != null) {
            Pose3dc pose = sub.logicalPose();
            AABB worldBox = entity.getBoundingBox();
            Vec3 entityCenter = worldBox.getCenter();
            Vec3 boxCenter = localInflatedControllerBox.getCenter();
            Vector3d worldBoxCenter = pose.transformPosition(new Vector3d(boxCenter.x, boxCenter.y, boxCenter.z));

            LevelReusedVectors vectors = AD_ASTRANAUTICS$REUSED.get();
            OrientedBoundingBox3d entityObb = new OrientedBoundingBox3d(
                    entityCenter.x, entityCenter.y, entityCenter.z,
                    worldBox.getXsize(), worldBox.getYsize(), worldBox.getZsize(),
                    AD_ASTRANAUTICS$IDENTITY,
                    vectors
            );
            OrientedBoundingBox3d controllerObb = new OrientedBoundingBox3d(
                    worldBoxCenter.x, worldBoxCenter.y, worldBoxCenter.z,
                    localInflatedControllerBox.getXsize(),
                    localInflatedControllerBox.getYsize(),
                    localInflatedControllerBox.getZsize(),
                    pose.orientation(),
                    vectors
            );
            Vector3d mtv = OrientedBoundingBox3d.sat(entityObb, controllerObb, vectors.mtv);
            return mtv.lengthSquared() > 0.0
                    && mtv.x != Double.MAX_VALUE
                    && mtv.y != Double.MAX_VALUE
                    && mtv.z != Double.MAX_VALUE;
        }
        return original.call(transformedEntityBox, localInflatedControllerBox);
    }

    // вектор втягивания в дробильные колеса задается в осях плота, поворачиваем его в мир с учетом скорости корабля
    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"
            )
    )
    private void ad_astranautics$transformCrushingMotionToWorld(
            Entity entity,
            Vec3 localMotion,
            Operation<Void> original
    ) {
        SubLevel sub = this.ad_astranautics$getSubLevel();
        if (sub != null && localMotion != null) {
            Vec3 worldMotion = sub.logicalPose().transformNormal(localMotion);
            BlockEntity self = (BlockEntity) (Object) this;
            if (self.getLevel() != null) {
                Vec3 shipVel = Sable.HELPER.getVelocity(self.getLevel(), sub, entity.position());
                if (shipVel != null) {
                    worldMotion = worldMotion.add(shipVel);
                }
            }
            original.call(entity, worldMotion);
            return;
        }
        original.call(entity, localMotion);
    }

    // Телепорт на выход при смерти в колёсах не должен уносить сущность на координаты сетки плота (20 млн блоков)
    @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;setPos(DDD)V"
            )
    )
    private void ad_astranautics$transformCrushedOutPosToWorld(
            Entity entity,
            double x,
            double y,
            double z,
            Operation<Void> original
    ) {
        SubLevel sub = this.ad_astranautics$getSubLevel();
        if (sub != null && PlotGridConstants.isPlotGridBlock(x, z)) {
            Vector3d worldPos = sub.logicalPose().transformPosition(new Vector3d(x, y, z));
            original.call(entity, worldPos.x, worldPos.y, worldPos.z);
            return;
        }
        original.call(entity, x, y, z);
    }
}
