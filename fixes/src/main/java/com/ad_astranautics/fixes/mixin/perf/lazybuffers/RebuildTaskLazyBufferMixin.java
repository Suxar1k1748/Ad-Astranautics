package com.ad_astranautics.fixes.mixin.perf.lazybuffers;

import com.ad_astranautics.fixes.perf.LazySectionUploadAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.CompletableFuture;

// не трогаем RenderSection.buffers из потоков чанков — откладываем создание VertexBuffer на рендер-поток
@Mixin(targets = "net.minecraft.client.renderer.chunk.SectionRenderDispatcher$RenderSection$RebuildTask")
public abstract class RebuildTaskLazyBufferMixin {

    @Shadow
    @Final
    SectionRenderDispatcher.RenderSection this$1;

    @Redirect(
            method = "lambda$doTask$0",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;getBuffer(Lnet/minecraft/client/renderer/RenderType;)Lcom/mojang/blaze3d/vertex/VertexBuffer;"
            )
    )
    private VertexBuffer ad_astranautics$deferBufferLookup(
            SectionRenderDispatcher.RenderSection section,
            RenderType renderType
    ) {
        return null;
    }

    @WrapOperation(
            method = "lambda$doTask$0",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;uploadSectionLayer(Lcom/mojang/blaze3d/vertex/MeshData;Lcom/mojang/blaze3d/vertex/VertexBuffer;)Ljava/util/concurrent/CompletableFuture;"
            )
    )
    private CompletableFuture<Void> ad_astranautics$uploadLazyLayer(
            SectionRenderDispatcher dispatcher,
            MeshData meshData,
            VertexBuffer buffer,
            Operation<CompletableFuture<Void>> original,
            @Local(argsOnly = true) RenderType renderType
    ) {
        if (buffer == null && dispatcher instanceof LazySectionUploadAccess access) {
            return access.ad_astranautics$uploadLazyLayer(meshData, this.this$1, renderType);
        }
        return original.call(dispatcher, meshData, buffer);
    }
}
