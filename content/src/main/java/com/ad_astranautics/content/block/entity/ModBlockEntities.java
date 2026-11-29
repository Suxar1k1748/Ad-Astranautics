package com.ad_astranautics.content.block.entity;

import com.ad_astranautics.content.ModBlocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.ad_astranautics.core.AdAstranauticsConstants;

import java.util.function.Supplier;

public class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, AdAstranauticsConstants.MODID);

    public static final Supplier<BlockEntityType<SteelEngineBlockEntity>> STEEL_ENGINE = BLOCK_ENTITIES.register("steel_engine",
            () -> BlockEntityType.Builder.of(SteelEngineBlockEntity::new, ModBlocks.STEEL_ENGINE.get()).build(null));
}
