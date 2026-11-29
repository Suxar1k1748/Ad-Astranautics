package com.ad_astranautics.fixes.immediatelyfast;

import com.mojang.logging.LogUtils;
import net.createmod.catnip.render.PonderRenderTypes;
import net.minecraft.client.renderer.RenderType;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import com.ad_astranautics.core.util.SafeLog;

public final class ImmediatelyFastCompatHelper {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static Field earlyPhaseField;
    private static Field defaultPhaseField;
    private static Field latePhaseField;
    private static Field phaseBufferSourceField;
    private static Class<?> batchableBufferSourceClass;
    private static MethodHandle drawDirectHandle;

    private ImmediatelyFastCompatHelper() {}

    public static void flushOutlineSolidBeforeFallback(Object superBuffer) {
        if (superBuffer == null) return;
        ensureInitialized();
        if (!available) return;

        try {
            RenderType outlineSolid = PonderRenderTypes.outlineSolid();
            flushPhase(superBuffer, earlyPhaseField, outlineSolid);
            flushPhase(superBuffer, defaultPhaseField, outlineSolid);
            flushPhase(superBuffer, latePhaseField, outlineSolid);
        } catch (Throwable t) {
            SafeLog.caught("ImmediatelyFastCompatHelper.flushOutlineSolidBeforeFallback", t);
        }
    }

    private static void flushPhase(Object superBuffer, Field phaseField, RenderType outlineSolid) throws Throwable {
        Object phase = phaseField.get(superBuffer);
        if (phase == null) return;
        Object bufferSource = phaseBufferSourceField.get(phase);
        if (bufferSource != null && batchableBufferSourceClass.isInstance(bufferSource)) {
            drawDirectHandle.invoke(bufferSource, outlineSolid);
        }
    }

    private static void ensureInitialized() {
        if (initialized) return;
        synchronized (ImmediatelyFastCompatHelper.class) {
            if (initialized) return;
            try {
                Class<?> superBufCls = Class.forName("net.createmod.catnip.render.DefaultSuperRenderTypeBuffer");
                earlyPhaseField = superBufCls.getDeclaredField("earlyBuffer");
                earlyPhaseField.setAccessible(true);
                defaultPhaseField = superBufCls.getDeclaredField("defaultBuffer");
                defaultPhaseField.setAccessible(true);
                latePhaseField = superBufCls.getDeclaredField("lateBuffer");
                latePhaseField.setAccessible(true);

                Class<?> phaseCls = Class.forName("net.createmod.catnip.render.DefaultSuperRenderTypeBuffer$SuperRenderTypeBufferPhase");
                phaseBufferSourceField = phaseCls.getDeclaredField("bufferSource");
                phaseBufferSourceField.setAccessible(true);

                batchableBufferSourceClass = Class.forName("net.raphimc.immediatelyfast.feature.core.BatchableBufferSource");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                drawDirectHandle = lookup.findVirtual(
                        batchableBufferSourceClass,
                        "drawDirect",
                        MethodType.methodType(void.class, RenderType.class)
                );
                available = true;
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.debug("[AdAstranautics] ImmediatelyFast SuperRenderTypeBuffer helper inactive: {}", e.toString());
                available = false;
            } finally {
                initialized = true;
            }
        }
    }
}
