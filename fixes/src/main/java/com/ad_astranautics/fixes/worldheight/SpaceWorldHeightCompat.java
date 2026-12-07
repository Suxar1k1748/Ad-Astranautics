package com.ad_astranautics.fixes.worldheight;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.util.SpaceUtil;
import com.ad_astranautics.fixes.mixin.worldheight.HolderReferenceAccessor;
import com.ad_astranautics.fixes.mixin.worldheight.MappedRegistryAccessor;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Lifecycle;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@EventBusSubscriber(modid = AdAstranauticsConstants.MODID)
public final class SpaceWorldHeightCompat {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceKey<LevelStem> SPACE_STEM =
            ResourceKey.create(Registries.LEVEL_STEM, SpaceUtil.SPACE.location());
    private static final ResourceKey<DimensionType> SPACE_DIMENSION_TYPE =
            ResourceKey.create(Registries.DIMENSION_TYPE, SpaceUtil.SPACE.location());

    public record VerticalEnvelope(int minY, int height, int logicalHeight) {}

    private SpaceWorldHeightCompat() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        alignSpaceDimensionType(server);
    }

    @SuppressWarnings("unchecked")
    public static void alignSpaceDimensionType(MinecraftServer server) {
        Registry<DimensionType> dimTypes = server.registryAccess().registry(Registries.DIMENSION_TYPE).orElse(null);
        Registry<LevelStem> stems = server.registryAccess().registry(Registries.LEVEL_STEM).orElse(null);
        if (dimTypes == null || stems == null) {
            return;
        }

        Holder.Reference<DimensionType> spaceHolder = resolveSpaceTypeHolder(dimTypes, stems);
        if (spaceHolder == null || !spaceHolder.isBound()) {
            return;
        }

        DimensionType current = spaceHolder.value();
        List<DimensionType> otherDimensions = new ArrayList<>();
        DimensionType overworldType = null;
        for (Map.Entry<ResourceKey<LevelStem>, LevelStem> entry : stems.entrySet()) {
            if (SPACE_STEM.equals(entry.getKey())) {
                continue;
            }
            LevelStem stem = entry.getValue();
            if (stem == null || stem.type() == null) {
                continue;
            }
            DimensionType dt = stem.type().value();
            if (LevelStem.OVERWORLD.equals(entry.getKey())) {
                overworldType = dt;
            }
            otherDimensions.add(dt);
        }

        VerticalEnvelope envelope = computeSpaceEnvelope(
                current.minY(),
                current.height(),
                current.logicalHeight(),
                overworldType,
                otherDimensions
        );

        if (envelope.minY() == current.minY()
                && envelope.height() == current.height()
                && envelope.logicalHeight() == current.logicalHeight()) {
            return;
        }

        DimensionType updated = new DimensionType(
                current.fixedTime(),
                current.hasSkyLight(),
                current.hasCeiling(),
                current.ultraWarm(),
                current.natural(),
                current.coordinateScale(),
                current.bedWorks(),
                current.respawnAnchorWorks(),
                envelope.minY(),
                envelope.height(),
                envelope.logicalHeight(),
                current.infiniburn(),
                current.effectsLocation(),
                current.ambientLight(),
                current.monsterSettings()
        );

        applyUpdatedDimensionType(dimTypes, spaceHolder, current, updated);

        LOGGER.info(
                "[AdAstranautics/Fixes] Adjusted ad_astranautics:space vertical bounds [minY={}, height={}] -> [minY={}, height={}] to match loaded planet dimensions.",
                current.minY(), current.height(), updated.minY(), updated.height()
        );
    }

    @SuppressWarnings("unchecked")
    public static void applyUpdatedDimensionType(
            Registry<DimensionType> dimTypes,
            Holder.Reference<DimensionType> spaceHolder,
            DimensionType previous,
            DimensionType updated
    ) {
        ((HolderReferenceAccessor<DimensionType>) (Object) spaceHolder).ad_astranautics$bindValue(updated);
        if (dimTypes instanceof MappedRegistry<DimensionType> mapped) {
            MappedRegistryAccessor<DimensionType> accessor = (MappedRegistryAccessor<DimensionType>) (Object) mapped;
            Map<DimensionType, Holder.Reference<DimensionType>> byValue = accessor.ad_astranautics$getByValue();
            if (byValue != null) {
                byValue.remove(previous);
                byValue.put(updated, spaceHolder);
            }
            Reference2IntMap<DimensionType> toId = accessor.ad_astranautics$getToId();
            if (toId != null) {
                int id = toId.removeInt(previous);
                if (id >= 0) {
                    toId.put(updated, id);
                }
            }
            // сбрасываем KnownPack, иначе клиент получит Optional.empty() и загрузит старый json -64..320
            Map<ResourceKey<DimensionType>, RegistrationInfo> regInfos = accessor.ad_astranautics$getRegistrationInfos();
            ResourceKey<DimensionType> holderKey = spaceHolder.key();
            if (regInfos != null && holderKey != null) {
                RegistrationInfo prev = regInfos.get(holderKey);
                Lifecycle lifecycle = prev != null ? prev.lifecycle() : Lifecycle.stable();
                regInfos.put(holderKey, new RegistrationInfo(Optional.empty(), lifecycle));
            }
        }
    }

    private static Holder.Reference<DimensionType> resolveSpaceTypeHolder(
            Registry<DimensionType> dimTypes,
            Registry<LevelStem> stems
    ) {
        LevelStem stem = stems.get(SPACE_STEM);
        if (stem != null && stem.type() instanceof Holder.Reference<DimensionType> ref) {
            return ref;
        }
        return dimTypes.getHolder(SPACE_DIMENSION_TYPE).orElse(null);
    }

    public static VerticalEnvelope computeSpaceEnvelope(
            int baseMinY,
            int baseHeight,
            int baseLogicalHeight,
            DimensionType overworldType,
            Iterable<DimensionType> otherDimensions
    ) {
        int rawMinY = baseMinY;
        int rawMaxExcl = baseMinY + baseHeight;

        if (otherDimensions != null) {
            for (DimensionType dt : otherDimensions) {
                if (dt == null || dt.height() < DimensionType.MIN_HEIGHT) {
                    continue;
                }
                rawMinY = Math.min(rawMinY, dt.minY());
                rawMaxExcl = Math.max(rawMaxExcl, dt.minY() + dt.height());
            }
        }

        final int codecMinY = alignCeil16(DimensionType.MIN_Y);
        final int codecMaxExcl = alignFloor16(DimensionType.MAX_Y + 1);
        final int maxAllowedHeight = alignFloor16(DimensionType.Y_SIZE);

        int alignedMin = Math.max(codecMinY, alignFloor16(rawMinY));
        int alignedMax = Math.min(codecMaxExcl, alignCeil16(rawMaxExcl));
        if (alignedMax - alignedMin < DimensionType.MIN_HEIGHT) {
            alignedMax = Math.min(codecMaxExcl, alignedMin + DimensionType.MIN_HEIGHT);
        }

        if (alignedMax - alignedMin > maxAllowedHeight) {
            // если разброс превышает лимит 4064, приоритетно покрываем overworld
            if (overworldType != null && overworldType.height() >= DimensionType.MIN_HEIGHT) {
                int owMin = Math.max(codecMinY, alignFloor16(overworldType.minY()));
                int owMax = Math.min(codecMaxExcl, alignCeil16(overworldType.minY() + overworldType.height()));
                if (owMax - owMin <= maxAllowedHeight) {
                    alignedMin = Math.min(alignedMin, owMin);
                    alignedMax = Math.max(alignedMax, owMax);
                    if (alignedMax - alignedMin > maxAllowedHeight) {
                        alignedMin = owMin;
                        alignedMax = Math.min(codecMaxExcl, alignedMin + maxAllowedHeight);
                    }
                } else {
                    alignedMin = owMin;
                    alignedMax = Math.min(codecMaxExcl, alignedMin + maxAllowedHeight);
                }
            }
            if (alignedMax - alignedMin > maxAllowedHeight) {
                alignedMax = alignedMin + maxAllowedHeight;
            }
        }

        int finalHeight = Math.max(DimensionType.MIN_HEIGHT, alignedMax - alignedMin);
        int finalLogicalHeight = Math.min(finalHeight, Math.max(baseLogicalHeight, finalHeight));
        return new VerticalEnvelope(alignedMin, finalHeight, finalLogicalHeight);
    }

    private static int alignFloor16(int y) {
        return Math.floorDiv(y, 16) * 16;
    }

    private static int alignCeil16(int y) {
        return -Math.floorDiv(-y, 16) * 16;
    }
}
