package com.ad_astranautics.core.mixin.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.util.SublevelRenderOffsetHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import com.ad_astranautics.core.client.ClientSpaceDiagnostics;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;

@Mixin(value = SublevelRenderOffsetHelper.class, remap = false)
public class SublevelRenderOffsetHelperMixin {

    // вычитаем камеру сразу в double до float-матриц, иначе дальще 500к блоков контуры съезжают на 1-2 блока
    @Overwrite
    public static void posePlotToProjected(SubLevel subLevel, PoseStack ps) {
        if (subLevel instanceof ClientSubLevel csl) {
            float pt = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Pose3dc pose = csl.renderPose(pt);
            if (pose == null) return;
            ClientSpaceDiagnostics.recordProjectedRenderPose(csl.getUniqueId(), pose);
            Vector3dc pos = pose.position();
            Vector3dc scale = pose.scale();
            Quaterniondc orientation = pose.orientation();
            ps.translate(pos.x() - camera.x, pos.y() - camera.y, pos.z() - camera.z);
            ps.mulPose(new Quaternionf(orientation));
            ps.scale((float) scale.x(), (float) scale.y(), (float) scale.z());
        }
    }

    // возвращаем rotationPoint - camera в double в пару к posePlotToProjected, чтобы ValueBox и контуры не дрожали
    @Overwrite
    public static Vec3 translation(Vec3 center) {
        Minecraft mc = Minecraft.getInstance();
        ClientSubLevel subLevel = center != null ? Sable.HELPER.getContainingClient((Position) center) : null;
        if (subLevel == null && (center == null || (center.x == 0.0 && center.y == 0.0 && center.z == 0.0))) {
            if (mc.hitResult instanceof BlockHitResult bhr) {
                BlockPos hitPos = bhr.getBlockPos();
                if (hitPos.getX() != 0 || hitPos.getY() != 0 || hitPos.getZ() != 0) {
                    subLevel = Sable.HELPER.getContainingClient(hitPos);
                }
            }
        }
        if (subLevel != null) {
            float pt = mc.getTimer().getGameTimeDeltaPartialTick(false);
            Pose3dc pose = subLevel.renderPose(pt);
            if (pose == null) return Vec3.ZERO;
            Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
            Vector3dc rot = pose.rotationPoint();
            return new Vec3(rot.x() - camera.x, rot.y() - camera.y, rot.z() - camera.z);
        }
        return Vec3.ZERO;
    }
}
