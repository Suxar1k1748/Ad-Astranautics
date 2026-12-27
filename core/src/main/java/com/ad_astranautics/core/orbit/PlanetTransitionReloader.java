package com.ad_astranautics.core.orbit;

import com.ad_astranautics.core.AdAstranauticsConstants;
import com.ad_astranautics.core.AdAstranauticsMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// датапак-оверрайды высоты перехода: data/<namespace>/planet_transitions/<name>.json
@EventBusSubscriber(modid = AdAstranauticsConstants.MODID)
public final class PlanetTransitionReloader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().create();
    public static final String FOLDER = "planet_transitions";

    public record TransitionOverride(@Nullable Double exitHeight, @Nullable Double entryHeight) {}

    private static final Map<String, TransitionOverride> OVERRIDES = new ConcurrentHashMap<>();

    public PlanetTransitionReloader() {
        super(GSON, FOLDER);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new PlanetTransitionReloader());
    }

    @Nullable
    public static TransitionOverride getOverride(@Nullable String planetName) {
        return planetName != null ? OVERRIDES.get(planetName) : null;
    }

    public static void clearOverrides() {
        OVERRIDES.clear();
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> objects, ResourceManager resourceManager, ProfilerFiller profiler) {
        applyParsedJson(objects);
    }

    public static void applyParsedJson(Map<ResourceLocation, JsonElement> objects) {
        Map<String, TransitionOverride> next = parseOverrides(objects);

        OVERRIDES.clear();
        OVERRIDES.putAll(next);

        if (!next.isEmpty()) {
            AdAstranauticsMod.LOGGER.info("[PlanetTransitions] Loaded {} datapack transition override(s): {}", next.size(), next.keySet());
        }

        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            OrbitManager.recomputeResolvedHeights(server);
        }
    }

    public static Map<String, TransitionOverride> readOverridesFromResourceManager(@Nullable ResourceManager resourceManager) {
        if (resourceManager == null) {
            return Map.of();
        }
        Map<ResourceLocation, JsonElement> scanned = new HashMap<>();
        SimpleJsonResourceReloadListener.scanDirectory(resourceManager, FOLDER, GSON, scanned);
        if (scanned.isEmpty()) {
            return Map.of();
        }
        return parseOverrides(scanned);
    }

    private static Map<String, TransitionOverride> parseOverrides(Map<ResourceLocation, JsonElement> objects) {
        Map<String, TransitionOverride> next = new ConcurrentHashMap<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement element = entry.getValue();
            if (!element.isJsonObject()) {
                AdAstranauticsMod.LOGGER.warn("[PlanetTransitions] Ignoring non-object JSON {}", id);
                continue;
            }
            JsonObject obj = element.getAsJsonObject();

            OrbitManager.Planet planet = resolveTargetPlanet(id, obj);
            if (planet == null || planet.isStar) {
                AdAstranauticsMod.LOGGER.warn("[PlanetTransitions] Unknown or star target in {}", id);
                continue;
            }

            Double exitHeight = readFiniteDouble(obj, "exit_height");
            Double entryHeight = readFiniteDouble(obj, "entry_height");
            if (exitHeight == null && entryHeight == null) {
                AdAstranauticsMod.LOGGER.warn("[PlanetTransitions] Missing exit_height / entry_height in {}", id);
                continue;
            }

            next.put(planet.name, new TransitionOverride(exitHeight, entryHeight));
        }

        return next;
    }

    @Nullable
    private static OrbitManager.Planet resolveTargetPlanet(ResourceLocation id, JsonObject obj) {
        if (obj.has("dimension") && obj.get("dimension").isJsonPrimitive()) {
            OrbitManager.Planet byDim = OrbitManager.getPlanet(obj.get("dimension").getAsString());
            if (byDim != null) return byDim;
        }
        if (obj.has("planet") && obj.get("planet").isJsonPrimitive()) {
            OrbitManager.Planet byPlanet = OrbitManager.getPlanet(obj.get("planet").getAsString());
            if (byPlanet != null) return byPlanet;
        }
        String path = id.getPath();
        int slash = path.lastIndexOf('/');
        String shortName = slash >= 0 ? path.substring(slash + 1) : path;
        OrbitManager.Planet byName = OrbitManager.getPlanet(shortName);
        if (byName != null) return byName;
        if ("overworld".equals(shortName)) {
            return OrbitManager.getPlanet("earth");
        }
        return null;
    }

    @Nullable
    private static Double readFiniteDouble(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            double val = obj.get(key).getAsDouble();
            return Double.isFinite(val) ? val : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
