package com.ad_astranautics.core.mixin.client;

import com.ad_astranautics.core.sable.shipyard.ShipyardConstants;
import dev.ryanhcode.sable.neoforge.compatibility.flywheel.SableFlywheelLightStorage;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import dev.ryanhcode.sable.Sable;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.world.level.ChunkPos;

@Mixin(value = SableFlywheelLightStorage.class, remap = false)
public class SableFlywheelLightStorageMixin {

    @Unique
    private final Long2LongMap ad_astranautics$sanitizedSections = ad_astranautics$createMap();

    @Unique
    private static Long2LongMap ad_astranautics$createMap() {
        Long2LongOpenHashMap map = new Long2LongOpenHashMap();
        map.defaultReturnValue(Long.MIN_VALUE);
        return map;
    }

    // плоты верфи лежат в десятках миллионов блоков и переполняют ключ Flywheel, сдвигаем к нулю
    @Unique
    private static long ad_astranautics$sanitizeSection(long section) {
        int secX = SectionPos.x(section);
        int secZ = SectionPos.z(section);
        if (ShipyardConstants.isPlotGridChunk(secX, secZ)) {
            return SectionPos.asLong(
                    secX - ShipyardConstants.PLOT_GRID_MIN_CHUNK,
                    SectionPos.y(section),
                    secZ - ShipyardConstants.PLOT_GRID_MIN_CHUNK
            );
        }
        SubLevel sub = Sable.HELPER.getContainingClient(SectionPos.of(section));
        if (sub != null && sub.getPlot() != null) {
            ChunkPos plotPos = sub.getPlot().plotPos;
            int offsetX = plotPos != null ? plotPos.x << ShipyardConstants.LOG_PLOT_SIZE : sub.getPlot().getCenterChunk().x;
            int offsetZ = plotPos != null ? plotPos.z << ShipyardConstants.LOG_PLOT_SIZE : sub.getPlot().getCenterChunk().z;
            return SectionPos.asLong(secX - offsetX, SectionPos.y(section), secZ - offsetZ);
        }
        return section;
    }

    @ModifyVariable(
            method = "beginTrackingSection",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private long ad_astranautics$sanitizeBeginTrackingSection(long section) {
        int secX = SectionPos.x(section);
        int secZ = SectionPos.z(section);
        if (Math.abs(secX) >= 100_000 || Math.abs(secZ) >= 100_000) {
            long sanitized = ad_astranautics$sanitizeSection(section);
            if (sanitized != section) {
                this.ad_astranautics$sanitizedSections.put(section, sanitized);
            }
            return sanitized;
        }
        return section;
    }

    @ModifyVariable(
            method = "endTrackingSection",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private long ad_astranautics$sanitizeEndTrackingSection(long section) {
        long mapped = this.ad_astranautics$sanitizedSections.remove(section);
        if (mapped != Long.MIN_VALUE) {
            return mapped;
        }
        int secX = SectionPos.x(section);
        int secZ = SectionPos.z(section);
        if (Math.abs(secX) >= 100_000 || Math.abs(secZ) >= 100_000) {
            return ad_astranautics$sanitizeSection(section);
        }
        return section;
    }
}

