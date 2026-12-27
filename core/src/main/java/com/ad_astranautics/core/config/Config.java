package com.ad_astranautics.core.config;

import com.ad_astranautics.core.notice.AlphaNoticeInfo;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Config {

    public static final ClientConfig CLIENT;
    public static final ModConfigSpec CLIENT_SPEC;

    public static final CommonConfig COMMON;
    public static final ModConfigSpec COMMON_SPEC;

    public static final ServerConfig SERVER;
    public static final ModConfigSpec SERVER_SPEC;

    public static final int MIN_EXIT_HEIGHT = 900;
    public static final int MAX_EXIT_HEIGHT = 30000;
    public static final int MIN_ENTRY_HEIGHT = 700;
    public static final int MAX_ENTRY_HEIGHT = 29950;
    public static final int MIN_ENTRY_EXIT_GAP = 50;

    public record PlanetHeightDefaults(String id, int defaultExit, int defaultEntry) {}

    public static final List<PlanetHeightDefaults> CONFIGURABLE_PLANETS = List.of(
            new PlanetHeightDefaults("earth", 3000, 2800),
            new PlanetHeightDefaults("moon", 1700, 1550),
            new PlanetHeightDefaults("mars", 2400, 2200),
            new PlanetHeightDefaults("venus", 2600, 2400),
            new PlanetHeightDefaults("mercury", 1900, 1750),
            new PlanetHeightDefaults("glacio", 2800, 2600)
    );

    static {
        final Pair<ClientConfig, ModConfigSpec> clientSpecPair = new ModConfigSpec.Builder().configure(ClientConfig::new);
        CLIENT = clientSpecPair.getLeft();
        CLIENT_SPEC = clientSpecPair.getRight();

        final Pair<CommonConfig, ModConfigSpec> commonSpecPair = new ModConfigSpec.Builder().configure(CommonConfig::new);
        COMMON = commonSpecPair.getLeft();
        COMMON_SPEC = commonSpecPair.getRight();

        final Pair<ServerConfig, ModConfigSpec> serverSpecPair = new ModConfigSpec.Builder().configure(ServerConfig::new);
        SERVER = serverSpecPair.getLeft();
        SERVER_SPEC = serverSpecPair.getRight();
    }

    public enum GraphicsPreset {
        ABSURD, POTATO, MINIMAL, MEDIUM, MAXIMUM, CUSTOM
    }

    public static class ClientConfig {
        public final ModConfigSpec.EnumValue<GraphicsPreset> graphicsPreset;
        public final ModConfigSpec.BooleanValue enableVolumetricClouds;
        public final ModConfigSpec.IntValue volumetricCloudQuality;
        public final ModConfigSpec.BooleanValue enableStars;
        public final ModConfigSpec.IntValue starCount;
        public final ModConfigSpec.BooleanValue enableHyperspace;
        public final ModConfigSpec.IntValue planetProceduralQuality;
        public final ModConfigSpec.BooleanValue enableSpaceNebula;
        public final ModConfigSpec.BooleanValue enableCustomSky;
        public final ModConfigSpec.BooleanValue useVanillaSunAndMoon;
        public final ModConfigSpec.BooleanValue alphaNoticeShown;
        public final ModConfigSpec.ConfigValue<String> seenNoticeVersion;
        public final ModConfigSpec.BooleanValue hideUpdatePopup;

        ClientConfig(ModConfigSpec.Builder builder) {
            builder.push("Visuals");

            graphicsPreset = builder
                    .comment("Global graphics preset. ABSURD disables shaders for 2D graphics.")
                    .translation("config.ad_astranautics.option.preset")
                    .defineEnum("graphicsPreset", GraphicsPreset.MAXIMUM);

            enableVolumetricClouds = builder
                    .comment("Enable cloud layer on 3D planet cubes")
                    .translation("config.ad_astranautics.option.clouds")
                    .define("enableVolumetricClouds", true);

            volumetricCloudQuality = builder
                    .comment("3D planet cloud quality (0 disables, 1-10 controls detail, resolution, and update rate)")
                    .translation("config.ad_astranautics.option.clouds.quality")
                    .defineInRange("volumetricCloudQuality", 5, 0, 10);

            enableStars = builder
                    .comment("Enable 3D starfield")
                    .translation("config.ad_astranautics.option.stars")
                    .define("enableStars", true);

            starCount = builder
                    .comment("Number of stars to render")
                    .translation("config.ad_astranautics.option.star_count")
                    .defineInRange("starCount", 10000, 100, 15000);

            enableHyperspace = builder
                    .comment("Enable hyperspace warp lines and FOV stretch")
                    .translation("config.ad_astranautics.option.hyperspace")
                    .define("enableHyperspace", true);

            planetProceduralQuality = builder
                    .comment("Procedural planet rendering quality (raymarching octaves)")
                    .translation("config.ad_astranautics.option.planet_quality")
                    .defineInRange("planetProceduralQuality", 15, 0, 20);

            enableSpaceNebula = builder
                    .comment("Enable procedural space nebula and Milky Way shader")
                    .translation("config.ad_astranautics.option.space_nebula")
                    .define("enableSpaceNebula", true);

            enableCustomSky = builder
                    .comment("Enable custom shader sky on planets (disable to show vanilla/base planet sky)")
                    .translation("config.ad_astranautics.option.custom_sky")
                    .define("enableCustomSky", true);

            useVanillaSunAndMoon = builder
                    .comment("Use vanilla Minecraft sun and moon instead of custom planet sky sun/moon")
                    .translation("config.ad_astranautics.option.vanilla_sun_moon")
                    .define("useVanillaSunAndMoon", false);

            builder.pop();

            builder.push("Notifications");
            alphaNoticeShown = builder
                    .comment("Whether the beta hologram notice has been shown on startup")
                    .define("alphaNoticeShown", false);
            seenNoticeVersion = builder
                    .comment("Last mod version acknowledged in Gloria's notification screen")
                    .define("seenNoticeVersion", "");
            hideUpdatePopup = builder
                    .comment("Hide automatic update notification popup in Gloria's screen")
                    .define("hideUpdatePopup", false);
            builder.pop();
        }
    }

    public static class CommonConfig {
        public final ModConfigSpec.BooleanValue autoAdaptWorldHeight;
        public final ModConfigSpec.BooleanValue useEarthScalingForOtherPlanets;
        public final Map<String, ModConfigSpec.IntValue> planetExitHeights = new LinkedHashMap<>();
        public final Map<String, ModConfigSpec.IntValue> planetEntryHeights = new LinkedHashMap<>();

        CommonConfig(ModConfigSpec.Builder builder) {
            builder.push("SpaceTransitions");

            autoAdaptWorldHeight = builder
                    .comment("Automatically shift space transition heights upward if a planet dimension has a non-standard build height (> 320) and you have not customized transition heights.")
                    .define("autoAdaptWorldHeight", true);

            useEarthScalingForOtherPlanets = builder
                    .comment("If true, other planets (Moon, Mars, Venus, Mercury, Glacio) scale proportionally from Earth's configured exit and entry heights while preserving their relative altitude differences.")
                    .define("useEarthScalingForOtherPlanets", true);

            for (PlanetHeightDefaults defaults : CONFIGURABLE_PLANETS) {
                planetExitHeights.put(defaults.id(), builder
                        .comment("Altitude Y in " + defaults.id() + " at which players and ships transition to space.")
                        .defineInRange(defaults.id() + "ExitHeight", defaults.defaultExit(), MIN_EXIT_HEIGHT, MAX_EXIT_HEIGHT));
                planetEntryHeights.put(defaults.id(), builder
                        .comment("Altitude Y in " + defaults.id() + " at which ships/players arrive when descending from space.")
                        .defineInRange(defaults.id() + "EntryHeight", defaults.defaultEntry(), MIN_ENTRY_HEIGHT, MAX_ENTRY_HEIGHT));
            }

            builder.pop();
        }
    }

    public static class ServerConfig {
        public final ModConfigSpec.BooleanValue useLocalShipGravityDirection;
        public final ModConfigSpec.BooleanValue movementGuard;
        public final ModConfigSpec.DoubleValue spaceLinearDrag;
        public final ModConfigSpec.DoubleValue spaceAngularDamping;
        public final ModConfigSpec.DoubleValue spaceDragMassExponent;
        public final ModConfigSpec.DoubleValue spaceDragReferenceSpeed;
        public final ModConfigSpec.DoubleValue spaceDragSpeedExponent;
        public final ModConfigSpec.BooleanValue engineConstantForceThrust;
        public final ModConfigSpec.DoubleValue engineReferenceMass;
        public final ModConfigSpec.DoubleValue engineMaxAcceleration;
        public final ModConfigSpec.DoubleValue engineTorqueMultiplier;
        public final ModConfigSpec.DoubleValue engineTier1SpaceCruiseSpeed;
        public final ModConfigSpec.DoubleValue earthAeroDrag;

        ServerConfig(ModConfigSpec.Builder builder) {
            builder.push("Mechanics");

            useLocalShipGravityDirection = builder
                    .comment("If true, artificial gravity pulls towards the ship's local floor even when flipped/tilted. If false, pulls straight down globally.")
                    .define("useLocalShipGravityDirection", false);
            movementGuard = builder
                    .comment("If true, the server checks the positions players report in space and aboard ships (MovementWarden): "
                            + "no boarding ships from afar, no teleporting through space, no walking through hulls. "
                            + "Minecraft's own movement checks cannot be used there and are switched off.")
                    .define("movementGuard", true);

            spaceLinearDrag = builder
                    .comment("Baseline linear velocity damping per second in ad_astranautics:space for a ship of engineReferenceMass (80 blocks). "
                            + "Scaled down for heavier ships via (engineReferenceMass / mass) ^ spaceDragMassExponent, so megaships coast far longer than small rafts. "
                            + "Set 0.0 for pure Newtonian zero-drag flight.")
                    .defineInRange("spaceLinearDrag", 0.03, 0.0, 2.0);
            spaceAngularDamping = builder
                    .comment("Baseline angular spin damping per second in ad_astranautics:space for a ship of engineReferenceMass "
                            + "(scaled mildly with mass so heavy ships still settle smoothly instead of spinning endlessly).")
                    .defineInRange("spaceAngularDamping", 0.09, 0.0, 5.0);
            spaceDragMassExponent = builder
                    .comment("Exponent p for mass-dependent space braking: damping scales by (engineReferenceMass / mass)^p. "
                            + "0.40 lets light ~10-80 block craft settle smoothly while a 50,000-block megaship preserves colossal momentum. "
                            + "Set 0.0 to apply identical damping regardless of mass.")
                    .defineInRange("spaceDragMassExponent", 0.40, 0.0, 1.5);
            spaceDragReferenceSpeed = builder
                    .comment("Characteristic speed (b/s) around which cosmic drag smoothly tapers down via 1 / (1 + (speed / spaceDragReferenceSpeed)^spaceDragSpeedExponent), "
                            + "preventing violent deceleration at extreme speeds like 1,000-100,000+ b/s.")
                    .defineInRange("spaceDragReferenceSpeed", 100.0, 10.0, 10000.0);
            spaceDragSpeedExponent = builder
                    .comment("Smooth speed-falloff exponent q in 1 / (1 + (speed / spaceDragReferenceSpeed)^q) with no hard speed cutoffs. "
                            + "0.75 preserves extreme cruising velocity (e.g. 100,000 b/s glides instead of slamming down) while docking speeds still settle smoothly; "
                            + "1.0 caps high-speed deceleration to a constant ceiling; 0.0 disables speed falloff.")
                    .defineInRange("spaceDragSpeedExponent", 0.75, 0.0, 1.5);

            engineConstantForceThrust = builder
                    .comment("If true, each Steel Engine applies constant force (calibrated to engineReferenceMass) "
                            + "so heavier ships accelerate and turn more slowly than light craft. If false, acceleration ignores ship mass.")
                    .define("engineConstantForceThrust", true);
            engineReferenceMass = builder
                    .comment("Ship mass (in standard 1.0-mass blocks) at which constant-force Steel Engine thrust matches baseline acceleration (15..50 b/s^2).")
                    .defineInRange("engineReferenceMass", 80.0, 1.0, 100000.0);
            engineMaxAcceleration = builder
                    .comment("Maximum linear acceleration (b/s^2) a single Steel Engine can apply to very light craft in constant-force mode.")
                    .defineInRange("engineMaxAcceleration", 75.0, 5.0, 500.0);
            engineTorqueMultiplier = builder
                    .comment("Scale factor on rotational torque (lever arm x thrust) from off-center Steel Engines. "
                            + "0.25 gives smooth steering on small ships without instant spinout; 1.0 applies full unscaled lever-arm torque.")
                    .defineInRange("engineTorqueMultiplier", 0.25, 0.0, 5.0);
            engineTier1SpaceCruiseSpeed = builder
                    .comment("Reference cruising speed (b/s) for a single Tier-1 Steel Engine in space vacuum (multiple engines stack higher).")
                    .defineInRange("engineTier1SpaceCruiseSpeed", 3000.0, 200.0, 300000.0);
            earthAeroDrag = builder
                    .comment("Quadratic aerodynamic drag coefficient at Earth sea level (1.0 atm) for reference ship mass, giving 1 turbine ~200 b/s equilibrium while allowing multiple turbines to exceed it.")
                    .defineInRange("earthAeroDrag", 0.0008, 0.0, 0.05);

            builder.pop();
        }
    }

    public static GraphicsPreset getPreset() { return CLIENT.graphicsPreset.get(); }
    public static void setPreset(GraphicsPreset preset) { CLIENT.graphicsPreset.set(preset); }

    public static boolean isCloudsEnabled() { return CLIENT.enableVolumetricClouds.get(); }
    public static int getCloudQuality() { return CLIENT.volumetricCloudQuality.get(); }

    public static boolean isStarsEnabled() { return CLIENT.enableStars.get(); }
    public static int getStarCount() { return CLIENT.starCount.get(); }
    public static boolean isHyperspaceEnabled() { return CLIENT.enableHyperspace.get(); }

    public static int getPlanetQuality() { return CLIENT.planetProceduralQuality.get(); }
    public static boolean isSpaceNebulaEnabled() { return CLIENT.enableSpaceNebula.get(); }
    public static boolean isCustomSkyEnabled() { return CLIENT.enableCustomSky.get(); }
    public static boolean isVanillaSunMoonEnabled() { return CLIENT.useVanillaSunAndMoon.get(); }

    private static <T> T serverValue(ModConfigSpec.ConfigValue<T> value, T fallback) {
        return SERVER_SPEC.isLoaded() ? value.get() : fallback;
    }

    private static <T> T commonValue(ModConfigSpec.ConfigValue<T> value, T fallback) {
        return COMMON_SPEC.isLoaded() ? value.get() : fallback;
    }

    @Nullable
    public static PlanetHeightDefaults getPlanetDefaults(String planetId) {
        if (planetId == null) return null;
        for (PlanetHeightDefaults d : CONFIGURABLE_PLANETS) {
            if (d.id().equals(planetId)) return d;
        }
        return null;
    }

    public static boolean isAutoAdaptWorldHeightEnabled() {
        return commonValue(COMMON.autoAdaptWorldHeight, true);
    }

    public static boolean isUseEarthScalingForOtherPlanets() {
        return commonValue(COMMON.useEarthScalingForOtherPlanets, true);
    }

    public static int getConfiguredExitHeight(String planetId, int fallback) {
        ModConfigSpec.IntValue val = COMMON.planetExitHeights.get(planetId);
        return val != null ? commonValue(val, fallback) : fallback;
    }

    public static int getConfiguredEntryHeight(String planetId, int fallback) {
        ModConfigSpec.IntValue val = COMMON.planetEntryHeights.get(planetId);
        return val != null ? commonValue(val, fallback) : fallback;
    }

    public static boolean isEarthHeightCustomized() {
        PlanetHeightDefaults earth = getPlanetDefaults("earth");
        if (earth == null) return false;
        return getConfiguredExitHeight("earth", earth.defaultExit()) != earth.defaultExit()
                || getConfiguredEntryHeight("earth", earth.defaultEntry()) != earth.defaultEntry();
    }

    public static boolean isPlanetHeightCustomized(String planetId) {
        PlanetHeightDefaults defaults = getPlanetDefaults(planetId);
        if (defaults == null) return false;
        return getConfiguredExitHeight(planetId, defaults.defaultExit()) != defaults.defaultExit()
                || getConfiguredEntryHeight(planetId, defaults.defaultEntry()) != defaults.defaultEntry();
    }

    public static boolean isLocalShipGravityDirectionEnabled() { return serverValue(SERVER.useLocalShipGravityDirection, false); }
    public static boolean isMovementGuardEnabled() { return serverValue(SERVER.movementGuard, true); }
    public static double getSpaceLinearDrag() { return serverValue(SERVER.spaceLinearDrag, 0.03); }
    public static double getSpaceAngularDamping() { return serverValue(SERVER.spaceAngularDamping, 0.09); }
    public static double getSpaceDragMassExponent() { return serverValue(SERVER.spaceDragMassExponent, 0.40); }
    public static double getSpaceDragReferenceSpeed() { return serverValue(SERVER.spaceDragReferenceSpeed, 100.0); }
    public static double getSpaceDragSpeedExponent() { return serverValue(SERVER.spaceDragSpeedExponent, 0.75); }
    public static boolean isEngineConstantForceThrust() { return serverValue(SERVER.engineConstantForceThrust, true); }
    public static double getEngineReferenceMass() { return serverValue(SERVER.engineReferenceMass, 80.0); }
    public static double getEngineMaxAcceleration() { return serverValue(SERVER.engineMaxAcceleration, 75.0); }
    public static double getEngineTorqueMultiplier() { return serverValue(SERVER.engineTorqueMultiplier, 0.25); }
    public static double getEngineSpaceMaxSpeed() { return serverValue(SERVER.engineTier1SpaceCruiseSpeed, 3000.0); }
    public static double getEarthAeroDrag() { return serverValue(SERVER.earthAeroDrag, 0.0008); }

    public static void applyPreset(GraphicsPreset preset) {
        setPreset(preset);
        switch (preset) {
            case ABSURD:
                CLIENT.enableVolumetricClouds.set(false);
                CLIENT.volumetricCloudQuality.set(0);
                CLIENT.enableStars.set(false);
                CLIENT.enableHyperspace.set(false);
                CLIENT.planetProceduralQuality.set(0);
                CLIENT.starCount.set(500);
                CLIENT.enableSpaceNebula.set(false);
                break;
            case POTATO:
                CLIENT.enableVolumetricClouds.set(false);
                CLIENT.volumetricCloudQuality.set(1);
                CLIENT.enableStars.set(false);
                CLIENT.enableHyperspace.set(true);
                CLIENT.planetProceduralQuality.set(1);
                CLIENT.starCount.set(1000);
                CLIENT.enableSpaceNebula.set(false);
                break;
            case MINIMAL:
                CLIENT.enableVolumetricClouds.set(false);
                CLIENT.volumetricCloudQuality.set(3);
                CLIENT.enableStars.set(true);
                CLIENT.enableHyperspace.set(true);
                CLIENT.planetProceduralQuality.set(5);
                CLIENT.starCount.set(2500);
                CLIENT.enableSpaceNebula.set(true);
                break;
            case MEDIUM:
                CLIENT.enableVolumetricClouds.set(true);
                CLIENT.volumetricCloudQuality.set(5);
                CLIENT.enableStars.set(true);
                CLIENT.enableHyperspace.set(true);
                CLIENT.planetProceduralQuality.set(10);
                CLIENT.starCount.set(7000);
                CLIENT.enableSpaceNebula.set(true);
                break;
            case MAXIMUM:
                CLIENT.enableVolumetricClouds.set(true);
                CLIENT.volumetricCloudQuality.set(8);
                CLIENT.enableStars.set(true);
                CLIENT.enableHyperspace.set(true);
                CLIENT.planetProceduralQuality.set(15);
                CLIENT.starCount.set(10000);
                CLIENT.enableSpaceNebula.set(true);
                break;
            case CUSTOM:
                break;
        }
    }

    public static boolean isAlphaNoticeShown() {
        return CLIENT_SPEC.isLoaded() && CLIENT.alphaNoticeShown.get();
    }

    public static String getSeenNoticeVersion() {
        return CLIENT_SPEC.isLoaded() ? CLIENT.seenNoticeVersion.get() : "";
    }

    public static boolean hasUnseenNoticeVersion() {
        return hasUnseenNoticeVersion(AlphaNoticeInfo.getCurrentModVersion());
    }

    public static boolean hasUnseenNoticeVersion(String currentVersion) {
        return CLIENT_SPEC.isLoaded()
                && (!CLIENT.alphaNoticeShown.get() || !currentVersion.equals(CLIENT.seenNoticeVersion.get()));
    }

    public static void markAlphaNoticeShown() {
        markAlphaNoticeShown(AlphaNoticeInfo.getCurrentModVersion());
    }

    public static void markAlphaNoticeShown(@Nullable String version) {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        boolean changed = false;
        if (!CLIENT.alphaNoticeShown.get()) {
            CLIENT.alphaNoticeShown.set(true);
            changed = true;
        }
        if (version != null && !version.equals(CLIENT.seenNoticeVersion.get())) {
            CLIENT.seenNoticeVersion.set(version);
            changed = true;
        }
        if (changed) {
            CLIENT_SPEC.save();
        }
    }

    public static boolean isUpdatePopupDisabled() {
        return CLIENT_SPEC.isLoaded() && CLIENT.hideUpdatePopup.get();
    }

    public static void setUpdatePopupDisabled(boolean disabled) {
        if (!CLIENT_SPEC.isLoaded()) {
            return;
        }
        if (CLIENT.hideUpdatePopup.get() != disabled) {
            CLIENT.hideUpdatePopup.set(disabled);
            CLIENT_SPEC.save();
        }
    }
}
