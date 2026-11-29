package com.ad_astranautics.core.mixin.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerLevel.class)
public interface ServerLevelEntityManagerAccessor {

    @Accessor("entityManager")
    PersistentEntitySectionManager<Entity> ad_astranautics$getEntityManager();
}
