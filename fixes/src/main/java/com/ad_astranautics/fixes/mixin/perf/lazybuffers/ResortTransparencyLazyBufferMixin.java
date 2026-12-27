package com.ad_astranautics.fixes.mixin.perf.lazybuffers;

import com.ad_astranautics.fixes.perf.LazySectionUploadAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.CompletableFuture;

// не трогаем RenderSection.buffers при сортировке полупрозрачных граней — аллоцируем буфер на рендер-потоке
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$ResortTransparencyTask")
public abstract class ResortTransparencyLazyBufferMixin {

    @Shadow
    @Final
    SectionRenderDispatcher.RenderSection this$1;

    @Redirect(
            method = "doTask",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexBuffer;"
            )
    )
    private VertexBuffer ad_astranautics$deferIndexBufferLookup(
            SectionRenderDispatcher.RenderSection section,
            RenderType renderType
    ) {
        return null;
    }

    @WrapOperation(
            method = "doTask",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;uploadSectionIndexBuffer(Lcom/mojang/blaze3d/vertex/ByteBufferBuilder$Result;Lcom/mojang/blaze3d/vertex/VertexBuffer;)Ljava/util/concurrent/CompletableFuture;"
            )
    )
    private CompletableFuture<Void> ad_astranautics$uploadLazyIndexBuffer(
            SectionRenderDispatcher dispatcher,
            ByteBufferBuilder.Result result,
            VertexBuffer buffer,
            Operation<CompletableFuture<Void>> original
    ) {
        if (buffer == null && dispatcher instanceof LazySectionUploadAccess access) {
            return access.ad_astranautics$uploadLazyIndexBuffer(result, this.this$1, RenderType.translucent());
        }
        return original.call(dispatcher, result, buffer);
    }
}
