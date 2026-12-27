package com.ad_astranautics.content.client.ponder;

import com.ad_astranautics.content.ModBlocks;
import com.ad_astranautics.core.AdAstranauticsConstants;
import com.teamresourceful.resourcefullib.common.registry.RegistryEntry;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public class AdAstranauticsPonderPlugin implements PonderPlugin {

    @Override
    public String getModId() {
        return AdAstranauticsConstants.MODID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.forComponents(ModBlocks.STEEL_ENGINE.getId())
                .addStoryBoard("steel_engine_tier_1", SteelEnginePonderScenes::steelEngine);

        List<ResourceLocation> flagIds = earth.terrarium.adastra.common.registry.ModBlocks.FLAGS
                .stream()
                .map(RegistryEntry::getId)
                .toList();
        if (!flagIds.isEmpty()) {
            helper.forComponents(flagIds)
                    .addStoryBoard("flag_waypoint", FlagPonderScenes::flagWaypoint);
        }
    }
}
