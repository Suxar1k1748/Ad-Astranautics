package com.ad_astranautics.fixes.perf;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

import java.util.concurrent.CompletableFuture;

public interface LazySectionUploadAccess {
    CompletableFuture<Void> ad_astranautics$uploadLazyLayer(
            MeshData meshData,
            SectionRenderDispatcher.RenderSection section,
            RenderType renderType
    );

    CompletableFuture<Void> ad_astranautics$uploadLazyIndexBuffer(
            ByteBufferBuilder.Result result,
            SectionRenderDispatcher.RenderSection section,
            RenderType renderType
    );
}
