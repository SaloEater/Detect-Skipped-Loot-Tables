package com.author.blank_mixin_mod;

import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.Set;

/**
 * Configuration for deciding which skipped loot tables should be injected back
 */
public class LootTableInjectionConfig {

    // Set of ResourceLocations that should have their skipped tables injected
    private static final Set<ResourceLocation> tablesToInject = new HashSet<>();

    // Global toggle - if true, inject ALL skipped tables
    private static boolean injectAll = false;

    // If true, append a suffix to injected table IDs (e.g., "minecraft:chests/dungeon" -> "minecraft:chests/dungeon_skipped_1")
    private static boolean useSuffixForInjection = true;

    /**
     * Enable injection for all skipped loot tables
     */
    public static void enableInjectAll() {
        injectAll = true;
    }

    /**
     * Disable global injection (use whitelist instead)
     */
    public static void disableInjectAll() {
        injectAll = false;
    }

    /**
     * Add a specific ResourceLocation to the injection whitelist
     */
    public static void addToWhitelist(ResourceLocation location) {
        tablesToInject.add(location);
    }

    /**
     * Remove from injection whitelist
     */
    public static void removeFromWhitelist(ResourceLocation location) {
        tablesToInject.remove(location);
    }

    /**
     * Check if a ResourceLocation should have its skipped tables injected
     */
    public static boolean shouldInject(ResourceLocation location) {
        return injectAll || tablesToInject.contains(location);
    }

    /**
     * Set whether to use suffix for injected table IDs
     */
    public static void setUseSuffixForInjection(boolean useSuffix) {
        useSuffixForInjection = useSuffix;
    }

    /**
     * Get whether to use suffix for injected table IDs
     */
    public static boolean shouldUseSuffix() {
        return useSuffixForInjection;
    }

    /**
     * Generate a new ResourceLocation for an injected loot table
     * @param original The original ResourceLocation
     * @param index The index of the skipped table (0-based)
     * @return A new ResourceLocation for the injected table
     */
    public static ResourceLocation generateInjectedLocation(ResourceLocation original, int index) {
        if (useSuffixForInjection) {
            return new ResourceLocation(
                original.getNamespace(),
                original.getPath() + "_skipped_" + index
            );
        } else {
            // If not using suffix, just return the original
            // This means it will overwrite existing tables (use with caution!)
            return original;
        }
    }

    /**
     * Clear all configuration
     */
    public static void clear() {
        tablesToInject.clear();
        injectAll = false;
    }

    public static boolean isInjectAll() {
        return injectAll;
    }

    public static Set<ResourceLocation> getWhitelist() {
        return new HashSet<>(tablesToInject);
    }
}
