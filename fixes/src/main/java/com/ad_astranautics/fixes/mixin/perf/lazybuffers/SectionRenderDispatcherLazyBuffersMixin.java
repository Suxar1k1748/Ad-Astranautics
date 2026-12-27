package com.ad_astranautics.fixes.mixin.perf.lazybuffers;

import com.ad_astranautics.fixes.perf.LazyBufferSectionAccess;
import com.ad_astranautics.fixes.perf.LazySectionUploadAccess;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Queue;
import java.util.concurrent.CompletableFuture;

// создаём VertexBuffer секции прямо перед первой загрузкой меша на GPU в рендер-потоке
@Mixin(SectionRenderDispatcher.class)
public abstract class SectionRenderDispatcherLazyBuffersMixin implements LazySectionUploadAccess {

    @Shadow
    @Final
    private Queue<Runnable> toUpload;

    @Shadow
    private volatile boolean closed;

    @Override
    public CompletableFuture<Void> ad_astranautics$uploadLazyLayer(
            MeshData meshData,
            SectionRenderDispatcher.RenderSection section,
            RenderType renderType
    ) {
        if (this.closed) {
            meshData.close();
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(() -> {
            VertexBuffer buffer = section instanceof LazyBufferSectionAccess access
                    ? access.ad_astranautics$getOrCreateBuffer(renderType)
                    : section.getBuffer(renderType);
            if (buffer == null || buffer.isInvalid()) {
                meshData.close();
            } else {
                buffer.bind();
                buffer.upload(meshData);
                VertexBuffer.unbind();
            }
        }, this.toUpload::add);
    }

    @Override
    public CompletableFuture<Void> ad_astranautics$uploadLazyIndexBuffer(
            ByteBufferBuilder.Result result,
            SectionRenderDispatcher.RenderSection section,
            RenderType renderType
    ) {
        if (this.closed) {
            result.close();
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(() -> {
            VertexBuffer buffer = section instanceof LazyBufferSectionAccess access
                    ? access.ad_astranautics$getOrCreateBuffer(renderType)
                    : section.getBuffer(renderType);
            if (buffer == null || buffer.isInvalid()) {
                result.close();
            } else {
                buffer.bind();
                buffer.uploadIndexBuffer(result);
                VertexBuffer.unbind();
            }
        }, this.toUpload::add);
    }
}
