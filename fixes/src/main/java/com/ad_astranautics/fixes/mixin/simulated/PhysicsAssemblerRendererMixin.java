package com.ad_astranautics.fixes.mixin.simulated;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PhysicsAssemblerRenderer.class, remap = false)
public abstract class PhysicsAssemblerRendererMixin {

    @Unique
    private PhysicsAssemblerBlockEntity ad_astranautics$currentBe;

    @Inject(
            method = "renderSafe(Ldev/simulated_team/simulated/content/blocks/physics_assembler/PhysicsAssemblerBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD")
    )
    private void ad_astranautics$captureBlockEntity(
            PhysicsAssemblerBlockEntity be,
            float partialTicks,
            PoseStack ms,
            MultiBufferSource buffer,
            int light,
            int overlay,
            CallbackInfo ci
    ) {
        this.ad_astranautics$currentBe = be;
    }

    @ModifyArg(
            method = "renderSafe(Ldev/simulated_team/simulated/content/blocks/physics_assembler/PhysicsAssemblerBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/createmod/catnip/render/SuperByteBuffer;light(I)Lnet/createmod/catnip/render/SuperByteBuffer;"
            ),
            index = 0
    )
    private int ad_astranautics$fixWorldCrankLight(int light) {
        PhysicsAssemblerBlockEntity be = this.ad_astranautics$currentBe;
        if (be == null || be.getLevel() == null) {
            return light;
        }
        int sky = LightTexture.sky(light);
        int block = LightTexture.block(light);
        if (sky > 0 || block > 0) {
            return light;
        }
        Level level = be.getLevel();
        BlockPos pos = be.getBlockPos();
        BlockState state = be.getBlockState();
        if (state.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)
                && state.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACING)) {
            AttachFace face = state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE);
            Direction outDir = switch (face) {
                case FLOOR -> Direction.UP;
                case CEILING -> Direction.DOWN;
                case WALL -> state.getValue(FaceAttachedHorizontalDirectionalBlock.FACING);
            };
            int frontLight = LevelRenderer.getLightColor(level, pos.relative(outDir));
            if (frontLight != 0) {
                return frontLight;
            }
        }
        int aboveLight = LevelRenderer.getLightColor(level, pos.above());
        if (aboveLight != 0) {
            return aboveLight;
        }
        for (Direction dir : Direction.values()) {
            int neighborLight = LevelRenderer.getLightColor(level, pos.relative(dir));
            if (neighborLight != 0) {
                return neighborLight;
            }
        }
        return light;
    }

    @Inject(
            method = "renderSafe(Ldev/simulated_team/simulated/content/blocks/physics_assembler/PhysicsAssemblerBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("RETURN")
    )
    private void ad_astranautics$clearBlockEntity(
            PhysicsAssemblerBlockEntity be,
            float partialTicks,
            PoseStack ms,
            MultiBufferSource buffer,
            int light,
            int overlay,
            CallbackInfo ci
    ) {
        this.ad_astranautics$currentBe = null;
    }
}
