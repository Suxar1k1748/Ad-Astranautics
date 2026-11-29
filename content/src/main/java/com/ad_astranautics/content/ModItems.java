package com.ad_astranautics.content;

import com.ad_astranautics.core.AdAstranauticsConstants;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AdAstranauticsConstants.MODID);

    public static final DeferredItem<Item> STEEL_ENGINE = ITEMS.register("steel_engine",
            () -> new BlockItem(ModBlocks.STEEL_ENGINE.get(), new Item.Properties()));
}
