package com.ad_astranautics.fixes.perf;

import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

public interface LazyBufferSectionAccess {
    @Nullable
    VertexBuffer ad_astranautics$getOrCreateBuffer(RenderType renderType);

    boolean ad_astranautics$areBuffersReleased();
}
