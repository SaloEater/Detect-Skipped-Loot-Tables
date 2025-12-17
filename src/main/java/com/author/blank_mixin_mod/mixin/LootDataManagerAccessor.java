package com.author.blank_mixin_mod.mixin;

import com.google.common.collect.Multimap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootDataId;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * Accessor mixin to access private fields in LootDataManager
 * This allows us to inject skipped loot tables back into the manager
 */
@Mixin(LootDataManager.class)
public interface LootDataManagerAccessor {

    /**
     * Access the private elements map
     */
    @Accessor("elements") // elements field
    Map<LootDataId<?>, ?> getElements();

    /**
     * Set the private elements map
     */
    @Accessor("elements") // elements field
    void setElements(Map<LootDataId<?>, ?> elements);

    /**
     * Access the private typeKeys multimap
     */
    @Accessor("typeKeys") // typeKeys field
    Multimap<LootDataType<?>, ResourceLocation> getTypeKeys();

    /**
     * Set the private typeKeys multimap
     */
    @Accessor("typeKeys") // typeKeys field
    void setTypeKeys(Multimap<LootDataType<?>, ResourceLocation> typeKeys);
}
