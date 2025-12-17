package com.author.blank_mixin_mod;

import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Central registry for storing and accessing skipped loot tables
 */
public class LootTableRegistry {

    private static Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> skippedTables = new HashMap<>();
    private static Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> allFoundTables = new HashMap<>();

    public static void setSkippedTables(Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> tables) {
        skippedTables = new HashMap<>(tables);
    }

    public static void setAllFoundTables(Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> tables) {
        allFoundTables = new HashMap<>(tables);
    }

    public static Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> getSkippedTables() {
        return Collections.unmodifiableMap(skippedTables);
    }

    public static Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> getAllFoundTables() {
        return Collections.unmodifiableMap(allFoundTables);
    }

    public static List<SkippedLootTableListener.LoadedLootTable> getSkippedTables(ResourceLocation location) {
        return skippedTables.getOrDefault(location, Collections.emptyList());
    }

    public static boolean hasSkippedTables() {
        return !skippedTables.isEmpty();
    }

    public static void clear() {
        skippedTables.clear();
        allFoundTables.clear();
    }
}
