package com.ad_astranautics.core.flag;

import earth.terrarium.adastra.common.blocks.FlagBlock;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class FlagItemData {

    private static final String TAG_NAME = "AdAstranauticsFlagName";
    private static final String TAG_DISTANCE = "AdAstranauticsFlagDistance";
    private static final String TAG_DIMS = "AdAstranauticsFlagDims";

    public record FlagConfig(boolean configured, String name, int maxDistance, List<ResourceLocation> visibleDimensions) {}

    private FlagItemData() {}

    public static boolean isFlagStack(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && stack.getItem() instanceof BlockItem bi
                && bi.getBlock() instanceof FlagBlock;
    }

    public static FlagConfig readFromStack(@Nullable ItemStack stack) {
        if (!isFlagStack(stack)) {
            return new FlagConfig(false, "", 0, List.of());
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return new FlagConfig(false, "", 0, List.of());
        }
        CompoundTag tag = customData.copyTag();
        boolean hasName = tag.contains(TAG_NAME, Tag.TAG_STRING);
        boolean hasDist = tag.contains(TAG_DISTANCE, Tag.TAG_INT);
        boolean hasDims = tag.contains(TAG_DIMS, Tag.TAG_LIST);
        if (!hasName && !hasDist && !hasDims) {
            return new FlagConfig(false, "", 0, List.of());
        }
        String name = hasName ? tag.getString(TAG_NAME) : "";
        int dist = hasDist ? FlagWaypointPresets.normalizeDistance(tag.getInt(TAG_DISTANCE)) : 0;
        List<ResourceLocation> dims = new ArrayList<>();
        if (hasDims) {
            ListTag dimList = tag.getList(TAG_DIMS, Tag.TAG_STRING);
            for (int i = 0; i < dimList.size(); i++) {
                ResourceLocation loc = ResourceLocation.tryParse(dimList.getString(i));
                if (loc != null) {
                    dims.add(loc);
                }
            }
        }
        return new FlagConfig(true, name, dist, List.copyOf(dims));
    }

    public static void saveToStack(ItemStack stack, String rawName, int requestedDistance, @Nullable List<ResourceLocation> visibleDimensions) {
        if (!isFlagStack(stack)) return;

        String sanitized = rawName == null ? "" : rawName.trim().replaceAll("\\s+", " ");
        if (sanitized.length() > FlagWaypointPresets.MAX_NAME_LENGTH) {
            sanitized = sanitized.substring(0, FlagWaypointPresets.MAX_NAME_LENGTH).trim();
        }
        int normalizedDist = FlagWaypointPresets.normalizeDistance(requestedDistance);
        final String finalName = sanitized;
        final List<ResourceLocation> finalDims = visibleDimensions != null ? List.copyOf(visibleDimensions) : List.of();

        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString(TAG_NAME, finalName);
            tag.putInt(TAG_DISTANCE, normalizedDist);
            ListTag dimList = new ListTag();
            for (ResourceLocation d : finalDims) {
                dimList.add(StringTag.valueOf(d.toString()));
            }
            tag.put(TAG_DIMS, dimList);
        });

        if (!finalName.isEmpty()) {
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(finalName));
        } else {
            stack.remove(DataComponents.CUSTOM_NAME);
        }
    }
}
