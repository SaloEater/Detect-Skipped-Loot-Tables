package com.author.blank_mixin_mod.mixin;

import net.minecraft.server.ReloadableServerResources;
import net.minecraft.world.level.storage.loot.LootDataManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Accessor mixin to access the LootDataManager field in ReloadableServerResources
 */
@Mixin(ReloadableServerResources.class)
public interface ReloadableServerResourcesAccessor {

    /**
     * Access the private lootData field
     */
    @Accessor("lootData")
    LootDataManager getLootData();
}
