package com.ad_astranautics.core.client.scanner;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class PlanetCatalog {

    public enum SuitTier {
        NONE(List.of()),
        SPACE(List.of(
                "ad_astra:space_helmet",
                "ad_astra:space_suit",
                "ad_astra:space_pants",
                "ad_astra:space_boots"
        )),
        NETHERITE(List.of(
                "ad_astra:netherite_space_helmet",
                "ad_astra:netherite_space_suit",
                "ad_astra:netherite_space_pants",
                "ad_astra:netherite_space_boots"
        ));

        private final List<String> itemIds;

        SuitTier(List<String> itemIds) {
            this.itemIds = itemIds;
        }

        public List<String> itemIds() {
            return itemIds;
        }
    }

    public record Entry(
            String id,
            boolean breathable,
            String gravityText,
            String temperatureText,
            SuitTier suitTier,
            List<String> oreItemIds,
            String nameKey,
            String atmoKey,
            String suitKey
    ) {
        private static Entry of(
                String id,
                boolean breathable,
                String gravityText,
                String temperatureText,
                SuitTier suitTier,
                List<String> oreItemIds
        ) {
            String prefix = "ad_astranautics.planet_scanner.planet." + id + ".";
            return new Entry(
                    id,
                    breathable,
                    gravityText,
                    temperatureText,
                    suitTier,
                    oreItemIds,
                    prefix + "name",
                    prefix + "atmo",
                    prefix + "suit"
            );
        }

        public List<ItemStack> oreStacks() {
            return ORE_STACK_CACHE.computeIfAbsent(id, k -> resolveStacks(oreItemIds));
        }

        public List<ItemStack> suitStacks() {
            return SUIT_STACK_CACHE.computeIfAbsent(suitTier, t -> resolveStacks(t.itemIds()));
        }
    }

    private static final Map<String, List<ItemStack>> ORE_STACK_CACHE = new ConcurrentHashMap<>();
    private static final Map<SuitTier, List<ItemStack>> SUIT_STACK_CACHE = new ConcurrentHashMap<>();

    public static final List<Entry> PLANETS = List.of(
            Entry.of("earth", true, "9.81 m/s²", "15 °C", SuitTier.NONE, List.of(
                    "minecraft:coal",
                    "minecraft:raw_copper",
                    "minecraft:raw_iron",
                    "minecraft:raw_gold",
                    "minecraft:redstone",
                    "minecraft:lapis_lazuli",
                    "minecraft:diamond",
                    "minecraft:emerald"
            )),
            Entry.of("moon", false, "1.62 m/s²", "-173 °C", SuitTier.SPACE, List.of(
                    "ad_astra:raw_desh",
                    "minecraft:raw_iron",
                    "ad_astra:ice_shard",
                    "ad_astra:cheese"
            )),
            Entry.of("mars", false, "3.72 m/s²", "-65 °C", SuitTier.SPACE, List.of(
                    "ad_astra:raw_ostrum",
                    "minecraft:raw_iron",
                    "minecraft:diamond",
                    "ad_astra:ice_shard"
            )),
            Entry.of("venus", false, "8.87 m/s²", "464 °C", SuitTier.NETHERITE, List.of(
                    "ad_astra:raw_calorite",
                    "minecraft:raw_gold",
                    "minecraft:diamond",
                    "minecraft:coal"
            )),
            Entry.of("mercury", false, "3.70 m/s²", "167 °C", SuitTier.NETHERITE, List.of(
                    "minecraft:raw_iron"
            )),
            Entry.of("glacio", true, "3.72 m/s²", "-20 °C", SuitTier.NONE, List.of(
                    "ad_astra:ice_shard",
                    "minecraft:raw_iron",
                    "minecraft:raw_copper",
                    "minecraft:lapis_lazuli",
                    "minecraft:coal"
            ))
    );

    private static final Map<String, Entry> BY_ID = PLANETS.stream()
            .collect(Collectors.toMap(Entry::id, Function.identity()));

    private PlanetCatalog() {}

    @Nullable
    public static Entry get(String id) {
        return BY_ID.get(id);
    }

    private static List<ItemStack> resolveStacks(List<String> itemIds) {
        if (itemIds == null || itemIds.isEmpty()) {
            return List.of();
        }
        List<ItemStack> list = new ArrayList<>(itemIds.size());
        for (String rawId : itemIds) {
            ResourceLocation rl = ResourceLocation.tryParse(rawId);
            if (rl == null) continue;
            Optional<Item> opt = BuiltInRegistries.ITEM.getOptional(rl);
            if (opt.isPresent() && opt.get() != Items.AIR) {
                list.add(new ItemStack(opt.get()));
            }
        }
        return list.isEmpty() ? List.of() : List.copyOf(list);
    }
}
