package com.author.blank_mixin_mod.mixin;

import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * Accessor mixin to access private fields in LootTable
 * This allows us to extract and merge loot pools
 */
@Mixin(LootTable.class)
public interface LootTableAccessor {

    /**
     * Access the private pools field
     */
    @Accessor("pools")
    List<LootPool> getPools();

    /**
     * Access the private functions field
     */
    @Accessor("functions")
    LootItemFunction[] getFunctions();

    /**
     * Access the private isFrozen field
     */
    @Accessor("isFrozen")
    boolean isFrozen();

    /**
     * Set the private isFrozen field
     */
    @Accessor("isFrozen")
    void setFrozen(boolean frozen);
}
