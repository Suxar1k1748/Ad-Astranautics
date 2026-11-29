package com.ad_astranautics.content.client;

import com.ad_astranautics.core.config.Config;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ConfigMenuScreen {

    public static Screen createScreen(Screen parent) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("config.ad_astranautics.title"));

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

        return builder.build();
    }
}
