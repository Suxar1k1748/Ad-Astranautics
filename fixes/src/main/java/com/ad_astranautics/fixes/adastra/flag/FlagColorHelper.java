package com.ad_astranautics.fixes.adastra.flag;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;

import java.util.Map;

public final class FlagColorHelper {

    private static final Map<String, Integer> PATH_COLORS = Map.ofEntries(
            Map.entry("white_flag", 0xF4F6F9),
            Map.entry("orange_flag", 0xF9801D),
            Map.entry("magenta_flag", 0xC74EBD),
            Map.entry("light_blue_flag", 0x3AB3DA),
            Map.entry("yellow_flag", 0xFED83D),
            Map.entry("lime_flag", 0x80C71F),
            Map.entry("pink_flag", 0xF38BAA),
            Map.entry("gray_flag", 0x707882),
            Map.entry("light_gray_flag", 0xB8BDC2),
            Map.entry("cyan_flag", 0x169C9C),
            Map.entry("purple_flag", 0x9B4FD8),
            Map.entry("blue_flag", 0x4A6CF7),
            Map.entry("brown_flag", 0x9C6338),
            Map.entry("green_flag", 0x5E9B2B),
            Map.entry("red_flag", 0xE2453C),
            Map.entry("black_flag", 0x454A56)
    );

    private FlagColorHelper() {}

    public static int resolveColorRgb(Block block) {
        ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
        return resolveColorRgb(key != null ? key.toString() : "");
    }

    public static int resolveColorRgb(String blockId) {
        if (blockId == null || blockId.isEmpty()) {
            return DyeColor.WHITE.getTextColor();
        }
        ResourceLocation loc = ResourceLocation.tryParse(blockId);
        String path = loc != null ? loc.getPath() : blockId;
        Integer exact = PATH_COLORS.get(path);
        if (exact != null) {
            return exact;
        }
        return DyeColor.WHITE.getTextColor();
    }
}
