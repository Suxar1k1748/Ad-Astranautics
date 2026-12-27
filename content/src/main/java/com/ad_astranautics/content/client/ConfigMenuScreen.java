package com.ad_astranautics.content.client;

import com.ad_astranautics.core.config.Config;
import com.ad_astranautics.core.orbit.OrbitManager;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.api.Requirement;
import me.shedaniel.clothconfig2.gui.entries.BooleanListEntry;
import me.shedaniel.clothconfig2.gui.entries.IntegerSliderEntry;
import me.shedaniel.clothconfig2.impl.builders.SubCategoryBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public class ConfigMenuScreen {

    public static Screen createScreen(Screen parent) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("config.ad_astranautics.title"));

        boolean inWorld = Minecraft.getInstance().level != null;

        Config.GraphicsPreset initialPreset = Config.getPreset();
        boolean initialClouds = Config.isCloudsEnabled();
        int initialCloudQuality = Config.getCloudQuality();
        boolean initialStars = Config.isStarsEnabled();
        int initialStarCount = Config.getStarCount();
        boolean initialHyperspace = Config.isHyperspaceEnabled();
        int initialPlanetQuality = Config.getPlanetQuality();
        boolean initialSpaceNebula = Config.isSpaceNebulaEnabled();
        boolean initialCustomSky = Config.isCustomSkyEnabled();
        boolean initialVanillaSunMoon = Config.isVanillaSunMoonEnabled();

        Config.GraphicsPreset[] selectedPreset = new Config.GraphicsPreset[]{initialPreset};
        boolean[] editedClouds = new boolean[]{false};
        boolean[] editedCloudQuality = new boolean[]{false};
        boolean[] editedStars = new boolean[]{false};
        boolean[] editedStarCount = new boolean[]{false};
        boolean[] editedHyperspace = new boolean[]{false};
        boolean[] editedPlanetQuality = new boolean[]{false};
        boolean[] editedSpaceNebula = new boolean[]{false};
        boolean[] editedCustomSky = new boolean[]{false};
        boolean[] editedVanillaSunMoon = new boolean[]{false};

        boolean[] valClouds = new boolean[]{initialClouds};
        int[] valCloudQuality = new int[]{initialCloudQuality};
        boolean[] valStars = new boolean[]{initialStars};
        int[] valStarCount = new int[]{initialStarCount};
        boolean[] valHyperspace = new boolean[]{initialHyperspace};
        int[] valPlanetQuality = new int[]{initialPlanetQuality};
        boolean[] valSpaceNebula = new boolean[]{initialSpaceNebula};
        boolean[] valCustomSky = new boolean[]{initialCustomSky};
        boolean[] valVanillaSunMoon = new boolean[]{initialVanillaSunMoon};

        boolean initialAutoAdapt = Config.isAutoAdaptWorldHeightEnabled();
        boolean initialUseEarthScaling = Config.isUseEarthScalingForOtherPlanets();
        boolean[] valAutoAdapt = new boolean[]{initialAutoAdapt};
        boolean[] valUseEarthScaling = new boolean[]{initialUseEarthScaling};

        Map<String, Integer> valExitHeights = new LinkedHashMap<>();
        Map<String, Integer> valEntryHeights = new LinkedHashMap<>();
        for (Config.PlanetHeightDefaults defaults : Config.CONFIGURABLE_PLANETS) {
            valExitHeights.put(defaults.id(), Config.getConfiguredExitHeight(defaults.id(), defaults.defaultExit()));
            valEntryHeights.put(defaults.id(), Config.getConfiguredEntryHeight(defaults.id(), defaults.defaultEntry()));
        }

        builder.setSavingRunnable(() -> {
            boolean presetChanged = selectedPreset[0] != initialPreset;
            if (presetChanged) {
                Config.applyPreset(selectedPreset[0]);
            }
            if (editedClouds[0]) Config.CLIENT.enableVolumetricClouds.set(valClouds[0]);
            if (editedCloudQuality[0]) Config.CLIENT.volumetricCloudQuality.set(valCloudQuality[0]);
            if (editedStars[0]) Config.CLIENT.enableStars.set(valStars[0]);
            if (editedStarCount[0]) Config.CLIENT.starCount.set(valStarCount[0]);
            if (editedHyperspace[0]) Config.CLIENT.enableHyperspace.set(valHyperspace[0]);
            if (editedPlanetQuality[0]) Config.CLIENT.planetProceduralQuality.set(valPlanetQuality[0]);
            if (editedSpaceNebula[0]) Config.CLIENT.enableSpaceNebula.set(valSpaceNebula[0]);
            if (editedCustomSky[0]) Config.CLIENT.enableCustomSky.set(valCustomSky[0]);
            if (editedVanillaSunMoon[0]) Config.CLIENT.useVanillaSunAndMoon.set(valVanillaSunMoon[0]);
            if (!presetChanged && selectedPreset[0] != Config.GraphicsPreset.CUSTOM
                    && (editedClouds[0] || editedCloudQuality[0] || editedStars[0] || editedStarCount[0]
                    || editedHyperspace[0] || editedPlanetQuality[0] || editedSpaceNebula[0])) {
                Config.setPreset(Config.GraphicsPreset.CUSTOM);
            }
            if (Config.CLIENT_SPEC.isLoaded()) {
                Config.CLIENT_SPEC.save();
            }

            if (!inWorld && Config.COMMON_SPEC.isLoaded()) {
                Config.COMMON.autoAdaptWorldHeight.set(valAutoAdapt[0]);
                Config.COMMON.useEarthScalingForOtherPlanets.set(valUseEarthScaling[0]);
                for (Config.PlanetHeightDefaults defaults : Config.CONFIGURABLE_PLANETS) {
                    int exitH = valExitHeights.getOrDefault(defaults.id(), defaults.defaultExit());
                    int entryH = Math.min(
                            valEntryHeights.getOrDefault(defaults.id(), defaults.defaultEntry()),
                            exitH - Config.MIN_ENTRY_EXIT_GAP
                    );
                    entryH = Math.max(Config.MIN_ENTRY_HEIGHT, entryH);
                    var exitCfg = Config.COMMON.planetExitHeights.get(defaults.id());
                    var entryCfg = Config.COMMON.planetEntryHeights.get(defaults.id());
                    if (exitCfg != null) exitCfg.set(exitH);
                    if (entryCfg != null) entryCfg.set(entryH);
                }
                Config.COMMON_SPEC.save();
                OrbitManager.recomputeResolvedHeights(null);
            }
        });

        ConfigEntryBuilder entryBuilder = builder.entryBuilder();

        ConfigCategory clientCategory = builder.getOrCreateCategory(Component.translatable("config.ad_astranautics.category.client"));

        clientCategory.addEntry(entryBuilder.startEnumSelector(
                Component.translatable("config.ad_astranautics.option.preset"),
                Config.GraphicsPreset.class,
                initialPreset)
                .setDefaultValue(Config.GraphicsPreset.MAXIMUM)
                .setEnumNameProvider(preset -> Component.translatable("config.ad_astranautics.preset." + preset.name().toLowerCase()))
                .setSaveConsumer(val -> selectedPreset[0] = val)
                .build());

        clientCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.custom_sky"),
                initialCustomSky)
                .setDefaultValue(true)
                .setSaveConsumer(val -> {
                    valCustomSky[0] = val;
                    editedCustomSky[0] = (val != initialCustomSky);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.vanilla_sun_moon"),
                initialVanillaSunMoon)
                .setDefaultValue(false)
                .setSaveConsumer(val -> {
                    valVanillaSunMoon[0] = val;
                    editedVanillaSunMoon[0] = (val != initialVanillaSunMoon);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.clouds"),
                initialClouds)
                .setDefaultValue(true)
                .setSaveConsumer(val -> {
                    valClouds[0] = val;
                    editedClouds[0] = (val != initialClouds);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startIntSlider(
                Component.translatable("config.ad_astranautics.option.clouds.quality"),
                initialCloudQuality, 0, 10)
                .setDefaultValue(5)
                .setSaveConsumer(val -> {
                    valCloudQuality[0] = val;
                    editedCloudQuality[0] = (val != initialCloudQuality);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.stars"),
                initialStars)
                .setDefaultValue(true)
                .setSaveConsumer(val -> {
                    valStars[0] = val;
                    editedStars[0] = (val != initialStars);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startIntSlider(
                Component.translatable("config.ad_astranautics.option.star_count"),
                initialStarCount, 100, 15000)
                .setDefaultValue(10000)
                .setSaveConsumer(val -> {
                    valStarCount[0] = val;
                    editedStarCount[0] = (val != initialStarCount);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.hyperspace"),
                initialHyperspace)
                .setDefaultValue(true)
                .setSaveConsumer(val -> {
                    valHyperspace[0] = val;
                    editedHyperspace[0] = (val != initialHyperspace);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startIntSlider(
                Component.translatable("config.ad_astranautics.option.planet_quality"),
                initialPlanetQuality, 0, 20)
                .setDefaultValue(15)
                .setSaveConsumer(val -> {
                    valPlanetQuality[0] = val;
                    editedPlanetQuality[0] = (val != initialPlanetQuality);
                })
                .build());

        clientCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.space_nebula"),
                initialSpaceNebula)
                .setDefaultValue(true)
                .setSaveConsumer(val -> {
                    valSpaceNebula[0] = val;
                    editedSpaceNebula[0] = (val != initialSpaceNebula);
                })
                .build());

        ConfigCategory serverCategory = builder.getOrCreateCategory(Component.translatable("config.ad_astranautics.category.server"));
        Requirement outsideWorldReq = () -> !inWorld;

        if (inWorld) {
            serverCategory.addEntry(entryBuilder.startTextDescription(
                    Component.translatable("config.ad_astranautics.server.locked_in_world")
                            .withStyle(ChatFormatting.GOLD))
                    .build());
        }

        serverCategory.addEntry(entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.auto_adapt_world_height"),
                initialAutoAdapt)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.ad_astranautics.option.auto_adapt_world_height.tooltip"))
                .setRequirement(outsideWorldReq)
                .setSaveConsumer(val -> valAutoAdapt[0] = val)
                .build());

        Config.PlanetHeightDefaults earthDefaults = Config.getPlanetDefaults("earth");
        int earthInitExit = valExitHeights.get("earth");
        int earthInitEntry = valEntryHeights.get("earth");

        IntegerSliderEntry earthExitEntry = entryBuilder.startIntSlider(
                Component.translatable("config.ad_astranautics.option.planet_exit_height",
                        Component.translatable("ad_astranautics.planet_scanner.planet.earth.name")),
                earthInitExit,
                Config.MIN_EXIT_HEIGHT,
                Config.MAX_EXIT_HEIGHT)
                .setDefaultValue(earthDefaults != null ? earthDefaults.defaultExit() : 3000)
                .setTextGetter(v -> Component.translatable("config.ad_astranautics.unit.blocks", v))
                .setTooltip(Component.translatable("config.ad_astranautics.option.planet_exit_height.tooltip"))
                .setRequirement(outsideWorldReq)
                .setSaveConsumer(val -> valExitHeights.put("earth", val))
                .build();
        serverCategory.addEntry(earthExitEntry);

        IntegerSliderEntry earthEntryEntry = entryBuilder.startIntSlider(
                Component.translatable("config.ad_astranautics.option.planet_entry_height",
                        Component.translatable("ad_astranautics.planet_scanner.planet.earth.name")),
                earthInitEntry,
                Config.MIN_ENTRY_HEIGHT,
                Config.MAX_ENTRY_HEIGHT)
                .setDefaultValue(earthDefaults != null ? earthDefaults.defaultEntry() : 2800)
                .setTextGetter(v -> Component.translatable("config.ad_astranautics.unit.blocks", v))
                .setTooltip(Component.translatable("config.ad_astranautics.option.planet_entry_height.tooltip"))
                .setRequirement(outsideWorldReq)
                .setErrorSupplier(v -> {
                    int exitVal = earthExitEntry.getValue();
                    if (v > exitVal - Config.MIN_ENTRY_EXIT_GAP) {
                        return Optional.of(Component.translatable("config.ad_astranautics.error.entry_above_exit", Config.MIN_ENTRY_EXIT_GAP));
                    }
                    return Optional.empty();
                })
                .setSaveConsumer(val -> valEntryHeights.put("earth", val))
                .build();
        serverCategory.addEntry(earthEntryEntry);

        BooleanListEntry useEarthScalingEntry = entryBuilder.startBooleanToggle(
                Component.translatable("config.ad_astranautics.option.use_earth_scaling"),
                initialUseEarthScaling)
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.ad_astranautics.option.use_earth_scaling.tooltip"))
                .setRequirement(outsideWorldReq)
                .setSaveConsumer(val -> valUseEarthScaling[0] = val)
                .build();
        serverCategory.addEntry(useEarthScalingEntry);

        SubCategoryBuilder otherPlanetsSub = entryBuilder.startSubCategory(
                Component.translatable("config.ad_astranautics.subcategory.other_planets"))
                .setExpanded(false)
                .setTooltip(Component.translatable("config.ad_astranautics.subcategory.other_planets.tooltip"));

        Requirement perPlanetReq = () -> !inWorld && !useEarthScalingEntry.getValue();

        for (Config.PlanetHeightDefaults defaults : Config.CONFIGURABLE_PLANETS) {
            if ("earth".equals(defaults.id())) {
                continue;
            }
            Component planetName = Component.translatable("ad_astranautics.planet_scanner.planet." + defaults.id() + ".name");

            IntegerSliderEntry planetExitSlider = entryBuilder.startIntSlider(
                    Component.translatable("config.ad_astranautics.option.planet_exit_height", planetName),
                    valExitHeights.get(defaults.id()),
                    Config.MIN_EXIT_HEIGHT,
                    Config.MAX_EXIT_HEIGHT)
                    .setDefaultValue(defaults.defaultExit())
                    .setTextGetter(v -> Component.translatable("config.ad_astranautics.unit.blocks", v))
                    .setRequirement(perPlanetReq)
                    .setTooltipSupplier(v -> buildPlanetTooltip(
                            "config.ad_astranautics.option.planet_exit_height.tooltip",
                            defaults.defaultExit(),
                            true,
                            useEarthScalingEntry.getValue(),
                            earthExitEntry.getValue(),
                            earthEntryEntry.getValue()))
                    .setSaveConsumer(val -> valExitHeights.put(defaults.id(), val))
                    .build();
            otherPlanetsSub.add(planetExitSlider);

            IntegerSliderEntry planetEntrySlider = entryBuilder.startIntSlider(
                    Component.translatable("config.ad_astranautics.option.planet_entry_height", planetName),
                    valEntryHeights.get(defaults.id()),
                    Config.MIN_ENTRY_HEIGHT,
                    Config.MAX_ENTRY_HEIGHT)
                    .setDefaultValue(defaults.defaultEntry())
                    .setTextGetter(v -> Component.translatable("config.ad_astranautics.unit.blocks", v))
                    .setRequirement(perPlanetReq)
                    .setErrorSupplier(v -> {
                        if (!useEarthScalingEntry.getValue() && v > planetExitSlider.getValue() - Config.MIN_ENTRY_EXIT_GAP) {
                            return Optional.of(Component.translatable("config.ad_astranautics.error.entry_above_exit", Config.MIN_ENTRY_EXIT_GAP));
                        }
                        return Optional.empty();
                    })
                    .setTooltipSupplier(v -> buildPlanetTooltip(
                            "config.ad_astranautics.option.planet_entry_height.tooltip",
                            defaults.defaultEntry(),
                            false,
                            useEarthScalingEntry.getValue(),
                            earthExitEntry.getValue(),
                            earthEntryEntry.getValue()))
                    .setSaveConsumer(val -> valEntryHeights.put(defaults.id(), val))
                    .build();
            otherPlanetsSub.add(planetEntrySlider);
        }

        serverCategory.addEntry(otherPlanetsSub.build());

        return builder.build();
    }

    private static Optional<Component[]> buildPlanetTooltip(
            String baseTooltipKey,
            int planetDefault,
            boolean isExit,
            boolean useEarthScaling,
            int earthExit,
            int earthEntry
    ) {
        if (!useEarthScaling) {
            return Optional.of(new Component[]{Component.translatable(baseTooltipKey)});
        }
        double scale = isExit ? (earthExit / 3000.0) : (earthEntry / 2800.0);
        int scaled = (int) Math.round(planetDefault * scale);
        return Optional.of(new Component[]{
                Component.translatable(baseTooltipKey),
                Component.translatable("config.ad_astranautics.option.scaled_preview", scaled)
                        .withStyle(ChatFormatting.AQUA)
        });
    }
}
