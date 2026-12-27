package com.ad_astranautics.core.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.BlockEntityRenderDispatcherExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;

@Mixin(value = LevelRenderer.class, priority = 1100)
public abstract class SubLevelGlobalBlockEntityMixin {

    @Shadow @Final private Set<BlockEntity> globalBlockEntities;
    @Shadow @Final private BlockEntityRenderDispatcher blockEntityRenderDispatcher;
    @Shadow @Final private RenderBuffers renderBuffers;
    @Shadow @Final private Long2ObjectMap<SortedSet<BlockDestructionProgress>> destructionProgress;
    @Shadow private Frustum cullingFrustum;

    @Unique private final PoseStack ad_astranautics$subLevelPoseStack = new PoseStack();
    @Unique private final List<BlockEntity> ad_astranautics$nonSubLevelGlobalBEs = new ArrayList<>();
    @Unique private final Matrix4f ad_astranautics$tmpMat = new Matrix4f();
    @Unique private final Matrix4f ad_astranautics$tmpInvMat = new Matrix4f();
    @Unique private final Quaternionf ad_astranautics$tmpQuat = new Quaternionf();
    @Unique private final Vector3f ad_astranautics$tmpVec = new Vector3f();

    @Unique private Vec3 ad_astranautics$renderCamPos;
    @Unique private float ad_astranautics$renderPartialTick;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void ad_astranautics$captureGlobalBeFrameState(
            DeltaTracker deltaTracker,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightTexture lightTexture,
            Matrix4f frustumMatrix,
            Matrix4f projectionMatrix,
            CallbackInfo ci
    ) {
        this.ad_astranautics$renderCamPos = camera.getPosition();
        this.ad_astranautics$renderPartialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
    }

    // рендерим глобальные block entity на плотах через renderPose чтобы баки Create не мерцали в float32
    @WrapOperation(
            method = "renderLevel",
            slice = @Slice(
                    from = @At(
                            value = "FIELD",
                            target = "Lnet/minecraft/client/renderer/LevelRenderer;globalBlockEntities:Ljava/util/Set;",
                            opcode = Opcodes.GETFIELD,
                            ordinal = 1
                    )
            ),
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Set;iterator()Ljava/util/Iterator;",
                    ordinal = 0
            )
    )
    private Iterator<BlockEntity> ad_astranautics$renderSubLevelGlobalBEsCleanly(
            Set<BlockEntity> instance,
            Operation<Iterator<BlockEntity>> original
    ) {
        if (instance != this.globalBlockEntities || this.ad_astranautics$renderCamPos == null || instance.isEmpty()) {
            return original.call(instance);
        }

        boolean hasSubLevelBE = false;
        for (BlockEntity be : instance) {
            if (be != null && Sable.HELPER.getContainingClient(be) != null) {
                hasSubLevelBE = true;
                break;
            }
        }
        if (!hasSubLevelBE) {
            return original.call(instance);
        }

        this.ad_astranautics$nonSubLevelGlobalBEs.clear();
        Vec3 camPos = this.ad_astranautics$renderCamPos;
        float partialTick = this.ad_astranautics$renderPartialTick;
        MultiBufferSource.BufferSource baseBufferSource = this.renderBuffers.bufferSource();

        for (BlockEntity be : instance) {
            if (be == null) continue;
            ClientSubLevel csl = Sable.HELPER.getContainingClient(be);
            if (csl == null) {
                this.ad_astranautics$nonSubLevelGlobalBEs.add(be);
                continue;
            }
            if (!csl.isRemoved()) {
                ad_astranautics$renderSubLevelGlobalBE(be, csl, camPos, partialTick, baseBufferSource);
            }
        }

        return this.ad_astranautics$nonSubLevelGlobalBEs.iterator();
    }

    @Unique
    private void ad_astranautics$renderSubLevelGlobalBE(
            BlockEntity be,
            ClientSubLevel csl,
            Vec3 camPos,
            float partialTick,
            MultiBufferSource.BufferSource baseBufferSource
    ) {
        BlockEntityRenderer<BlockEntity> renderer = this.blockEntityRenderDispatcher.getRenderer(be);
        if (renderer == null) return;

        Pose3dc pose = csl.renderPose();
        if (pose == null) return;

        if (this.cullingFrustum != null) {
            AABB localBox = renderer.getRenderBoundingBox(be);
            if (localBox != null && Double.isFinite(localBox.minX) && Double.isFinite(localBox.minY)
                    && Double.isFinite(localBox.minZ) && Double.isFinite(localBox.maxX)
                    && Double.isFinite(localBox.maxY) && Double.isFinite(localBox.maxZ)) {
                BoundingBox3d worldBox = new BoundingBox3d(localBox);
                worldBox.transform(pose, worldBox);
                if (!this.cullingFrustum.isVisible(worldBox.toMojang().inflate(1.5))) {
                    return;
                }
            }
        }

        Vector3dc posePos = pose.position();
        Vector3dc rotPoint = pose.rotationPoint();
        Vector3dc scale = pose.scale();

        Matrix4f mat = this.ad_astranautics$tmpMat.identity()
                .translate((float) (posePos.x() - camPos.x), (float) (posePos.y() - camPos.y), (float) (posePos.z() - camPos.z))
                .rotate(this.ad_astranautics$tmpQuat.set(pose.orientation()))
                .scale((float) scale.x(), (float) scale.y(), (float) scale.z());

        mat.invert(this.ad_astranautics$tmpInvMat);
        this.ad_astranautics$tmpVec.zero();
        this.ad_astranautics$tmpInvMat.transformPosition(this.ad_astranautics$tmpVec);
        Vec3 beCamPos = new Vec3(
                this.ad_astranautics$tmpVec.x + rotPoint.x(),
                this.ad_astranautics$tmpVec.y + rotPoint.y(),
                this.ad_astranautics$tmpVec.z + rotPoint.z()
        );

        BlockEntityRenderDispatcherExtension ext = (BlockEntityRenderDispatcherExtension) this.blockEntityRenderDispatcher;
        ext.sable$setCameraPosition(beCamPos);

        PoseStack ps = this.ad_astranautics$subLevelPoseStack;
        ps.pushPose();
        try {
            ps.mulPose(mat);
            BlockPos bePos = be.getBlockPos();
            ps.translate(
                    bePos.getX() - rotPoint.x(),
                    bePos.getY() - rotPoint.y(),
                    bePos.getZ() - rotPoint.z()
            );

            MultiBufferSource buffer = baseBufferSource;
            SortedSet<BlockDestructionProgress> destruction = this.destructionProgress.get(bePos.asLong());
            if (destruction != null && !destruction.isEmpty()) {
                int progress = destruction.last().getProgress();
                if (progress >= 0 && progress < ModelBakery.DESTROY_TYPES.size()) {
                    VertexConsumer overlay = new SheetedDecalTextureGenerator(
                            this.renderBuffers.crumblingBufferSource().getBuffer(ModelBakery.DESTROY_TYPES.get(progress)),
                            ps.last(),
                            1.0f
                    );
                    buffer = renderType -> {
                        VertexConsumer main = baseBufferSource.getBuffer(renderType);
                        return renderType.affectsCrumbling() ? VertexMultiConsumer.create(overlay, main) : main;
                    };
                }
            }

            this.blockEntityRenderDispatcher.render(be, partialTick, ps, buffer);
        } finally {
            ps.popPose();
            ext.sable$setCameraPosition(null);
        }
    }
}
