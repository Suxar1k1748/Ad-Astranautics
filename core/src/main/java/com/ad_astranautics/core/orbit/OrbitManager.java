package com.ad_astranautics.core.orbit;

import com.ad_astranautics.core.config.Config;
import it.unimi.dsi.fastutil.HashCommon;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class OrbitManager {

    public static final int STANDARD_MAX_BUILD_HEIGHT = 320;
    public static final double STANDARD_VISUAL_START_Y = 480.0;

    private static volatile double virtualOrbitTime = 0.0;
    private static volatile double speedMultiplier = 1.0;
    private static volatile int visualSeed = 0;

    private static volatile double renderOrbitTime = 0.0;
    private static volatile long lastRenderClockNanos = 0L;
    private static volatile boolean renderTimeInitialized = false;

    private static final Object CLOSEST_PLANET_LOCK = new Object();
    private static double closestPlanetDistance = 999999.0;
    private static String closestPlanetName = "earth";
    
    private static double lastCx = Double.NaN, lastCy = Double.NaN, lastCz = Double.NaN;

    public record PlanetTransform(double x, double z, double rot) {}

    public static class Planet {
        public final String name;
        public final double baseX;
        public final double baseZ;
        public final double orbitRadius;
        public final double initialAngle;
        public final double omega;
        private volatile double effectiveInitialAngle;
        public final double dayLength; 
        public final double surfaceY;
        public final double collisionRadius;
        public final String parentName; 
        public final String dimensionName;
        public final boolean isStar;
        public final boolean isTidallyLocked;
        public final double tilt;
        public final double yaw;
        public final double roll;
        public final double defaultExitHeight;
        public final double defaultEntryHeight;
        public volatile double exitHeight;
        public volatile double entryHeight;
        public volatile double visualStartY;
        public volatile int maxBuildHeight;

        private volatile PlanetTransform transform = new PlanetTransform(0.0, 0.0, 0.0);
        public volatile double x, y, z, rot;

        public Planet(String name, double staticX, double staticY, double staticZ, double collisionRadius, double dayLength, String dimensionName, double tilt, double yaw, double roll, double exitHeight, double entryHeight) {
            this.name = name;
            this.baseX = staticX;
            this.baseZ = staticZ;
            this.orbitRadius = 0;
            this.initialAngle = 0;
            this.effectiveInitialAngle = 0;
            this.omega = 0;
            this.dayLength = dayLength;
            this.surfaceY = staticY;
            this.y = staticY;
            this.collisionRadius = collisionRadius;
            this.parentName = null;
            this.dimensionName = dimensionName;
            this.isStar = (dimensionName == null);
            this.isTidallyLocked = (dayLength == -1.0);
            this.tilt = tilt;
            this.yaw = yaw;
            this.roll = roll;
            this.defaultExitHeight = exitHeight;
            this.defaultEntryHeight = entryHeight;
            this.exitHeight = exitHeight;
            this.entryHeight = entryHeight;
            this.visualStartY = STANDARD_VISUAL_START_Y;
            this.maxBuildHeight = STANDARD_MAX_BUILD_HEIGHT;
            
            setTransform(new PlanetTransform(staticX, staticZ, 0.0));
        }

        public Planet(String name, double staticX, double staticY, double staticZ, double collisionRadius, double dayLength, String dimensionName, double tilt, double yaw, double roll) {
            this(name, staticX, staticY, staticZ, collisionRadius, dayLength, dimensionName, tilt, yaw, roll, 2000.0, 1800.0);
        }

        public Planet(String name, double orbitRadius, double initialAngle, double omega, double dayLength, double surfaceY, double collisionRadius, String parentName, String dimensionName, double tilt, double yaw, double roll, double exitHeight, double entryHeight) {
            this.name = name;
            this.baseX = 0;
            this.baseZ = 0;
            this.orbitRadius = orbitRadius;
            this.initialAngle = initialAngle;
            this.effectiveInitialAngle = initialAngle;
            this.omega = omega;
            this.dayLength = dayLength;
            this.surfaceY = surfaceY;
            this.y = surfaceY;
            this.collisionRadius = collisionRadius;
            this.parentName = parentName;
            this.dimensionName = dimensionName;
            this.isStar = (dimensionName == null);
            this.isTidallyLocked = (dayLength == -1.0);
            this.tilt = tilt;
            this.yaw = yaw;
            this.roll = roll;
            this.defaultExitHeight = exitHeight;
            this.defaultEntryHeight = entryHeight;
            this.exitHeight = exitHeight;
            this.entryHeight = entryHeight;
            this.visualStartY = STANDARD_VISUAL_START_Y;
            this.maxBuildHeight = STANDARD_MAX_BUILD_HEIGHT;
        }

        public Planet(String name, double orbitRadius, double initialAngle, double omega, double dayLength, double surfaceY, double collisionRadius, String parentName, String dimensionName, double tilt, double yaw, double roll) {
            this(name, orbitRadius, initialAngle, omega, dayLength, surfaceY, collisionRadius, parentName, dimensionName, tilt, yaw, roll, 2000.0, 1800.0);
        }

        public Planet(String name, double orbitRadius, double initialAngle, double omega, double dayLength, double surfaceY, double collisionRadius, String parentName, String dimensionName) {
            this(name, orbitRadius, initialAngle, omega, dayLength, surfaceY, collisionRadius, parentName, dimensionName, 0.0, 0.0, 0.0);
        }

        public Planet(String name, double staticX, double staticZ, String dimensionName) {
            this(name, staticX, 0.0, staticZ, 0.0, 0.0, dimensionName, 0.0, 0.0, 0.0);
        }

        public double getEffectiveInitialAngle() {
            return this.effectiveInitialAngle;
        }

        private void updateEffectiveInitialAngle(int seed) {
            if (this.orbitRadius > 0.0) {
                this.effectiveInitialAngle = this.initialAngle + seededAngleOffset(this.name, seed);
            } else {
                this.effectiveInitialAngle = this.initialAngle;
            }
        }

        public PlanetTransform getTransform() {
            return this.transform;
        }

        public void setTransform(PlanetTransform t) {
            this.transform = t;
            this.x = t.x();
            this.y = this.surfaceY;
            this.z = t.z();
            this.rot = t.rot();
        }
    }

    private static final Map<String, Planet> PLANETS = new LinkedHashMap<>();

    static {
        PLANETS.put("sun", new Planet("sun", 0.0, 0.0, 0.0, 320000.0, 0.0, null, 7.0, 0.0, 0.0, 10000.0, 10000.0));
        // синее солнце и гласио унесены далеко от желтого, но с запасом до мягкой границы космоса 20M
        PLANETS.put("blue_sun", new Planet("blue_sun", 14_400_000.0, 2_550_000.0, 14_400_000.0, 400000.0, 0.0, null, 12.0, 15.0, 0.0, 10000.0, 10000.0));

        // орбиты замедлены в 8 раз (~3.05 бл/с у Земли): планеты заметно движутся, а в SOI игрок и корабли летят вместе с ними
        final double realHourTicks = 72_000.0;
        final double orbitSlowdown = 8.0;
        final double earthYearTicks = 672.0 * orbitSlowdown * realHourTicks;
        PLANETS.put("mercury", new Planet("mercury", 2_180_000.0, 0.0, (2.0 * Math.PI) / (162.0 * orbitSlowdown * realHourTicks), 144000.0, 600.0, 6000.0, "sun", "ad_astra:mercury", 2.0, 20.0, 0.0, 1900.0, 1750.0));
        PLANETS.put("venus", new Planet("venus", 5_400_000.0, 0.0, (2.0 * Math.PI) / (414.0 * orbitSlowdown * realHourTicks), 192000.0, -900.0, 14000.0, "sun", "ad_astra:venus", -5.0, 30.0, 2.0, 2600.0, 2400.0));
        PLANETS.put("earth", new Planet("earth", 9_400_000.0, 0.0, (2.0 * Math.PI) / earthYearTicks, 48000.0, 300.0, 16000.0, "sun", "minecraft:overworld", 16.0, 25.0, 5.0, 3000.0, 2800.0));
        PLANETS.put("moon", new Planet("moon", 670_000.0, 0.0, (2.0 * Math.PI) / (54.0 * orbitSlowdown * realHourTicks), -1.0, 1050.0, 5000.0, "earth", "ad_astra:moon", 14.0, 15.0, 0.0, 1700.0, 1550.0));
        PLANETS.put("mars", new Planet("mars", 15_300_000.0, 0.0, (2.0 * Math.PI) / (1264.0 * orbitSlowdown * realHourTicks), 49200.0, 1500.0, 9000.0, "sun", "ad_astra:mars", 25.0, -20.0, -4.0, 2400.0, 2200.0));

        PLANETS.put("glacio", new Planet("glacio", 1_750_000.0, 0.0, (2.0 * Math.PI) / (128.0 * orbitSlowdown * realHourTicks), 28800.0, 2_550_000.0, 13000.0, "blue_sun", "ad_astra:glacio", 35.0, 40.0, 8.0, 2800.0, 2600.0));

        recomputeSeededAngles();
        resetResolvedHeights();
        updateCachesSync();
    }

    public record ResolvedHeights(double exitHeight, double entryHeight, double visualStartY, int maxBuildHeight, boolean adjustedForWorld, double rawExitHeight, double rawEntryHeight) {}
    public record HeightWarning(
            String planetName,
            int configuredExit,
            int maxBuildHeight,
            int minRecommendedExit,
            int minRecommendedEntry,
            int autoAdaptedExit,
            int autoAdaptedEntry
    ) {}

    public enum PreJoinHeightDecision {
        AUTO_ADJUST,
        CONTINUE,
        CANCEL
    }

    public record PendingServerHeightGate(
            List<HeightWarning> warnings,
            CompletableFuture<PreJoinHeightDecision> decisionFuture
    ) {}

    private static volatile List<HeightWarning> heightWarnings = List.of();
    @Nullable
    private static volatile Component pendingPreJoinChatMessage = null;
    private static volatile boolean sessionAutoAdjustDatapackOverride = false;
    private static volatile boolean sessionIgnoreHeightClamp = false;
    private static volatile boolean preJoinHeightCheckHandled = false;
    private static volatile Map<String, Integer> handledMaxBuildHeights = Map.of();
    private static volatile boolean suppressLogoutPreJoinClear = false;
    @Nullable
    private static volatile PendingServerHeightGate pendingServerHeightGate = null;

    public static ResolvedHeights computeResolvedHeights(
            String planetName,
            double defaultExit,
            double defaultEntry,
            int maxBuildHeight,
            boolean autoAdaptWorldHeight,
            boolean useEarthScaling,
            int earthConfigExit,
            int earthConfigEntry,
            int planetConfigExit,
            int planetConfigEntry,
            @Nullable PlanetTransitionReloader.TransitionOverride datapackOverride
    ) {
        final double earthDefaultExit = 3000.0;
        final double earthDefaultEntry = 2800.0;
        boolean earthCustomized = (earthConfigExit != (int) earthDefaultExit) || (earthConfigEntry != (int) earthDefaultEntry);
        boolean planetCustomized = (planetConfigExit != (int) defaultExit) || (planetConfigEntry != (int) defaultEntry);

        double rawExit;
        double rawEntry;
        if ("earth".equals(planetName) && earthCustomized) {
            rawExit = earthConfigExit;
            rawEntry = earthConfigEntry;
        } else if (!"earth".equals(planetName) && !useEarthScaling && planetCustomized) {
            rawExit = planetConfigExit;
            rawEntry = planetConfigEntry;
        } else if (!"earth".equals(planetName) && useEarthScaling && earthCustomized) {
            double exitScale = earthConfigExit / earthDefaultExit;
            double entryScale = earthConfigEntry / earthDefaultEntry;
            rawExit = Math.round(defaultExit * exitScale);
            rawEntry = Math.round(defaultEntry * entryScale);
        } else if (datapackOverride != null) {
            rawExit = datapackOverride.exitHeight() != null ? datapackOverride.exitHeight() : defaultExit;
            if (datapackOverride.entryHeight() != null) {
                rawEntry = datapackOverride.entryHeight();
            } else if (datapackOverride.exitHeight() != null) {
                double defaultGap = Math.max(Config.MIN_ENTRY_EXIT_GAP, defaultExit - defaultEntry);
                rawEntry = Math.max(STANDARD_VISUAL_START_Y + 200.0, rawExit - defaultGap);
            } else {
                rawEntry = defaultEntry;
            }
        } else if (autoAdaptWorldHeight && maxBuildHeight > STANDARD_MAX_BUILD_HEIGHT) {
            double extraTop = maxBuildHeight - STANDARD_MAX_BUILD_HEIGHT;
            rawExit = defaultExit + extraTop;
            rawEntry = defaultEntry + extraTop;
        } else {
            rawExit = defaultExit;
            rawEntry = defaultEntry;
        }

        double minStartFromWorld = Math.max(STANDARD_VISUAL_START_Y, maxBuildHeight + 160.0);
        double minEntry = Math.max(minStartFromWorld + 200.0, maxBuildHeight + 128.0);
        double minExit = Math.max(minStartFromWorld + 400.0, maxBuildHeight + 256.0);
        boolean scaledFromValidEarth = !"earth".equals(planetName)
                && useEarthScaling
                && earthCustomized
                && maxBuildHeight <= STANDARD_MAX_BUILD_HEIGHT
                && earthConfigExit >= 880
                && earthConfigEntry >= 680;
        boolean adjustedForWorld = !scaledFromValidEarth && (rawExit < minExit || rawEntry < minEntry);
        double finalExit = Math.max(minExit, rawExit);
        double finalEntry = Mth.clamp(rawEntry, minEntry, finalExit - Config.MIN_ENTRY_EXIT_GAP);
        double atmosphericSpan = Math.max(400.0, defaultEntry - STANDARD_VISUAL_START_Y);
        double visualStartY = Math.max(minStartFromWorld, finalEntry - atmosphericSpan);
        return new ResolvedHeights(finalExit, finalEntry, visualStartY, maxBuildHeight, adjustedForWorld, rawExit, rawEntry);
    }

    public static void recomputeResolvedHeights(@Nullable MinecraftServer server) {
        boolean autoAdapt = Config.isAutoAdaptWorldHeightEnabled();
        boolean useEarthScaling = Config.isUseEarthScalingForOtherPlanets();
        int earthExit = Config.getConfiguredExitHeight("earth", 3000);
        int earthEntry = Config.getConfiguredEntryHeight("earth", 2800);

        List<HeightWarning> warnings = new ArrayList<>();
        for (Planet p : PLANETS.values()) {
            if (p.isStar || p.dimensionName == null) {
                continue;
            }
            int maxBuildHeight = resolveMaxBuildHeight(server, p.dimensionName);
            int planetCfgExit = Config.getConfiguredExitHeight(p.name, (int) Math.round(p.defaultExitHeight));
            int planetCfgEntry = Config.getConfiguredEntryHeight(p.name, (int) Math.round(p.defaultEntryHeight));
            PlanetTransitionReloader.TransitionOverride datapack = PlanetTransitionReloader.getOverride(p.name);

            ResolvedHeights resolved = computeResolvedHeights(
                    p.name,
                    p.defaultExitHeight,
                    p.defaultEntryHeight,
                    maxBuildHeight,
                    autoAdapt,
                    useEarthScaling,
                    earthExit,
                    earthEntry,
                    planetCfgExit,
                    planetCfgEntry,
                    datapack
            );
            p.exitHeight = resolved.exitHeight();
            p.entryHeight = resolved.entryHeight();
            p.visualStartY = resolved.visualStartY();
            p.maxBuildHeight = resolved.maxBuildHeight();
            if (resolved.adjustedForWorld()) {
                double minStartFromWorld = Math.max(STANDARD_VISUAL_START_Y, maxBuildHeight + 160.0);
                double minEntry = Math.max(minStartFromWorld + 200.0, maxBuildHeight + 128.0);
                double minExit = Math.max(minStartFromWorld + 400.0, maxBuildHeight + 256.0);
                double extraTop = Math.max(0.0, maxBuildHeight - STANDARD_MAX_BUILD_HEIGHT);
                int autoExit = (int) Math.round(Math.max(minExit, p.defaultExitHeight + extraTop));
                int autoEntry = (int) Math.round(Mth.clamp(p.defaultEntryHeight + extraTop, minEntry, autoExit - Config.MIN_ENTRY_EXIT_GAP));
                if (sessionAutoAdjustDatapackOverride) {
                    p.exitHeight = autoExit;
                    p.entryHeight = autoEntry;
                    double atmosphericSpan = Math.max(400.0, p.defaultEntryHeight - STANDARD_VISUAL_START_Y);
                    p.visualStartY = Math.max(minStartFromWorld, p.entryHeight - atmosphericSpan);
                } else if (sessionIgnoreHeightClamp) {
                    double rawExit = resolved.rawExitHeight();
                    double rawEntry = Math.min(resolved.rawEntryHeight(), rawExit - Config.MIN_ENTRY_EXIT_GAP);
                    double atmosphericSpan = Math.max(400.0, p.defaultEntryHeight - STANDARD_VISUAL_START_Y);
                    p.exitHeight = rawExit;
                    p.entryHeight = rawEntry;
                    p.visualStartY = Math.max(0.0, Math.min(Math.max(STANDARD_VISUAL_START_Y, rawEntry - atmosphericSpan), rawEntry - 200.0));
                } else {
                    warnings.add(new HeightWarning(
                            p.name,
                            (int) Math.round(resolved.rawExitHeight()),
                            maxBuildHeight,
                            (int) Math.round(minExit),
                            (int) Math.round(minEntry),
                            autoExit,
                            autoEntry
                    ));
                }
            }
        }
        heightWarnings = warnings.isEmpty() ? List.of() : List.copyOf(warnings);
    }

    public static List<HeightWarning> getHeightWarnings() {
        return heightWarnings;
    }

    public static List<HeightWarning> evaluateWarningsForStems(@Nullable Registry<LevelStem> stems) {
        return evaluateWarningsForWorld(stems, null);
    }

    public static List<HeightWarning> evaluateWarningsForWorld(
            @Nullable Registry<LevelStem> stems,
            @Nullable net.minecraft.server.packs.resources.ResourceManager resourceManager
    ) {
        boolean autoAdapt = Config.isAutoAdaptWorldHeightEnabled();
        boolean useEarthScaling = Config.isUseEarthScalingForOtherPlanets();
        int earthExit = Config.getConfiguredExitHeight("earth", 3000);
        int earthEntry = Config.getConfiguredEntryHeight("earth", 2800);
        Map<String, PlanetTransitionReloader.TransitionOverride> packOverrides =
                PlanetTransitionReloader.readOverridesFromResourceManager(resourceManager);

        List<HeightWarning> warnings = new ArrayList<>();
        for (Planet p : PLANETS.values()) {
            if (p.isStar || p.dimensionName == null) {
                continue;
            }
            int maxBuildHeight = resolveMaxBuildHeightFromWorld(stems, resourceManager, p.dimensionName);
            int planetCfgExit = Config.getConfiguredExitHeight(p.name, (int) Math.round(p.defaultExitHeight));
            int planetCfgEntry = Config.getConfiguredEntryHeight(p.name, (int) Math.round(p.defaultEntryHeight));
            PlanetTransitionReloader.TransitionOverride datapack = resourceManager != null
                    ? packOverrides.get(p.name)
                    : PlanetTransitionReloader.getOverride(p.name);

            ResolvedHeights resolved = computeResolvedHeights(
                    p.name,
                    p.defaultExitHeight,
                    p.defaultEntryHeight,
                    maxBuildHeight,
                    autoAdapt,
                    useEarthScaling,
                    earthExit,
                    earthEntry,
                    planetCfgExit,
                    planetCfgEntry,
                    datapack
            );
            if (resolved.adjustedForWorld()) {
                double minStartFromWorld = Math.max(STANDARD_VISUAL_START_Y, maxBuildHeight + 160.0);
                double minEntry = Math.max(minStartFromWorld + 200.0, maxBuildHeight + 128.0);
                double minExit = Math.max(minStartFromWorld + 400.0, maxBuildHeight + 256.0);
                double extraTop = Math.max(0.0, maxBuildHeight - STANDARD_MAX_BUILD_HEIGHT);
                int autoExit = (int) Math.round(Math.max(minExit, p.defaultExitHeight + extraTop));
                int autoEntry = (int) Math.round(Mth.clamp(p.defaultEntryHeight + extraTop, minEntry, autoExit - Config.MIN_ENTRY_EXIT_GAP));
                warnings.add(new HeightWarning(
                        p.name,
                        (int) Math.round(resolved.rawExitHeight()),
                        maxBuildHeight,
                        (int) Math.round(minExit),
                        (int) Math.round(minEntry),
                        autoExit,
                        autoEntry
                ));
            }
        }
        return warnings.isEmpty() ? List.of() : List.copyOf(warnings);
    }

    @Nullable
    public static HeightWarning pickPrimaryWarning(List<HeightWarning> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return null;
        }
        for (HeightWarning w : warnings) {
            if ("earth".equals(w.planetName())) {
                return w;
            }
        }
        return warnings.get(0);
    }

    public static void handlePreJoinDecision(boolean autoAdjust, List<HeightWarning> warnings) {
        preJoinHeightCheckHandled = true;
        if (warnings != null && !warnings.isEmpty()) {
            Map<String, Integer> heights = new HashMap<>();
            for (HeightWarning w : warnings) {
                heights.put(w.planetName(), w.maxBuildHeight());
            }
            handledMaxBuildHeights = Map.copyOf(heights);
        } else {
            handledMaxBuildHeights = Map.of();
        }
        HeightWarning primary = pickPrimaryWarning(warnings);
        if (primary == null) {
            pendingPreJoinChatMessage = null;
            return;
        }
        if (autoAdjust) {
            sessionIgnoreHeightClamp = false;
            sessionAutoAdjustDatapackOverride = true;
            heightWarnings = List.copyOf(warnings);
            applyAutoAdjustForWorld(null);
            pendingPreJoinChatMessage = Component.translatable(
                    "ad_astranautics.warning.height_autoadjust_chat",
                    primary.autoAdaptedExit(),
                    primary.autoAdaptedEntry()
            ).withStyle(ChatFormatting.YELLOW);
        } else {
            sessionAutoAdjustDatapackOverride = false;
            sessionIgnoreHeightClamp = true;
            pendingPreJoinChatMessage = Component.translatable(
                    "ad_astranautics.warning.height_continue_chat",
                    primary.minRecommendedExit(),
                    primary.minRecommendedEntry()
            ).withStyle(ChatFormatting.RED);
        }
    }

    public static boolean isSessionIgnoreHeightClamp() {
        return sessionIgnoreHeightClamp;
    }

    public static void applyContinueWithoutAutoAdjust(@Nullable MinecraftServer server) {
        sessionAutoAdjustDatapackOverride = false;
        sessionIgnoreHeightClamp = true;
        recomputeResolvedHeights(server);
    }

    public static boolean isPreJoinHeightCheckHandled() {
        return preJoinHeightCheckHandled;
    }

    // проверяем не подняли ли моды вроде Tectonic высоту уже после клиентской проверки
    public static boolean hasUnhandledHeightWarning(List<HeightWarning> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return false;
        }
        if (!preJoinHeightCheckHandled) {
            return true;
        }
        Map<String, Integer> handled = handledMaxBuildHeights;
        for (HeightWarning w : warnings) {
            Integer prev = handled.get(w.planetName());
            if (prev == null || w.maxBuildHeight() > prev) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public static Component consumePendingPreJoinChatMessage() {
        Component msg = pendingPreJoinChatMessage;
        pendingPreJoinChatMessage = null;
        return msg;
    }

    public static void clearPendingPreJoinChatMessage() {
        pendingPreJoinChatMessage = null;
        preJoinHeightCheckHandled = false;
        handledMaxBuildHeights = Map.of();
    }

    public static void setSuppressLogoutPreJoinClear(boolean suppress) {
        suppressLogoutPreJoinClear = suppress;
    }

    public static boolean isSuppressLogoutPreJoinClear() {
        return suppressLogoutPreJoinClear;
    }

    public static PendingServerHeightGate publishServerHeightGate(List<HeightWarning> warnings) {
        PendingServerHeightGate gate = new PendingServerHeightGate(
                warnings != null ? List.copyOf(warnings) : List.of(),
                new CompletableFuture<>()
        );
        pendingServerHeightGate = gate;
        return gate;
    }

    @Nullable
    public static PendingServerHeightGate getPendingServerHeightGate() {
        return pendingServerHeightGate;
    }

    public static void clearPendingServerHeightGate() {
        PendingServerHeightGate gate = pendingServerHeightGate;
        pendingServerHeightGate = null;
        if (gate != null && !gate.decisionFuture().isDone()) {
            gate.decisionFuture().complete(PreJoinHeightDecision.CANCEL);
        }
    }

    public static List<HeightWarning> applyAutoAdjustForWorld(@Nullable MinecraftServer server) {
        sessionIgnoreHeightClamp = false;
        List<HeightWarning> current = heightWarnings;
        if (current.isEmpty()) {
            return List.of();
        }
        if (Config.COMMON_SPEC.isLoaded()) {
            Config.COMMON.autoAdaptWorldHeight.set(true);
            if (Config.isUseEarthScalingForOtherPlanets() && Config.isEarthHeightCustomized()) {
                Config.PlanetHeightDefaults earthDef = Config.getPlanetDefaults("earth");
                if (earthDef != null) {
                    var exitCfg = Config.COMMON.planetExitHeights.get("earth");
                    var entryCfg = Config.COMMON.planetEntryHeights.get("earth");
                    if (exitCfg != null) exitCfg.set(earthDef.defaultExit());
                    if (entryCfg != null) entryCfg.set(earthDef.defaultEntry());
                }
            }
            for (HeightWarning w : current) {
                Config.PlanetHeightDefaults def = Config.getPlanetDefaults(w.planetName());
                if (def != null) {
                    var exitCfg = Config.COMMON.planetExitHeights.get(w.planetName());
                    var entryCfg = Config.COMMON.planetEntryHeights.get(w.planetName());
                    if (exitCfg != null) exitCfg.set(def.defaultExit());
                    if (entryCfg != null) entryCfg.set(def.defaultEntry());
                }
            }
            Config.COMMON_SPEC.save();
        }
        recomputeResolvedHeights(server);
        // если конфликт дал датапак, в этой сессии тоже применяем безопасную высоту
        List<HeightWarning> remaining = heightWarnings;
        if (!remaining.isEmpty()) {
            for (HeightWarning w : remaining) {
                Planet p = PLANETS.get(w.planetName());
                if (p != null && !p.isStar) {
                    p.exitHeight = w.autoAdaptedExit();
                    p.entryHeight = w.autoAdaptedEntry();
                    double atmosphericSpan = Math.max(400.0, p.defaultEntryHeight - STANDARD_VISUAL_START_Y);
                    double minStartFromWorld = Math.max(STANDARD_VISUAL_START_Y, w.maxBuildHeight() + 160.0);
                    p.visualStartY = Math.max(minStartFromWorld, p.entryHeight - atmosphericSpan);
                }
            }
            heightWarnings = List.of();
        }
        return current;
    }

    private static int resolveMaxBuildHeightFromWorld(
            @Nullable Registry<LevelStem> stems,
            @Nullable net.minecraft.server.packs.resources.ResourceManager resourceManager,
            String dimensionName
    ) {
        int stemMax = resolveMaxBuildHeightFromStems(stems, dimensionName);
        if (resourceManager == null || dimensionName == null) {
            return stemMax;
        }
        ResourceLocation dimId = ResourceLocation.tryParse(dimensionName);
        if (dimId == null) {
            return stemMax;
        }
        ResourceLocation typeId = dimId;
        if (stems != null) {
            LevelStem stem = stems.get(ResourceKey.create(Registries.LEVEL_STEM, dimId));
            if (stem != null && stem.type() != null) {
                typeId = stem.type().unwrapKey().map(ResourceKey::location).orElse(dimId);
            }
        }
        ResourceLocation dimJsonPath = ResourceLocation.fromNamespaceAndPath(
                dimId.getNamespace(),
                "dimension/" + dimId.getPath() + ".json"
        );
        var dimResOpt = resourceManager.getResource(dimJsonPath);
        if (dimResOpt.isPresent()) {
            try (var reader = dimResOpt.get().openAsReader()) {
                var json = com.google.gson.JsonParser.parseReader(reader);
                if (json.isJsonObject() && json.getAsJsonObject().has("type")) {
                    var typeEl = json.getAsJsonObject().get("type");
                    if (typeEl.isJsonPrimitive() && typeEl.getAsJsonPrimitive().isString()) {
                        ResourceLocation parsedType = ResourceLocation.tryParse(typeEl.getAsString());
                        if (parsedType != null) {
                            typeId = parsedType;
                        }
                    } else if (typeEl.isJsonObject()) {
                        var inlineObj = typeEl.getAsJsonObject();
                        if (inlineObj.has("min_y") && inlineObj.has("height")) {
                            stemMax = Math.max(stemMax, inlineObj.get("min_y").getAsInt() + inlineObj.get("height").getAsInt());
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        ResourceLocation jsonPath = ResourceLocation.fromNamespaceAndPath(
                typeId.getNamespace(),
                "dimension_type/" + typeId.getPath() + ".json"
        );
        var resOpt = resourceManager.getResource(jsonPath);
        if (resOpt.isPresent()) {
            try (var reader = resOpt.get().openAsReader()) {
                var json = com.google.gson.JsonParser.parseReader(reader);
                if (json.isJsonObject()) {
                    var obj = json.getAsJsonObject();
                    if (obj.has("min_y") && obj.has("height")) {
                        int maxFromJson = obj.get("min_y").getAsInt() + obj.get("height").getAsInt();
                        return Math.max(stemMax, maxFromJson);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return stemMax;
    }

    private static int resolveMaxBuildHeightFromStems(@Nullable Registry<LevelStem> stems, String dimensionName) {
        if (stems == null || dimensionName == null) {
            return STANDARD_MAX_BUILD_HEIGHT;
        }
        ResourceLocation dimId = ResourceLocation.tryParse(dimensionName);
        if (dimId == null) {
            return STANDARD_MAX_BUILD_HEIGHT;
        }
        LevelStem stem = stems.get(ResourceKey.create(Registries.LEVEL_STEM, dimId));
        if (stem != null && stem.type() != null && stem.type().isBound()) {
            DimensionType dt = stem.type().value();
            return dt.minY() + dt.height();
        }
        return STANDARD_MAX_BUILD_HEIGHT;
    }

    private static int resolveMaxBuildHeight(@Nullable MinecraftServer server, String dimensionName) {
        if (server == null || dimensionName == null) {
            return STANDARD_MAX_BUILD_HEIGHT;
        }
        ResourceLocation dimId = ResourceLocation.tryParse(dimensionName);
        if (dimId == null) {
            return STANDARD_MAX_BUILD_HEIGHT;
        }
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
        if (level != null) {
            return level.getMaxBuildHeight();
        }
        Registry<LevelStem> stems = server.registryAccess().registry(Registries.LEVEL_STEM).orElse(null);
        return resolveMaxBuildHeightFromStems(stems, dimensionName);
    }

    public static void resetResolvedHeights() {
        resetResolvedHeights(false);
    }

    public static void resetResolvedHeights(boolean preservePreJoinOverride) {
        for (Planet p : PLANETS.values()) {
            p.exitHeight = p.defaultExitHeight;
            p.entryHeight = p.defaultEntryHeight;
            p.visualStartY = STANDARD_VISUAL_START_Y;
            p.maxBuildHeight = STANDARD_MAX_BUILD_HEIGHT;
        }
        heightWarnings = List.of();
        if (!preservePreJoinOverride) {
            sessionAutoAdjustDatapackOverride = false;
            sessionIgnoreHeightClamp = false;
            preJoinHeightCheckHandled = false;
        }
    }

    public record SyncedPlanetHeight(String planetName, double exitHeight, double entryHeight, double visualStartY, int maxBuildHeight) {}

    public static List<SyncedPlanetHeight> collectSyncedHeights() {
        List<SyncedPlanetHeight> list = new ArrayList<>();
        for (Planet p : PLANETS.values()) {
            if (!p.isStar && p.dimensionName != null) {
                list.add(new SyncedPlanetHeight(p.name, p.exitHeight, p.entryHeight, p.visualStartY, p.maxBuildHeight));
            }
        }
        return list;
    }

    public static void applySyncedHeights(List<SyncedPlanetHeight> entries) {
        if (entries == null) return;
        for (SyncedPlanetHeight e : entries) {
            Planet p = PLANETS.get(e.planetName());
            if (p != null && !p.isStar) {
                p.exitHeight = e.exitHeight();
                p.entryHeight = e.entryHeight();
                p.visualStartY = e.visualStartY();
                p.maxBuildHeight = e.maxBuildHeight();
            }
        }
    }

    public static double getVirtualTime() {
        return virtualOrbitTime;
    }

    public static void setVirtualTime(double time) {
        virtualOrbitTime = time;
        updateCachesSync();
        if (!renderTimeInitialized || Math.abs(time - renderOrbitTime) > 20.0) {
            renderOrbitTime = time;
            lastRenderClockNanos = System.nanoTime();
            renderTimeInitialized = true;
        }
    }

    // плавно догоняем серверное время в рендере с мертвой зоной, чтобы не дергать орбиты на лагах
    public static void stepRenderTime(boolean paused) {
        long now = System.nanoTime();
        double targetBase = virtualOrbitTime;
        if (!renderTimeInitialized) {
            renderOrbitTime = targetBase;
            lastRenderClockNanos = now;
            renderTimeInitialized = true;
            return;
        }
        double dt = Math.max(0.0, Math.min(0.05, (now - lastRenderClockNanos) * 1.0e-9));
        lastRenderClockNanos = now;
        if (paused || dt <= 0.0) {
            return;
        }
        double speed = speedMultiplier;
        renderOrbitTime += dt * 20.0 * speed;

        if (Math.abs(speed) < 1e-6) {
            double err = targetBase - renderOrbitTime;
            if (Math.abs(err) > 20.0) {
                renderOrbitTime = targetBase;
            } else {
                renderOrbitTime += err * (1.0 - Math.exp(-6.0 * dt));
            }
            return;
        }

        double targetMid = targetBase + 0.5 * speed;
        double error = targetMid - renderOrbitTime;
        double absErr = Math.abs(error);
        if (absErr > 20.0) {
            renderOrbitTime = targetBase;
        } else {
            double deadband = Math.max(0.05, 0.75 * Math.abs(speed));
            if (absErr > deadband) {
                double excess = error - Math.copySign(deadband, error);
                renderOrbitTime += excess * (1.0 - Math.exp(-3.5 * dt));
            }
        }
    }

    public static double getRenderTime() {
        return renderTimeInitialized ? renderOrbitTime : virtualOrbitTime;
    }

    public static void resetRenderClock() {
        renderTimeInitialized = false;
        renderOrbitTime = virtualOrbitTime;
        lastRenderClockNanos = 0L;
    }

    public static double getSpeedMultiplier() {
        return speedMultiplier;
    }

    public static void setSpeedMultiplier(double speed) {
        speedMultiplier = speed;
    }

    public static int getVisualSeed() {
        return visualSeed;
    }

    private static double seededAngleOffset(String planetName, int seed) {
        long nameMix = planetName.hashCode() * 0xBF58476D1CE4E5B9L;
        long seedMix = Integer.toUnsignedLong(seed) * 0x9E3779B97F4A7C15L;
        long h = HashCommon.murmurHash3(seedMix ^ nameMix ^ 0x94D049BB133111EBL);
        double unit = (h >>> 11) * 0x1.0p-53;
        return unit * (2.0 * Math.PI);
    }

    private static void recomputeSeededAngles() {
        int seed = visualSeed;
        for (Planet p : PLANETS.values()) {
            p.updateEffectiveInitialAngle(seed);
        }
    }

    public static void setVisualSeed(int seed) {
        visualSeed = seed;
        recomputeSeededAngles();
        updateCachesSync();
    }

    public static void resetSession() {
        resetSession(false);
    }

    public static void resetSession(boolean preservePreJoinOverride) {
        virtualOrbitTime = 0.0;
        speedMultiplier = 1.0;
        visualSeed = 0;
        renderTimeInitialized = false;
        renderOrbitTime = 0.0;
        lastRenderClockNanos = 0L;
        synchronized (CLOSEST_PLANET_LOCK) {
            closestPlanetDistance = 999999.0;
            closestPlanetName = "earth";
            lastCx = Double.NaN;
            lastCy = Double.NaN;
            lastCz = Double.NaN;
        }
        recomputeSeededAngles();
        resetResolvedHeights(preservePreJoinOverride);
        updateCachesSync();
    }

    public static Collection<Planet> getPlanets() {
        return PLANETS.values();
    }

    public static void tick() {
        virtualOrbitTime += speedMultiplier;
        updateCachesSync();
    }

    public static void updateCachesSync() {
        double time = virtualOrbitTime;

        for (Planet p : PLANETS.values()) {
            if (p.isStar) {
                continue;
            }
            p.setTransform(evaluateTransformAtTime(p, time));
        }
    }

    private static PlanetTransform evaluateTransformAtTime(Planet p, double time) {
        if (p.isStar) {
            return p.getTransform();
        }
        double newX = p.baseX;
        double newZ = p.baseZ;

        if (p.orbitRadius > 0.0) {
            double parentX = 0.0;
            double parentZ = 0.0;

            if (p.parentName != null) {
                Planet parent = PLANETS.get(p.parentName);
                if (parent != null) {
                    PlanetTransform pt = evaluateTransformAtTime(parent, time);
                    parentX = pt.x();
                    parentZ = pt.z();
                }
            }

            double angle = p.getEffectiveInitialAngle() + p.omega * time;
            newX = parentX + p.orbitRadius * Math.cos(angle);
            newZ = parentZ + p.orbitRadius * Math.sin(angle);
        }

        double newRot;
        if (p.isTidallyLocked) {
            newRot = p.getEffectiveInitialAngle() + p.omega * time;
        } else if (p.dayLength > 0.0) {
            newRot = ((time % p.dayLength) / p.dayLength) * 2.0 * Math.PI;
        } else {
            newRot = 0.0;
        }
        return new PlanetTransform(newX, newZ, newRot);
    }

    public static double[] getPlanetTickDelta(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null || p.isStar || p.orbitRadius <= 0.0) {
            return new double[] { 0.0, 0.0 };
        }
        double tNow = virtualOrbitTime;
        double tPrev = tNow - speedMultiplier;
        PlanetTransform now = evaluateTransformAtTime(p, tNow);
        PlanetTransform prev = evaluateTransformAtTime(p, tPrev);
        return new double[] { now.x() - prev.x(), now.z() - prev.z() };
    }

    public static double getPlanetX(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.getTransform().x() : 0.0;
    }

    public static double getPlanetZ(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.getTransform().z() : 0.0;
    }

    public static double getPlanetRotation(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.getTransform().rot() : 0.0;
    }

    public static double getRenderPlanetX(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return 0.0;
        return p.orbitRadius > 0.0 ? evaluateTransformAtTime(p, getRenderTime()).x() : p.getTransform().x();
    }

    public static double getRenderPlanetZ(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return 0.0;
        return p.orbitRadius > 0.0 ? evaluateTransformAtTime(p, getRenderTime()).z() : p.getTransform().z();
    }

    public static double getRenderPlanetRotation(String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return 0.0;
        return (p.isTidallyLocked || p.dayLength > 0.0) ? evaluateTransformAtTime(p, getRenderTime()).rot() : p.getTransform().rot();
    }

    public static double getPlanetSurfaceY(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.surfaceY : 0.0;
    }

    public static double getPlanetY(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.surfaceY : 0.0;
    }

    public static double getPlanetRadius(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.collisionRadius : 0.0;
    }

    public static Planet getPlanet(String nameOrDim) {
        if (nameOrDim == null) return null;
        Planet p = PLANETS.get(nameOrDim);
        if (p != null) return p;
        for (Planet candidate : PLANETS.values()) {
            if (candidate.dimensionName != null && (candidate.dimensionName.equals(nameOrDim) || candidate.dimensionName.endsWith(":" + nameOrDim))) {
                return candidate;
            }
        }
        return null;
    }

    public static double getExitHeight(String nameOrDim) {
        Planet p = getPlanet(nameOrDim);
        return p != null ? p.exitHeight : 2000.0;
    }

    public static double getEntryHeight(String nameOrDim) {
        Planet p = getPlanet(nameOrDim);
        return p != null ? p.entryHeight : 1800.0;
    }

    public static double getVisualStartY(String nameOrDim) {
        Planet p = getPlanet(nameOrDim);
        return p != null ? p.visualStartY : STANDARD_VISUAL_START_Y;
    }

    public static double getPlanetTilt(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.tilt : 0.0;
    }

    public static double getPlanetYaw(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.yaw : 0.0;
    }

    public static double getPlanetRoll(String planetName) {
        Planet p = PLANETS.get(planetName);
        return p != null ? p.roll : 0.0;
    }

    public static Vec3 getSpacePositionFromPlanet(String planetName, double localX, double localY, double localZ) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return new Vec3(localX, localY, localZ);
        PlanetTransform t = p.getTransform();
        
        Vector3d v = new Vector3d(localX, localY, localZ); // двойная точность обязательна на космических расстояниях в миллионы блоков
        v.rotateY(Math.toRadians(p.yaw) + t.rot());
        v.rotateX(Math.toRadians(p.tilt));
        v.rotateZ(Math.toRadians(p.roll));
        
        return new Vec3(t.x() + v.x(), p.surfaceY + v.y(), t.z() + v.z());
    }
    
    public static Vec3 getPlanetPositionFromSpace(String planetName, double spaceX, double spaceY, double spaceZ) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return new Vec3(spaceX, spaceY, spaceZ);
        PlanetTransform t = p.getTransform();
        
        double dx = spaceX - t.x();
        double dy = spaceY - p.surfaceY;
        double dz = spaceZ - t.z();
        
        Vector3d v = new Vector3d(dx, dy, dz);
        v.rotateZ(-Math.toRadians(p.roll));
        v.rotateX(-Math.toRadians(p.tilt));
        v.rotateY(-(Math.toRadians(p.yaw) + t.rot()));
        
        return new Vec3(v.x(), v.y(), v.z());
    }

    public static void updateClosestPlanet(double cx, double cy, double cz) {
        synchronized (CLOSEST_PLANET_LOCK) {
            if (cx == lastCx && cy == lastCy && cz == lastCz) return;
            lastCx = cx; lastCy = cy; lastCz = cz;

            double bestDist = Double.MAX_VALUE;
            String bestName = "earth";

            for (Planet p : PLANETS.values()) {
                if (p.isStar) continue;

                double dist = getSurfaceDistance(cx, cy, cz, p.name);
                if (dist < bestDist) {
                    bestDist = dist;
                    bestName = p.name;
                }
            }
            closestPlanetDistance = bestDist;
            closestPlanetName = bestName;
        }
    }

    public static double getClosestPlanetDistance() {
        synchronized (CLOSEST_PLANET_LOCK) {
            return closestPlanetDistance;
        }
    }

    public static String getClosestPlanetName() {
        synchronized (CLOSEST_PLANET_LOCK) {
            return closestPlanetName;
        }
    }

    public static double getSurfaceDistance(double cx, double cy, double cz, String planetName) {
        Planet p = PLANETS.get(planetName);
        if (p == null) return Double.MAX_VALUE;
        Vec3 local = getPlanetPositionFromSpace(planetName, cx, cy, cz);
        double r = p.collisionRadius;
        double dx = Math.max(0, Math.abs(local.x) - r);
        double dy = Math.max(0, Math.abs(local.y) - r);
        double dz = Math.max(0, Math.abs(local.z) - r);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
