package com.ad_astranautics.fixes.mixin.perf.lazybuffers;

import com.ad_astranautics.fixes.perf.LazyBufferSectionAccess;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.stream.Collector;
import java.util.stream.Stream;

// создаём VertexBuffer лениво только когда у слоя есть геометрия (при Sodium/Embeddium выключен)
@Mixin(SectionRenderDispatcher.RenderSection.class)
public abstract class RenderSectionLazyBuffersMixin implements LazyBufferSectionAccess {

    @Mutable
    @Shadow
    @Final
    private Map<RenderType, VertexBuffer> buffers;

    @Unique
    private volatile boolean ad_astranautics$buffersReleased;

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/stream/Stream;collect(Ljava/util/stream/Collector;)Ljava/lang/Object;"
            )
    )
    private Object ad_astranautics$skipEagerVertexBuffers(Stream<?> stream, Collector<?, ?, ?> collector) {
        return Collections.emptyMap();
    }

    @Override
    @Nullable
    public VertexBuffer ad_astranautics$getOrCreateBuffer(RenderType renderType) {
        if (this.ad_astranautics$buffersReleased) {
            return null;
        }
        Map<RenderType, VertexBuffer> map = this.buffers;
        VertexBuffer existing = map.get(renderType);
        if (existing != null) {
            return existing;
        }
        if (!(map instanceof IdentityHashMap)) {
            map = new IdentityHashMap<>(4);
            this.buffers = map;
        }
        VertexBuffer created = new VertexBuffer(VertexBuffer.Usage.STATIC);
        map.put(renderType, created);
        return created;
    }

    @Override
    public boolean ad_astranautics$areBuffersReleased() {
        return this.ad_astranautics$buffersReleased;
    }

    @Inject(method = "releaseBuffers", at = @At("HEAD"))
    private void ad_astranautics$markBuffersReleased(CallbackInfo ci) {
        this.ad_astranautics$buffersReleased = true;
    }

    @Inject(method = "releaseBuffers", at = @At("TAIL"))
    private void ad_astranautics$clearReleasedBufferMap(CallbackInfo ci) {
        this.buffers = Collections.emptyMap();
    }
}
